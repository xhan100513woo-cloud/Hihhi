"use strict";
// 원격 화면 공유 서버: 정적 파일 + WebRTC 시그널링(WebSocket)
// 화면·채팅·파일은 브라우저끼리 직접(P2P) 오가고, 서버는 연결 정보만 중계한다.
const http = require("http");
const crypto = require("crypto");
const fs = require("fs");
const path = require("path");
const { WebSocketServer } = require("ws");

const PORT = Number(process.env.PORT) || 8080;
const PUBLIC = path.join(__dirname, "public");
const TYPES = { ".html": "text/html; charset=utf-8", ".js": "text/javascript; charset=utf-8", ".css": "text/css; charset=utf-8", ".svg": "image/svg+xml", ".py": "text/x-python; charset=utf-8", ".apk": "application/vnd.android.package-archive" };

// 도우미 실행 스크립트: 이 사이트 주소를 넣어서 내려준다 (도우미는 이 주소에서 온 연결만 받음)
const SCRIPTS = {
  "/download/start-windows.bat": { file: "start-windows.bat", type: "application/x-bat", crlf: true },
  "/download/start.sh": { file: "start.sh", type: "text/x-shellscript; charset=utf-8" },
};
function siteOrigin(req) {
  const host = String(req.headers["x-forwarded-host"] || req.headers.host || "").split(",")[0].trim();
  const proto = String(req.headers["x-forwarded-proto"] || "http").split(",")[0].trim();
  if (!/^[a-z0-9.-]+(:\d{1,5})?$/i.test(host) || !/^https?$/.test(proto)) return null;
  return `${proto}://${host}`;
}

const server = http.createServer((req, res) => {
  let url;
  try { url = decodeURIComponent(req.url.split("?")[0]); } catch { res.writeHead(400); return res.end(); }
  const script = SCRIPTS[url];
  if (script) {
    const origin = siteOrigin(req);
    if (!origin) { res.writeHead(400); return res.end("bad host"); }
    let text = fs.readFileSync(path.join(PUBLIC, "download", script.file), "utf8").replaceAll("__SITE__", origin);
    if (script.crlf) text = text.replace(/\r?\n/g, "\r\n");
    res.writeHead(200, {
      "Content-Type": script.type,
      "Content-Disposition": `attachment; filename="${script.file}"`,
      "Cache-Control": "no-store",
    });
    return res.end(text);
  }
  const file = path.normalize(path.join(PUBLIC, url === "/" ? "index.html" : url));
  if (!file.startsWith(PUBLIC + path.sep)) { res.writeHead(403); return res.end(); }
  fs.readFile(file, (err, data) => {
    if (err) { res.writeHead(404); return res.end("Not found"); }
    res.writeHead(200, { "Content-Type": TYPES[path.extname(file)] || "application/octet-stream" });
    res.end(data);
  });
});

/** 연결 키 → { ws, peer: 연결된 상대 키 | null, pending: 접속 요청 보낸 상대 키 | null } */
const clients = new Map();

// 화면에 보이지 않는 추측 불가능한 연결 키 (공유 링크 # 뒤에 들어간다)
function newId() {
  let id;
  do id = crypto.randomBytes(12).toString("base64url");
  while (clients.has(id));
  return id;
}
const send = (id, msg) => { const c = clients.get(id); if (c && c.ws.readyState === 1) c.ws.send(JSON.stringify(msg)); };

// 짝이 맺어진 두 사람 사이에만 오가는 메시지
const RELAY = new Set(["offer", "answer", "ice"]);

function handle(id, msg) {
  const me = clients.get(id);
  if (!me || !msg || typeof msg.type !== "string") return;
  const to = String(msg.to || "").replace(/[^\w-]/g, "").slice(0, 32);
  const name = String(msg.name || "").trim().slice(0, 30);

  switch (msg.type) {
    case "request": { // 뷰어 → 호스트: 접속 요청
      if (to === id) return send(id, { type: "error", text: "내가 만든 링크예요. 이 링크는 상대에게 보내 주세요." });
      const target = clients.get(to);
      if (!target) return send(id, { type: "error", text: "연결할 상대가 없어요. 상대가 페이지를 닫았거나 새로 고쳤다면 새 링크를 받아 주세요." });
      if (target.peer) return send(id, { type: "error", text: "상대가 이미 다른 사람과 연결 중이에요." });
      me.pending = to;
      // pw: 무인 접속 비밀번호 (앱이 확인한다)
      send(to, { type: "request", from: id, name, pw: String(msg.pw || "").slice(0, 64) });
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
        send(to, { type: "accepted", from: id, name });
      } else send(to, { type: "rejected" });
      return;
    }
    case "notice": { // 호스트 → 요청 중인 뷰어에게 안내 문구
      const viewer = clients.get(to);
      if (viewer && viewer.pending === id) send(to, { type: "notice", text: String(msg.text || "").slice(0, 200) });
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
// 앱은 고정 링크를 쓰려고 ?id=…&key=… 로 자기 키를 다시 쓴다.
// 같은 key 로 다시 붙으면 예전 연결을 대신하고, 다른 key 가 쓰고 있으면 새 키를 준다.
const KEY_RE = /^[\w-]{16,64}$/;
function claimId(req) {
  let q;
  try { q = new URL(req.url, "http://x").searchParams; } catch { return null; }
  const id = q.get("id"), key = q.get("key");
  if (!id || !key || !/^[\w-]{16,32}$/.test(id) || !KEY_RE.test(key)) return null;
  const old = clients.get(id);
  if (old) {
    if (old.key !== key) return null;
    hangup(id); clients.delete(id);
    old.ws.terminate();
  }
  return { id, key };
}

wss.on("connection", (ws, req) => {
  const claim = claimId(req);
  const id = claim ? claim.id : newId();
  clients.set(id, { ws, peer: null, pending: null, key: claim ? claim.key : null });
  ws.isAlive = true;
  ws.on("pong", () => { ws.isAlive = true; });
  ws.send(JSON.stringify({ type: "hello", id }));
  ws.on("message", (raw) => { let m; try { m = JSON.parse(raw); } catch { return; } handle(id, m); });
  ws.on("close", () => { if (clients.get(id)?.ws === ws) { hangup(id); clients.delete(id); } });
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
