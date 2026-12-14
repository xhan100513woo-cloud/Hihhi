"use strict";
// 원격 화면 공유 클라이언트
// 공유하는 쪽(호스트): 요청 수락 → 화면 선택 → offer 생성
// 보는 쪽(뷰어): 공유 링크 열기 → 연결 → 요청 → 수락되면 offer 받아 answer

const $ = (id) => document.getElementById(id);
const ICE = [{ urls: ["stun:stun.l.google.com:19302", "stun:stun1.l.google.com:19302"] }];
const CHUNK = 16 * 1024;

let ws, myId = null;
// 공유 링크(#키)로 들어왔으면 그 상대에게 연결한다
const joinKey = location.hash.slice(1).replace(/[^\w-]/g, "");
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
    case "error": showConnectMsg(m.text, true); setConnecting(false); break;
    case "waiting": showConnectMsg("상대가 수락하기를 기다리는 중…"); break;
    case "rejected": showConnectMsg("상대가 요청을 거절했어요.", true); setConnecting(false); break;
    case "request": showRequest(m.from, m.name); break;
    case "cancel": if (incoming === m.from) hideRequest(); break;
    case "accepted": startViewer(m.from, m.name); break;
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

if (joinKey) { $("joinCard").hidden = false; $("viewCard").hidden = true; }
$("myName").value = $("hostName").value = localStorage.getItem("name") || "";
const myName = (field) => { const n = $(field).value.trim(); localStorage.setItem("name", n); return n; };
$("connectForm").addEventListener("submit", (e) => {
  e.preventDefault();
  if ($("connectForm").dataset.busy) { signal({ type: "cancel" }); setConnecting(false); showConnectMsg("요청을 취소했어요."); return; }
  if (!myId) return showConnectMsg("서버에 아직 연결되지 않았어요.", true);
  setConnecting(true);
  signal({ type: "request", to: joinKey, name: myName("myName") });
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
  if (!navigator.mediaDevices?.getDisplayMedia) { alert("이 브라우저는 화면 공유를 지원하지 않아요. PC용 Chrome·Edge·Firefox를 써 주세요."); return signal({ type: "reject", to: from }); }
  try {
    localStream = await navigator.mediaDevices.getDisplayMedia({ video: { frameRate: 30 }, audio: true });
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
  pc = dc = localStream = role = peerId = incoming = null; pendingIce = [];
  $("video").srcObject = null;
  $("fullscreenBtn").hidden = true;
  $("session").hidden = true; $("home").hidden = false;
  setConnecting(false);
  showConnectMsg(reason || "연결을 끊었어요.");
  if (document.fullscreenElement) document.exitFullscreen();
}

$("fullscreenBtn").onclick = () => document.querySelector(".video-wrap").requestFullscreen?.();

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

connectServer();
