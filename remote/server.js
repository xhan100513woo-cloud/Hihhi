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

/** 연결 키 → { ws, ip, peer: 연결된 상대 키 | null, pending: 접속 요청 보낸 상대 키 | null, key, alias } */
const clients = new Map();

// ---------- 별명 (앱 기기에 붙이는 이름) ----------
// 별명 → { id: 기기 키, owner: 기기 비밀키의 해시, seen: 마지막 접속 시각 }
// 기기가 꺼져 있어도 RESERVE 동안은 다른 기기가 같은 별명을 가져가지 못한다.
const RESERVE = 30 * 24 * 3600 * 1000;
const NAMES_FILE = process.env.NAMES_FILE || path.join(__dirname, "data", "names.json");
const names = new Map();
try { for (const [k, v] of Object.entries(JSON.parse(fs.readFileSync(NAMES_FILE, "utf8")))) names.set(k, v); } catch {}
let saveTimer = null;
function saveNames() {
  if (saveTimer) return;
  saveTimer = setTimeout(() => {
    saveTimer = null;
    fs.mkdir(path.dirname(NAMES_FILE), { recursive: true }, () =>
      fs.writeFile(NAMES_FILE, JSON.stringify(Object.fromEntries(names)), () => {}));
  }, 1000);
  saveTimer.unref?.();
}
const keyHash = (key) => crypto.createHash("sha256").update(key).digest("base64url");
/** 비교용 별명: 대소문자·띄어쓰기 무시. 2~20자, 한글·영문·숫자·공백·-_ 만 */
function normAlias(raw) {
  const s = String(raw || "").normalize("NFC").trim().replace(/\s+/g, " ");
  if (s.length < 2 || s.length > 20 || !/^[\p{L}\p{N} _-]+$/u.test(s)) return null;
  return { show: s, key: s.toLowerCase().replace(/ /g, "") };
}
function setAlias(id, raw) {
  const me = clients.get(id);
  if (!me.key) return send(id, { type: "alias", ok: false, text: "별명은 앱에서만 정할 수 있어요." });
  const a = normAlias(raw);
  if (!a) return send(id, { type: "alias", ok: false, text: "별명은 2~20자의 한글·영문·숫자로 정해 주세요." });
  const owner = keyHash(me.key), now = Date.now(), cur = names.get(a.key);
  if (cur && cur.owner !== owner && (clients.has(cur.id) || now - cur.seen < RESERVE))
    return send(id, { type: "alias", ok: false, text: `‘${a.show}’은(는) 다른 기기가 쓰고 있어요. 다른 별명을 정해 주세요.` });
  for (const [k, v] of names) if (v.owner === owner && k !== a.key) names.delete(k); // 기기당 별명 하나
  names.set(a.key, { id, owner, show: a.show, seen: now });
  me.alias = a.key;
  saveNames();
  send(id, { type: "alias", ok: true, name: a.show });
}
function touchAlias(id) {
  const me = clients.get(id), v = me && me.alias && names.get(me.alias);
  if (v && v.id === id) { v.seen = Date.now(); saveNames(); }
}

// ---------- 접속 시도 제한 (IP마다 10분에 20번) ----------
const TRY_LIMIT = Number(process.env.TRY_LIMIT) || 20;
const tries = new Map();
function tooMany(ip) {
  const now = Date.now(), t = tries.get(ip);
  if (!t || now > t.reset) { tries.set(ip, { n: 1, reset: now + 10 * 60_000 }); return false; }
  return ++t.n > TRY_LIMIT;
}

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
    case "alias": return setAlias(id, msg.name);
    case "request": { // 뷰어 → 호스트: 접속 요청 (to: 기기 키, alias: 별명 – 둘 중 하나 이상)
      if (tooMany(me.ip)) return send(id, { type: "error", text: "접속 시도가 너무 많아요. 10분 뒤에 다시 해 주세요." });
      let to = String(msg.to || "").replace(/[^\w-]/g, "").slice(0, 32);
      if (msg.alias !== undefined && msg.alias !== "") {
        const a = normAlias(msg.alias);
        const v = a && names.get(a.key);
        if (!v) return send(id, { type: "error", text: "그런 별명의 기기가 없어요. 별명을 다시 확인해 주세요." });
        // 저장된 기기로 접속하는데 같은 별명을 지금 다른 기기가 쓰고 있으면 막는다 (사칭 방지)
        if (to && to !== v.id) return send(id, { type: "error", text: `‘${v.show}’ 별명의 기기가 바뀌었어요. 저장된 기기와 다른 폰일 수 있어요. 상대에게 확인한 뒤 기기 목록에서 지우고 다시 추가하세요.`, code: "changed" });
        to = v.id;
      }
      if (!to) return send(id, { type: "error", text: "별명을 넣어 주세요." });
      if (to === id) return send(id, { type: "error", text: "내 기기예요. 다른 기기에서 접속해 주세요." });
      const target = clients.get(to);
      if (!target) return send(id, { type: "error", text: "상대 기기가 꺼져 있어요. 상대 폰에서 앱을 열어 달라고 하세요." });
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
        const v = me.alias && names.get(me.alias);
        send(to, { type: "accepted", from: id, name, alias: v && v.id === id ? v.show : "" });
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
  const ip = String(req.headers["x-forwarded-for"] || req.socket.remoteAddress || "").split(",")[0].trim();
  clients.set(id, { ws, ip, peer: null, pending: null, key: claim ? claim.key : null, alias: null });
  ws.isAlive = true;
  ws.on("pong", () => { ws.isAlive = true; });
  ws.send(JSON.stringify({ type: "hello", id }));
  ws.on("message", (raw) => { let m; try { m = JSON.parse(raw); } catch { return; } handle(id, m); });
  ws.on("close", () => { if (clients.get(id)?.ws === ws) { touchAlias(id); hangup(id); clients.delete(id); } });
});

// 끊긴 연결 정리
setInterval(() => {
  const now = Date.now();
  for (const [ip, t] of tries) if (now > t.reset) tries.delete(ip);
  for (const [k, v] of names) if (!clients.has(v.id) && now - v.seen > RESERVE) { names.delete(k); saveNames(); }
  for (const ws of wss.clients) {
    if (!ws.isAlive) { ws.terminate(); continue; }
    ws.isAlive = false; ws.ping();
  }
}, 30000).unref();

if (require.main === module) server.listen(PORT, () => console.log(`원격 화면 공유: http://localhost:${PORT}`));
module.exports = { server };
