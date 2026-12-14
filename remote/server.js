"use strict";
// 원격 화면 공유 서버: 정적 파일 + WebRTC 시그널링(WebSocket)
// 화면·채팅·파일은 브라우저끼리 직접(P2P) 오가고, 서버는 연결 정보만 중계한다.
const http = require("http");
const fs = require("fs");
const path = require("path");
const { WebSocketServer } = require("ws");

const PORT = Number(process.env.PORT) || 8080;
const PUBLIC = path.join(__dirname, "public");
const TYPES = { ".html": "text/html; charset=utf-8", ".js": "text/javascript; charset=utf-8", ".css": "text/css; charset=utf-8", ".svg": "image/svg+xml" };

const server = http.createServer((req, res) => {
  const url = decodeURIComponent(req.url.split("?")[0]);
  const file = path.normalize(path.join(PUBLIC, url === "/" ? "index.html" : url));
  if (!file.startsWith(PUBLIC + path.sep)) { res.writeHead(403); return res.end(); }
  fs.readFile(file, (err, data) => {
    if (err) { res.writeHead(404); return res.end("Not found"); }
    res.writeHead(200, { "Content-Type": TYPES[path.extname(file)] || "application/octet-stream" });
    res.end(data);
  });
});

/** id → { ws, peer: 연결된 상대 id | null, pending: 접속 요청 보낸 상대 id | null } */
const clients = new Map();

function newId() {
  let id;
  do id = String(Math.floor(100000000 + Math.random() * 900000000));
  while (clients.has(id));
  return id;
}
const send = (id, msg) => { const c = clients.get(id); if (c && c.ws.readyState === 1) c.ws.send(JSON.stringify(msg)); };

// 짝이 맺어진 두 사람 사이에만 오가는 메시지
const RELAY = new Set(["offer", "answer", "ice"]);

function handle(id, msg) {
  const me = clients.get(id);
  if (!me || !msg || typeof msg.type !== "string") return;
  const to = String(msg.to || "").replace(/\D/g, "");

  switch (msg.type) {
    case "request": { // 뷰어 → 호스트: 접속 요청
      if (to === id) return send(id, { type: "error", text: "자기 자신에게는 접속할 수 없어요." });
      const target = clients.get(to);
      if (!target) return send(id, { type: "error", text: "해당 ID의 사용자가 없어요. (상대가 페이지를 열어 둔 상태여야 해요)" });
      if (target.peer) return send(id, { type: "error", text: "상대가 이미 다른 사람과 연결 중이에요." });
      me.pending = to;
      send(to, { type: "request", from: id, name: String(msg.name || "").slice(0, 30) });
      return send(id, { type: "waiting", to });
    }
    case "cancel": {
      if (me.pending) send(me.pending, { type: "cancel", from: id });
      me.pending = null;
      return;
    }
    case "accept":
    case "reject": { // 호스트 → 뷰어
      const viewer = clients.get(to);
      if (!viewer || viewer.pending !== id) return send(id, { type: "error", text: "요청이 이미 취소됐어요." });
      viewer.pending = null;
      if (msg.type === "accept") {
        if (me.peer) return send(to, { type: "rejected" });
        me.peer = to; viewer.peer = id;
        send(to, { type: "accepted", from: id });
      } else send(to, { type: "rejected" });
      return;
    }
    case "hangup": return hangup(id);
    default:
      if (RELAY.has(msg.type) && me.peer) send(me.peer, { type: msg.type, from: id, data: msg.data });
  }
}

function hangup(id) {
  const me = clients.get(id);
  if (!me) return;
  if (me.peer) {
    const other = clients.get(me.peer);
    if (other) other.peer = null;
    send(me.peer, { type: "hangup" });
    me.peer = null;
  }
  if (me.pending) { send(me.pending, { type: "cancel", from: id }); me.pending = null; }
}

const wss = new WebSocketServer({ server, path: "/ws", maxPayload: 256 * 1024 });
wss.on("connection", (ws) => {
  const id = newId();
  clients.set(id, { ws, peer: null, pending: null });
  ws.isAlive = true;
  ws.on("pong", () => { ws.isAlive = true; });
  ws.send(JSON.stringify({ type: "hello", id }));
  ws.on("message", (raw) => { let m; try { m = JSON.parse(raw); } catch { return; } handle(id, m); });
  ws.on("close", () => { hangup(id); clients.delete(id); });
});

// 끊긴 연결 정리
setInterval(() => {
  for (const ws of wss.clients) {
    if (!ws.isAlive) { ws.terminate(); continue; }
    ws.isAlive = false; ws.ping();
  }
}, 30000).unref();

if (require.main === module) server.listen(PORT, () => console.log(`원격 화면 공유: http://localhost:${PORT}`));
module.exports = { server };
