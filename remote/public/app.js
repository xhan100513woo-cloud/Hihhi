"use strict";
// 원격 화면 공유 클라이언트
// 공유하는 쪽(호스트): 요청 수락 → 화면 선택 → offer 생성
// 보는 쪽(뷰어): 공유 링크 열기 → 연결 → 요청 → 수락되면 offer 받아 answer
// 원격 조작: 뷰어 입력 → 데이터 채널 → 호스트 브라우저 → 같은 PC의 도우미(127.0.0.1:47100) → 실제 마우스·키보드

const $ = (id) => document.getElementById(id);
const ICE = [{ urls: ["stun:stun.l.google.com:19302", "stun:stun1.l.google.com:19302"] }];
const CHUNK = 16 * 1024;

let ws, myId = null;
// 예전 공유 링크(#키)로 들어왔으면 그 기기에 연결한다
const joinKey = location.hash.slice(1).replace(/[^\w-]/g, "");
/** 지금 고른 저장된 기기 { id, alias, label } (별명 칸을 직접 고치면 해제) */
let picked = null, lastPw = "";
let pc = null, dc = null, localStream = null, role = null, peerId = null;
let pendingIce = [], statsTimer = null, incoming = null, sendQueue = Promise.resolve();

const shareUrl = (id) => `${location.origin}${location.pathname}#${id}`;
const fmtSize = (n) => n < 1024 ? `${n} B` : n < 1048576 ? `${(n / 1024).toFixed(1)} KB` : `${(n / 1048576).toFixed(1)} MB`;

/* ---------- 시그널링 서버 ---------- */
function connectServer() {
  const proto = location.protocol === "https:" ? "wss" : "ws";
  ws = new WebSocket(`${proto}://${location.host}/ws`);
  ws.onmessage = (e) => onSignal(JSON.parse(e.data));
  ws.onclose = () => {
    setStatus(false, "서버 연결 끊김 – 다시 연결 중…");
    myId = null; $("shareLink").value = "다시 연결 중…"; $("copyLink").disabled = true;
    if (pc) endSession("서버 연결이 끊어졌어요.");
    setTimeout(connectServer, 2000);
  };
}
const signal = (msg) => ws && ws.readyState === 1 && ws.send(JSON.stringify(msg));

function setStatus(on, text) {
  $("status").className = "status " + (on ? "on" : "off");
  $("status").textContent = text;
}

async function onSignal(m) {
  switch (m.type) {
    case "hello":
      myId = m.id; $("shareLink").value = shareUrl(m.id); $("copyLink").disabled = false;
      setStatus(true, "준비됨"); break;
    case "error":
      showConnectMsg(m.text, true); setConnecting(false);
      if (m.code === "changed" && picked) markChanged(picked.id);
      break;
    case "waiting": showConnectMsg($("joinPw").value ? "비밀번호 확인 중…" : "상대가 수락하기를 기다리는 중…"); break;
    case "notice": showConnectMsg(m.text); break;
    case "rejected": showConnectMsg("상대가 요청을 거절했어요.", true); setConnecting(false); break;
    case "request": showRequest(m.from, m.name); break;
    case "cancel": if (incoming === m.from) hideRequest(); break;
    case "accepted":
      // 별명이 있는 기기(앱)만 목록에 저장한다 (PC 브라우저 공유는 매번 바뀌는 임시 링크라서)
      if (m.alias) { saveDevice(m.from, m.alias); if (lastPw) sessionStorage.setItem("pw:" + m.from, lastPw); }
      startViewer(m.from, m.name || m.alias); break;
    case "offer": await onOffer(m.data); break;
    case "answer": await pc.setRemoteDescription(m.data); flushIce(); break;
    case "ice":
      if (pc && pc.remoteDescription) await pc.addIceCandidate(m.data).catch(() => {});
      else pendingIce.push(m.data);
      break;
    case "hangup": endSession("상대가 연결을 끊었어요."); break;
  }
}
function flushIce() { for (const c of pendingIce) pc.addIceCandidate(c).catch(() => {}); pendingIce = []; }

/* ---------- 홈 화면 ---------- */
function showConnectMsg(text, err) { $("connectMsg").textContent = text; $("connectMsg").className = "msg" + (err ? " err" : ""); }
function setConnecting(on) { $("connectForm").querySelector("button").textContent = on ? "취소" : "연결"; $("connectForm").dataset.busy = on ? "1" : ""; }

/* ---------- 기기 목록 (이 브라우저의 localStorage, 비밀번호는 저장 안 함) ---------- */
const loadDevices = () => { try { return JSON.parse(localStorage.getItem("devices") || "[]").filter((d) => d && typeof d.id === "string"); } catch { return []; } };
const storeDevices = (list) => localStorage.setItem("devices", JSON.stringify(list.slice(0, 30)));
const sameAlias = (a, b) => a.replace(/\s/g, "").toLowerCase() === b.replace(/\s/g, "").toLowerCase();
function saveDevice(id, alias) {
  const list = loadDevices().filter((d) => d.id !== id && !sameAlias(d.alias || "", alias));
  list.unshift({ id, alias, label: alias, used: Date.now() });
  storeDevices(list); renderDevices();
}
function markChanged(id) {
  storeDevices(loadDevices().map((d) => (d.id === id ? { ...d, changed: true } : d))); renderDevices();
}
function pickDevice(d) {
  picked = d;
  $("joinAlias").value = d.alias || d.label;
  $("joinPw").value = sessionStorage.getItem("pw:" + d.id) || "";
  renderDevices(); $("joinPw").focus();
}
function renderDevices() {
  const list = loadDevices(), ul = $("devices");
  $("devicesCard").hidden = list.length === 0;
  ul.innerHTML = "";
  for (const d of list) {
    const li = document.createElement("li");
    const b = document.createElement("button");
    b.type = "button"; b.className = "pick" + (picked && picked.id === d.id ? " sel" : "");
    const n = document.createElement("span"); n.textContent = (d.changed ? "⚠️ " : "📱 ") + d.label;
    const w = document.createElement("span"); w.className = "when";
    w.textContent = d.changed ? "기기가 바뀜 – 지우고 다시 추가" : new Date(d.used).toLocaleDateString();
    b.append(n, w); b.onclick = () => pickDevice(d);
    const x = document.createElement("button");
    x.type = "button"; x.className = "ghost"; x.textContent = "✕"; x.title = "목록에서 지우기";
    x.onclick = () => {
      if (!confirm(`‘${d.label}’을(를) 목록에서 지울까요?`)) return;
      if (picked && picked.id === d.id) picked = null;
      storeDevices(loadDevices().filter((e) => e.id !== d.id)); renderDevices();
    };
    li.append(b, x); ul.append(li);
  }
}
$("joinAlias").addEventListener("input", () => { if (picked) { picked = null; renderDevices(); } });
renderDevices();
if (joinKey) {
  picked = loadDevices().find((d) => d.id === joinKey) || { id: joinKey, alias: "", label: "링크로 받은 기기" };
  $("joinAlias").value = picked.alias || picked.label; $("joinAlias").readOnly = !picked.alias;
  $("joinPw").value = sessionStorage.getItem("pw:" + joinKey) || "";
  history.replaceState(null, "", location.pathname);
}
$("hostName").value = $("myName").value = localStorage.getItem("name") || "";
const myName = (field) => { const el = $(field); if (!el) return ""; const n = el.value.trim(); localStorage.setItem("name", n); return n; };
$("connectForm").addEventListener("submit", (e) => {
  e.preventDefault();
  if ($("connectForm").dataset.busy) { signal({ type: "cancel" }); setConnecting(false); showConnectMsg("요청을 취소했어요."); return; }
  if (!myId) return showConnectMsg("서버에 아직 연결되지 않았어요.", true);
  const alias = picked && !picked.alias ? "" : $("joinAlias").value.trim();
  const to = picked ? picked.id : "";
  if (!alias && !to) return showConnectMsg("기기 별명을 넣어 주세요.", true);
  const pw = $("joinPw").value; // 비워 두면 상대가 직접 수락해야 한다 (PC 공유 링크)
  setConnecting(true);
  lastPw = pw;
  if (to && pw) sessionStorage.setItem("pw:" + to, pw);
  signal({ type: "request", to, alias, name: myName("myName"), pw });
});
$("shareLink").onclick = (e) => e.target.select();
$("copyLink").onclick = async () => {
  if (!myId) return;
  try { await navigator.clipboard.writeText(shareUrl(myId)); } catch { $("shareLink").select(); document.execCommand("copy"); }
  $("copyLink").textContent = "복사됨"; setTimeout(() => ($("copyLink").textContent = "링크 복사"), 1200);
};

/* ---------- 접속 요청 (호스트) ---------- */
let incomingName = "";
function showRequest(from, name) {
  if (pc || incoming) return signal({ type: "reject", to: from });
  incoming = from; incomingName = name;
  $("modalText").textContent = `${name ? `“${name}” 님이` : "이름 없는 사용자가"} 내 화면을 보려고 해요.`;
  $("modal").hidden = false;
}
function hideRequest() { incoming = null; $("modal").hidden = true; }

$("rejectBtn").onclick = () => { signal({ type: "reject", to: incoming }); hideRequest(); };
$("acceptBtn").onclick = async () => {
  const from = incoming, name = incomingName; hideRequest();
  if (!navigator.mediaDevices?.getDisplayMedia) { alert("이 브라우저는 화면 공유를 지원하지 않아요. PC는 Chrome·Edge·Firefox를, 안드로이드 폰은 ‘원격 화면 공유’ 앱을 써 주세요."); return signal({ type: "reject", to: from }); }
  try {
    localStream = await navigator.mediaDevices.getDisplayMedia({
      video: { frameRate: 30, cursor: "always", displaySurface: "monitor" }, audio: true, monitorTypeSurfaces: "include",
    });
  } catch { return signal({ type: "reject", to: from }); }
  signal({ type: "accept", to: from, name: myName("hostName") });
  startHost(from, name);
};

/* ---------- WebRTC ---------- */
function makePc() {
  pc = new RTCPeerConnection({ iceServers: ICE });
  pc.onicecandidate = (e) => e.candidate && signal({ type: "ice", data: e.candidate });
  pc.onconnectionstatechange = () => {
    if (pc.connectionState === "failed") endSession("연결에 실패했어요. (방화벽/네트워크 환경 때문일 수 있어요)");
  };
}

async function startHost(viewer, name) {
  role = "host"; peerId = viewer; openSession();
  $("sessionTitle").textContent = `내 화면을 ${name ? `${name} 님에게` : "상대에게"} 공유 중`;
  $("video").srcObject = localStream;
  $("videoMsg").hidden = true;
  $("controlBtn").hidden = false;
  makePc();
  for (const t of localStream.getTracks()) {
    pc.addTrack(t, localStream);
    t.onended = () => { if (t.kind === "video") hangup("화면 공유를 중지했어요."); };
  }
  setupChannel(pc.createDataChannel("data"));
  const offer = await pc.createOffer();
  await pc.setLocalDescription(offer);
  signal({ type: "offer", data: pc.localDescription });
}

function startViewer(host, name) {
  role = "viewer"; peerId = host; setConnecting(false); showConnectMsg("");
  openSession();
  $("sessionTitle").textContent = name ? `${name} 님의 화면` : "상대 화면";
  $("videoMsg").textContent = "상대가 화면을 고르는 중…"; $("videoMsg").hidden = false;
  $("fullscreenBtn").hidden = false;
  wrap.classList.add("zoomable");
}

async function onOffer(offer) {
  makePc();
  pc.ontrack = (e) => {
    $("video").srcObject = e.streams[0];
    $("video").muted = false;
    $("video").play().catch(() => { $("video").muted = true; $("video").play(); });
    $("videoMsg").hidden = true;
  };
  pc.ondatachannel = (e) => setupChannel(e.channel);
  await pc.setRemoteDescription(offer);
  flushIce();
  await pc.setLocalDescription(await pc.createAnswer());
  signal({ type: "answer", data: pc.localDescription });
  startStats();
}

function startStats() {
  statsTimer = setInterval(async () => {
    if (!pc) return;
    (await pc.getStats()).forEach((s) => {
      if (s.type === "inbound-rtp" && s.kind === "video" && s.frameWidth)
        $("quality").textContent = `${s.frameWidth}×${s.frameHeight} · ${Math.round(s.framesPerSecond || 0)}fps`;
    });
  }, 1000);
}

/* ---------- 세션 화면 ---------- */
function openSession() {
  $("home").hidden = true; $("session").hidden = false;
  $("chat").innerHTML = ""; $("files").innerHTML = ""; $("quality").textContent = "";
  addChat("sys", "연결되었어요. 채팅과 파일 전송은 연결이 완료되면 쓸 수 있어요.");
}

function hangup(reason) { signal({ type: "hangup" }); endSession(reason); }
$("hangupBtn").onclick = () => hangup();

function endSession(reason) {
  clearInterval(statsTimer); statsTimer = null;
  if (dc) dc.close();
  if (pc) pc.close();
  if (localStream) localStream.getTracks().forEach((t) => t.stop());
  stopControl(); setViewerControl(false); resetView(); wrap.classList.remove("zoomable");
  $("controlBtn").hidden = true;
  pc = dc = localStream = role = peerId = incoming = null; pendingIce = [];
  $("video").srcObject = null;
  $("fullscreenBtn").hidden = true;
  $("session").hidden = true; $("home").hidden = false;
  setConnecting(false);
  showConnectMsg(reason || "연결을 끊었어요.");
  if (document.fullscreenElement) document.exitFullscreen();
}

$("fullscreenBtn").onclick = async () => {
  if (document.fullscreenElement) return document.exitFullscreen();
  await document.querySelector(".stage").requestFullscreen?.().catch(() => {});
  screen.orientation?.lock?.("landscape").catch(() => {});
};
if (!document.documentElement.requestFullscreen) $("fullscreenBtn").remove();

/* ---------- 데이터 채널: 채팅 + 파일 ---------- */
function setupChannel(ch) {
  dc = ch;
  dc.binaryType = "arraybuffer";
  dc.bufferedAmountLowThreshold = 1 << 20;
  dc.onopen = () => addChat("sys", "채팅·파일 전송 준비 완료");
  dc.onmessage = (e) => (typeof e.data === "string" ? onText(JSON.parse(e.data)) : onChunk(e.data));
}

function addChat(who, text) {
  const div = document.createElement("div");
  div.className = "bubble " + who;
  div.textContent = text;
  $("chat").append(div);
  $("chat").scrollTop = $("chat").scrollHeight;
}

$("chatForm").addEventListener("submit", (e) => {
  e.preventDefault();
  const text = $("chatInput").value.trim();
  if (!text || !dc || dc.readyState !== "open") return;
  dc.send(JSON.stringify({ t: "chat", text }));
  addChat("me", text);
  $("chatInput").value = "";
});

// 수신 중인 파일
let rx = null;
function onText(m) {
  if (m.t === "chat") addChat("them", m.text);
  else if (m.t === "input" && role === "host") forwardInput(m.e);
  else if (m.t === "control" && role === "viewer") setViewerControl(!!m.on, m.os);
  else if (m.t === "file-start") rx = { ...m, parts: [], got: 0, el: fileItem(`⬇ ${m.name}`, m.size) };
  else if (m.t === "file-end" && rx) {
    const url = URL.createObjectURL(new Blob(rx.parts, { type: rx.mime || "application/octet-stream" }));
    rx.el.innerHTML = "";
    const a = document.createElement("a");
    a.href = url; a.download = rx.name; a.textContent = `⬇ ${rx.name}`;
    rx.el.append(a, ` (${fmtSize(rx.size)}) 받기 완료`);
    addChat("sys", `파일을 받았어요: ${rx.name}`);
    rx = null;
  }
}
function onChunk(buf) {
  if (!rx) return;
  rx.parts.push(buf); rx.got += buf.byteLength;
  rx.el.querySelector("i").style.width = `${(rx.got / rx.size) * 100}%`;
}

function fileItem(label, size) {
  const el = document.createElement("div");
  el.className = "fileitem";
  el.innerHTML = `<div></div><div class="bar"><i></i></div>`;
  el.firstChild.textContent = `${label} (${fmtSize(size)})`;
  $("files").prepend(el);
  return el;
}

$("fileInput").addEventListener("change", (e) => {
  const list = [...e.target.files]; e.target.value = "";
  if (!dc || dc.readyState !== "open") return addChat("sys", "아직 연결이 준비되지 않았어요.");
  for (const f of list) sendQueue = sendQueue.then(() => sendFile(f)).catch(() => addChat("sys", `전송 실패: ${f.name}`));
});

async function sendFile(file) {
  const el = fileItem(`⬆ ${file.name}`, file.size);
  dc.send(JSON.stringify({ t: "file-start", name: file.name, size: file.size, mime: file.type }));
  for (let off = 0; off < file.size; off += CHUNK) {
    if (!dc || dc.readyState !== "open") throw new Error("closed");
    if (dc.bufferedAmount > dc.bufferedAmountLowThreshold) {
      await new Promise((r) => dc.addEventListener("bufferedamountlow", r, { once: true }));
    }
    dc.send(await file.slice(off, off + CHUNK).arrayBuffer());
    el.querySelector("i").style.width = `${Math.min(100, ((off + CHUNK) / file.size) * 100)}%`;
  }
  dc.send(JSON.stringify({ t: "file-end" }));
  el.querySelector("i").style.width = "100%";
  el.firstChild.textContent += " 보내기 완료";
}

/* ---------- 원격 조작: 호스트 쪽 (도우미와 연결) ---------- */
const AGENT_URL = "ws://127.0.0.1:47100";
let agent = null, controlOn = false, agentStopping = false;
const sendDc = (m) => dc && dc.readyState === "open" && dc.send(JSON.stringify(m));

function setControlState(state) {
  const b = $("controlBtn");
  b.classList.toggle("on", state === "on");
  b.textContent = state === "on" ? "🖱 원격 조작 끄기" : state === "connecting" ? "도우미 찾는 중…" : "🖱 원격 조작 허용";
  b.disabled = state === "connecting";
}

function startControl() {
  const settings = localStream?.getVideoTracks()[0]?.getSettings?.() || {};
  if (settings.displaySurface && settings.displaySurface !== "monitor")
    return showAgentHelp("원격 조작은 ‘전체 화면’을 공유할 때만 쓸 수 있어요. 연결을 끊고 다시 공유할 때 ‘전체 화면’을 골라 주세요.", true);
  setControlState("connecting");
  agentStopping = false;
  let ok = false;
  try { agent = new WebSocket(AGENT_URL); } catch { agent = null; setControlState("off"); return showAgentHelp(); }
  agent.onopen = () => agent.send(JSON.stringify({ t: "hello" }));
  agent.onmessage = (e) => {
    const m = JSON.parse(e.data);
    if (m.t === "info" && !ok) {
      ok = controlOn = true;
      setControlState("on");
      $("agentModal").hidden = true;
      sendDc({ t: "control", on: true });
      addChat("sys", "원격 조작을 허용했어요. 상대가 이 PC를 조작할 수 있어요.");
    }
  };
  agent.onclose = () => {
    agent = null; controlOn = false;
    setControlState("off");
    sendDc({ t: "control", on: false });
    if (ok) addChat("sys", "원격 조작이 꺼졌어요.");
    else if (!agentStopping) showAgentHelp();
  };
}

function stopControl() {
  agentStopping = true;
  if (agent) agent.close();
}

function forwardInput(e) {
  if (!controlOn || !agent || agent.readyState !== 1 || !e || typeof e !== "object") return;
  agent.send(JSON.stringify(e));
}

$("controlBtn").onclick = () => (agent ? stopControl() : startControl());

function showAgentHelp(msg, only) {
  $("agentMsg").textContent = msg || "이 PC에서 도우미 프로그램을 찾지 못했어요.";
  $("agentModal").querySelector(".os").hidden = !!only;
  $("agentRetry").hidden = !!only;
  $("macCmd").value = `curl -fsSL ${location.origin}/download/start.sh | bash`;
  $("agentModal").hidden = false;
}
$("agentClose").onclick = () => { $("agentModal").hidden = true; };
$("agentRetry").onclick = () => { $("agentModal").hidden = true; if (!agent) startControl(); };
$("copyMacCmd").onclick = () => { $("macCmd").select(); navigator.clipboard?.writeText($("macCmd").value).catch(() => document.execCommand("copy")); };

/* ---------- 원격 조작: 보는 쪽 (터치·마우스·키보드 → 신호) ---------- */
const wrap = document.querySelector(".video-wrap");
const video = $("video");
let viewerControl = false, remoteOs = "pc";
const sendInput = (e) => viewerControl && sendDc({ t: "input", e });

function setViewerControl(on, os) {
  remoteOs = os === "android" ? "android" : "pc";
  for (const el of $("controlBar").querySelectorAll("[data-os]")) el.hidden = el.dataset.os !== remoteOs;
  if (on && !viewerControl) addChat("sys", "상대가 원격 조작을 허용했어요. 화면을 눌러 조작해 보세요.");
  else if (!on && viewerControl) addChat("sys", "원격 조작이 꺼졌어요.");
  viewerControl = on;
  wrap.classList.toggle("control", on);
  $("controlBar").hidden = !on;
  $("controlBadge").hidden = !on;
}

// 화면(손가락) 좌표 → 상대 화면 안의 비율(0~1). 확대·레터박스를 반영한다.
function toNorm(cx, cy) {
  const r = video.getBoundingClientRect(), vw = video.videoWidth, vh = video.videoHeight;
  if (!vw || !vh) return null;
  const k = Math.min(r.width / vw, r.height / vh), w = vw * k, h = vh * k;
  const x = (cx - r.left - (r.width - w) / 2) / w, y = (cy - r.top - (r.height - h) / 2) / h;
  if (x < 0 || x > 1 || y < 0 || y > 1) return null;
  return { x: +x.toFixed(5), y: +y.toFixed(5) };
}

// 마우스 이동은 30ms에 한 번만 보낸다
let moveTimer = null, moveNext = null;
function sendMove(p) {
  if (!p) return;
  moveNext = p;
  if (moveTimer) return;
  sendInput({ t: "move", ...p }); moveNext = null;
  moveTimer = setTimeout(() => { moveTimer = null; if (moveNext) sendMove(moveNext); }, 30);
}
function flushMove() { clearTimeout(moveTimer); moveTimer = null; if (moveNext) sendInput({ t: "move", ...moveNext }); moveNext = null; }

// 확대/이동 (폰에서 작은 PC 화면을 크게 보기)
const view = { s: 1, x: 0, y: 0 };
function applyView() {
  const W = wrap.clientWidth, H = wrap.clientHeight;
  view.s = Math.min(5, Math.max(1, view.s));
  view.x = Math.min(0, Math.max(W - W * view.s, view.x));
  view.y = Math.min(0, Math.max(H - H * view.s, view.y));
  video.style.transform = view.s === 1 ? "" : `translate(${view.x}px, ${view.y}px) scale(${view.s})`;
  $("zoomReset").hidden = view.s === 1;
}
function resetView() { view.s = 1; view.x = view.y = 0; applyView(); }
$("zoomReset").addEventListener("pointerdown", (e) => { e.stopPropagation(); resetView(); });
window.addEventListener("resize", applyView);
video.addEventListener("resize", () => { if (video.videoWidth) wrap.style.setProperty("--ar", `${video.videoWidth} / ${video.videoHeight}`); applyView(); });

// --- 터치 제스처 ---
const pts = new Map();
const capture = (id) => { try { wrap.setPointerCapture(id); } catch {} };
let g = null, lastTap = null;
const LONG = 450, SLOP = 10;
const local = (p) => { const r = wrap.getBoundingClientRect(); return { x: p.x - r.left, y: p.y - r.top }; };
const two = () => { const [a, b] = [...pts.values()]; return { c: { x: (a.x + b.x) / 2, y: (a.y + b.y) / 2 }, d: Math.hypot(a.x - b.x, a.y - b.y) }; };

function tapAt(x, y, button, p0) {
  let p = p0 || toNorm(x, y);
  if (!p) return;
  const now = Date.now();
  // 빠른 두 번 탭은 같은 자리로 보내야 PC가 더블클릭으로 알아듣는다
  if (button === "left" && lastTap && now - lastTap.t < 400 && Math.hypot(x - lastTap.x, y - lastTap.y) < 30) p = lastTap.p;
  lastTap = button === "left" ? { t: now, x, y, p } : null;
  flushMove();
  sendInput({ t: "click", b: button, ...p });
}

wrap.addEventListener("pointerdown", (e) => {
  if (e.pointerType === "mouse") return mouseDown(e);
  if (!role || role !== "viewer") return;
  capture(e.pointerId);
  pts.set(e.pointerId, { x: e.clientX, y: e.clientY });
  if (pts.size === 1) {
    g = { n: 1, sx: e.clientX, sy: e.clientY, lx: e.clientX, ly: e.clientY, t0: Date.now(), mode: "pending", p0: toNorm(e.clientX, e.clientY) };
    const cur = g;
    g.timer = setTimeout(() => { if (cur.mode === "pending") { cur.mode = "long"; navigator.vibrate?.(25); } }, LONG);
  } else if (pts.size === 2) {
    if (g?.timer) clearTimeout(g.timer);
    if (g?.mode === "drag") { flushMove(); const p = toNorm(g.lx, g.ly); if (p) sendInput({ t: "up", b: "left", ...p }); }
    const { c, d } = two();
    const lc = local(c);
    g = { n: 2, c0: c, p0: toNorm(c.x, c.y), lc, d0: d, s0: view.s, px: (lc.x - view.x) / view.s, py: (lc.y - view.y) / view.s, t0: Date.now(), mode: "pending", acc: 0 };
  }
});

wrap.addEventListener("pointermove", (e) => {
  if (e.pointerType === "mouse") return mouseMove(e);
  if (!pts.has(e.pointerId) || !g) return;
  pts.set(e.pointerId, { x: e.clientX, y: e.clientY });
  if (g.n === 1) {
    const far = Math.hypot(e.clientX - g.sx, e.clientY - g.sy) > SLOP;
    if (g.mode === "pending" && far) {
      clearTimeout(g.timer);
      if (remoteOs === "android" && viewerControl && view.s === 1 && g.p0) {
        g.mode = "drag"; flushMove();
        sendInput({ t: "down", b: "left", ...g.p0 });
      } else g.mode = "pan";
    }
    if (g.mode === "long" && far) {
      g.mode = "drag";
      const p = g.p0;
      if (p) { sendInput({ t: "move", ...p }); sendInput({ t: "down", b: "left", ...p }); }
    }
    if (g.mode === "pan") { view.x += e.clientX - g.lx; view.y += e.clientY - g.ly; applyView(); }
    if (g.mode === "drag") sendMove(toNorm(e.clientX, e.clientY));
    g.lx = e.clientX; g.ly = e.clientY;
  } else if (g.n === 2 && pts.size === 2) {
    const { c, d } = two();
    if (g.mode === "pending") {
      if (Math.abs(d - g.d0) > 30) g.mode = "pinch";
      else if (Math.abs(c.y - g.c0.y) > 12) { g.mode = "scroll"; g.ly = c.y; }
    }
    if (g.mode === "pinch") {
      const lc = local(c);
      view.s = Math.min(5, Math.max(1, g.s0 * d / g.d0));
      view.x = lc.x - g.px * view.s; view.y = lc.y - g.py * view.s;
      applyView();
    } else if (g.mode === "scroll") {
      g.acc += c.y - g.ly; g.ly = c.y;
      const notches = Math.trunc(g.acc / 30);
      if (notches) { g.acc -= notches * 30; const p = toNorm(c.x, c.y); sendInput({ t: "scroll", dy: notches, ...(p || {}) }); }
    }
  }
});

function touchEnd(e) {
  if (e.pointerType === "mouse") return mouseUp(e);
  if (!pts.has(e.pointerId)) return;
  pts.delete(e.pointerId);
  if (!g) return;
  if (g.n === 1) {
    clearTimeout(g.timer);
    if (e.type === "pointerup") {
      if (g.mode === "pending") tapAt(g.sx, g.sy, "left", g.p0);
      else if (g.mode === "long") tapAt(g.sx, g.sy, "right", g.p0);
    }
    if (g.mode === "drag") { flushMove(); const p = toNorm(g.lx, g.ly); if (p) sendInput({ t: "up", b: "left", ...p }); }
    g = null;
  } else if (g.n === 2) {
    // 두 손가락 가볍게 탭 = 우클릭
    if (g.mode === "pending" && Date.now() - g.t0 < 300 && e.type === "pointerup") tapAt(g.c0.x, g.c0.y, "right", g.p0);
    g = pts.size ? { n: 0 } : null; // 남은 손가락은 무시
  } else if (!pts.size) g = null;
}
wrap.addEventListener("pointerup", touchEnd);
wrap.addEventListener("pointercancel", touchEnd);

// --- PC로 보는 경우: 마우스·휠·키보드 ---
const BTN = ["left", "middle", "right"];
let mouseHeld = 0;
function mouseDown(e) {
  if (!viewerControl) return;
  e.preventDefault(); wrap.focus();
  const p = toNorm(e.clientX, e.clientY);
  if (!p || !BTN[e.button]) return;
  capture(e.pointerId);
  mouseHeld++;
  flushMove(); sendInput({ t: "down", b: BTN[e.button], ...p });
}
function mouseMove(e) { if (viewerControl) sendMove(toNorm(e.clientX, e.clientY)); }
function mouseUp(e) {
  if (!viewerControl || !mouseHeld || !BTN[e.button]) return;
  mouseHeld--;
  const r = video.getBoundingClientRect();
  const p = toNorm(Math.min(Math.max(e.clientX, r.left), r.right), Math.min(Math.max(e.clientY, r.top), r.bottom));
  flushMove(); if (p) sendInput({ t: "up", b: BTN[e.button], ...p });
}
wrap.addEventListener("contextmenu", (e) => { if (viewerControl) e.preventDefault(); });
let wheelAcc = 0;
wrap.addEventListener("wheel", (e) => {
  if (!viewerControl) return;
  e.preventDefault();
  wheelAcc += e.deltaMode === 1 ? e.deltaY * 33 : e.deltaY;
  const notches = Math.trunc(wheelAcc / 100);
  if (notches) { wheelAcc -= notches * 100; sendInput({ t: "scroll", dy: -notches, ...(toNorm(e.clientX, e.clientY) || {}) }); }
}, { passive: false });

const KEYMAP = {
  Enter: "enter", Backspace: "backspace", Tab: "tab", Escape: "esc", Delete: "delete", Insert: "insert",
  ArrowLeft: "left", ArrowRight: "right", ArrowUp: "up", ArrowDown: "down",
  Home: "home", End: "end", PageUp: "pageup", PageDown: "pagedown", " ": "space", Meta: "win",
};
wrap.addEventListener("keydown", (e) => {
  if (!viewerControl || e.isComposing || e.key === "Process" || e.key === "Unidentified") return;
  if (["Control", "Alt", "Shift"].includes(e.key)) return;
  e.preventDefault();
  const key = KEYMAP[e.key] || (/^F\d{1,2}$/.test(e.key) ? e.key.toLowerCase() : e.key.length === 1 ? e.key.toLowerCase() : null);
  if (!key) return;
  const mods = [e.ctrlKey && "ctrl", e.altKey && "alt", e.metaKey && e.key !== "Meta" && "win"].filter(Boolean);
  if (mods.length) sendInput({ t: "hotkey", keys: [...mods, ...(e.shiftKey ? ["shift"] : []), key] });
  else if (e.key.length === 1) sendInput({ t: "text", s: e.key });
  else if (e.shiftKey) sendInput({ t: "hotkey", keys: ["shift", key] });
  else sendInput({ t: "key", k: key });
});

// --- 아래 조작 막대 (폰용 키보드) ---
$("typeForm").addEventListener("submit", (e) => {
  e.preventDefault();
  const s = $("typeInput").value;
  if (s) sendInput({ t: "text", s });
  $("typeInput").value = "";
});
$("controlBar").addEventListener("click", (e) => {
  if (!e.target.closest(".keys")) return;
  const b = e.target.closest("button");
  if (!b) return;
  if (b.dataset.key) sendInput({ t: "key", k: b.dataset.key });
  else if (b.dataset.hotkey) sendInput({ t: "hotkey", keys: b.dataset.hotkey.split(",") });
});

connectServer();
