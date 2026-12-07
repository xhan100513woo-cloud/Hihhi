// 뽀짝이 화면 동작: 표정, 드래그, 말풍선, 대화
const pet = document.getElementById("pet");
const bubble = document.getElementById("bubble");
const bubbleText = document.getElementById("bubble-text");
const chat = document.getElementById("chat");
const input = document.getElementById("chat-input");
const sendBtn = chat.querySelector('button[type="submit"]');

const MOODS = { 보통: null, 신남: "happy", 놀람: "surprised", 슬픔: "sad" };
const EXPRESSIONS = ["happy", "surprised", "sad", "think", "talk"];

const IDLE_LINES = [
  "삐빅~ 심심해!",
  "나 클릭하면 대화할 수 있어!",
  "오늘도 화이팅이야!",
  "물 마셨어? 삐빅!",
  "바탕화면 산책 중~",
  "잡아서 옮겨도 돼!",
  "흠냐... 졸려...",
];

let chatOpen = false;
let waiting = false;
let replyRaw = "";
let bubbleTimer = null;
let expressionTimer = null;

// ---------- 표정 ----------
function setExpression(name, ms) {
  clearTimeout(expressionTimer);
  pet.classList.remove(...EXPRESSIONS);
  if (name) pet.classList.add(name);
  if (ms) expressionTimer = setTimeout(() => setExpression(null), ms);
}

function scheduleBlink() {
  setTimeout(() => {
    pet.classList.add("blink");
    setTimeout(() => pet.classList.remove("blink"), 130);
    scheduleBlink();
  }, 2000 + Math.random() * 4000);
}
scheduleBlink();

// ---------- 말풍선 ----------
function showBubble(text, { error = false, hideAfter = 0 } = {}) {
  clearTimeout(bubbleTimer);
  bubble.classList.remove("hidden");
  bubble.classList.toggle("error", error);
  bubbleText.textContent = text;
  bubble.scrollTop = bubble.scrollHeight;
  if (hideAfter) bubbleTimer = setTimeout(hideBubble, hideAfter);
}

function hideBubble() {
  clearTimeout(bubbleTimer);
  bubble.classList.add("hidden");
}

// 가끔 혼잣말
setInterval(() => {
  if (chatOpen || waiting || !bubble.classList.contains("hidden")) return;
  if (Math.random() < 0.35) {
    showBubble(IDLE_LINES[Math.floor(Math.random() * IDLE_LINES.length)], { hideAfter: 4000 });
    setExpression("happy", 1500);
  }
}, 20000);

// ---------- 투명 부분 클릭 통과 ----------
let ignoring = true;
let dragging = false;
document.addEventListener("mousemove", (e) => {
  const overHit = !!(e.target.closest && e.target.closest(".hit"));
  const shouldIgnore = !overHit && !dragging;
  if (shouldIgnore !== ignoring) {
    ignoring = shouldIgnore;
    window.pet.ignoreMouse(ignoring);
  }
});

// ---------- 드래그 / 클릭 ----------
let down = null;
pet.addEventListener("pointerdown", async (e) => {
  if (e.button !== 0) return;
  pet.setPointerCapture(e.pointerId);
  down = { sx: e.screenX, sy: e.screenY, wx: 0, wy: 0, ready: false, moved: false };
  const [wx, wy] = await window.pet.getPosition();
  if (down) Object.assign(down, { wx, wy, ready: true });
});

pet.addEventListener("pointermove", (e) => {
  if (!down || !down.ready) return;
  const dx = e.screenX - down.sx;
  const dy = e.screenY - down.sy;
  if (!down.moved && Math.hypot(dx, dy) < 5) return;
  if (!down.moved) {
    down.moved = true;
    dragging = true;
    pet.classList.add("dragging");
    window.pet.setBusy(true);
    setExpression("surprised");
  }
  window.pet.move(down.wx + dx, down.wy + dy);
});

pet.addEventListener("pointerup", () => {
  if (!down) return;
  const wasDrag = down.moved;
  down = null;
  if (wasDrag) {
    dragging = false;
    pet.classList.remove("dragging");
    window.pet.setBusy(chatOpen);
    setExpression("happy", 1200);
    showBubble("휴~ 여기 좋다!", { hideAfter: 2000 });
  } else {
    toggleChat();
  }
});

pet.addEventListener("dblclick", () => {
  setExpression("happy", 1500);
});

// ---------- 걷기 ----------
window.pet.onWalk(({ walking, dir }) => {
  pet.classList.toggle("walking", walking);
  pet.classList.toggle("flip", dir < 0);
});

// ---------- 대화 ----------
function toggleChat(open = !chatOpen) {
  chatOpen = open;
  chat.classList.toggle("hidden", !open);
  window.pet.setBusy(open);
  if (open) {
    pet.classList.remove("walking");
    if (bubble.classList.contains("hidden")) {
      showBubble("삐빅! 무슨 일이야?");
    }
    setExpression("happy", 1200);
    setTimeout(() => input.focus(), 30);
  } else if (!waiting) {
    hideBubble();
  }
}

// 응답 맨 앞의 [기분:...] 표시를 떼어내고 표정으로 바꾼다
function parseReply(raw) {
  const m = raw.match(/^\s*\[기분:\s*([^\]]*)\]\s*/);
  if (m) return { mood: MOODS[m[1].trim()] ?? null, text: raw.slice(m[0].length) };
  // 표시가 아직 다 안 들어왔으면 잠깐 숨김
  if (/^\s*\[[^\]]*$/.test(raw) && raw.length < 12) return { mood: null, text: "" };
  return { mood: null, text: raw };
}

chat.addEventListener("submit", (e) => {
  e.preventDefault();
  const text = input.value.trim();
  if (!text || waiting) return;
  input.value = "";
  waiting = true;
  sendBtn.disabled = true;
  replyRaw = "";
  showBubble("");
  setExpression("think");
  window.pet.chat(text);
});

window.pet.onDelta((delta) => {
  replyRaw += delta;
  const { text } = parseReply(replyRaw);
  if (text) {
    if (!pet.classList.contains("talk")) setExpression("talk");
    showBubble(text);
  }
});

window.pet.onDone(({ error }) => {
  waiting = false;
  sendBtn.disabled = false;
  if (error) {
    showBubble(error, { error: true });
    setExpression("sad", 2500);
  } else {
    const { mood, text } = parseReply(replyRaw);
    showBubble(text || "삐빅?");
    setExpression(mood, mood ? 3000 : 0);
  }
  if (!chatOpen) bubbleTimer = setTimeout(hideBubble, 8000);
  else input.focus();
});

input.addEventListener("keydown", (e) => {
  if (e.key === "Escape") toggleChat(false);
});

document.getElementById("btn-reset").addEventListener("click", () => {
  window.pet.reset();
  showBubble("삐빅! 기억을 지웠어. 새로 시작하자!");
  setExpression("surprised", 1200);
  input.focus();
});
document.getElementById("btn-close").addEventListener("click", () => toggleChat(false));
document.getElementById("btn-quit").addEventListener("click", () => window.pet.quit());

// 시작 인사
setTimeout(() => {
  showBubble("안녕! 나는 뽀짝이야. 클릭하면 대화할 수 있어!", { hideAfter: 5000 });
  setExpression("happy", 2000);
}, 600);
