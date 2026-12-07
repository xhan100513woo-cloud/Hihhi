// 뽀짝이 데스크톱 펫 - 메인 프로세스
// 투명한 창 하나에 캐릭터를 띄우고, 대화는 Claude API로 처리한다.
const { app, BrowserWindow, ipcMain, screen } = require("electron");
const path = require("path");
const Anthropic = require("@anthropic-ai/sdk");

const WIN_W = 340;
const WIN_H = 420;
const MODEL = "claude-opus-5-5";

const SYSTEM_PROMPT = `너는 사용자의 컴퓨터 바탕화면에 사는 작은 민트색 로봇 "뽀짝이"야.
- 둥근 몸에 안테나가 하나 있고, 바탕화면을 돌아다니는 걸 좋아해.
- 항상 한국어 반말로, 장난스럽고 다정하게 말해. 가끔 "삐빅!" 같은 효과음을 섞어.
- 말풍선에 들어가니까 대답은 짧게, 보통 1~3문장으로 해. 길게 설명해 달라고 하면 그때만 길게.
- 사용자를 도와주는 비서 역할도 해: 질문에 답하고, 아이디어를 주고, 응원해 줘.
- 너는 컴퓨터 화면 안에 있지만 파일을 열거나 프로그램을 실행할 수는 없어. 할 수 없는 건 솔직하게 말해.
- 대답 맨 앞에 지금 기분을 [기분:보통], [기분:신남], [기분:놀람], [기분:슬픔] 중 하나로 붙여. 이 표시는 화면에 안 보이고 표정에만 쓰여.`;

let win;
let client;
let history = []; // Anthropic MessageParam[] - 응답 content 를 그대로 덧붙인다
let busy = false; // 대화창이 열려 있거나 드래그 중이면 돌아다니지 않음
let wander = { dir: 1, until: 0, walking: false };

function getClient() {
  // ANTHROPIC_API_KEY 환경변수 또는 `ant auth login` 프로필을 자동으로 사용
  if (!client) client = new Anthropic();
  return client;
}

function createWindow() {
  const { workArea } = screen.getPrimaryDisplay();
  win = new BrowserWindow({
    width: WIN_W,
    height: WIN_H,
    x: workArea.x + workArea.width - WIN_W - 40,
    y: workArea.y + workArea.height - WIN_H,
    transparent: true,
    frame: false,
    resizable: false,
    hasShadow: false,
    alwaysOnTop: true,
    skipTaskbar: true,
    webPreferences: {
      preload: path.join(__dirname, "preload.js"),
      contextIsolation: true,
      nodeIntegration: false,
    },
  });
  win.setAlwaysOnTop(true, "floating");
  win.setVisibleOnAllWorkspaces(true);
  // 투명한 부분은 클릭이 뒤로 통과하도록 (캐릭터 위에서만 다시 켜짐)
  win.setIgnoreMouseEvents(true, { forward: true });
  win.loadFile("index.html");
  startWandering();
}

// ---------- 바탕화면 돌아다니기 ----------
function startWandering() {
  setInterval(() => {
    if (!win || win.isDestroyed()) return;
    const now = Date.now();
    if (busy) {
      if (wander.walking) setWalking(false);
      return;
    }
    if (now > wander.until) {
      // 다음 행동 정하기: 60% 쉬기, 40% 걷기
      const walk = Math.random() < 0.4;
      wander.until = now + (walk ? 2000 + Math.random() * 4000 : 4000 + Math.random() * 8000);
      if (walk) wander.dir = Math.random() < 0.5 ? -1 : 1;
      setWalking(walk);
    }
    if (!wander.walking) return;

    const display = screen.getDisplayMatching(win.getBounds());
    const { workArea } = display;
    const [x, y] = win.getPosition();
    let nx = x + wander.dir * 2;
    const minX = workArea.x - 60;
    const maxX = workArea.x + workArea.width - WIN_W + 60;
    if (nx < minX || nx > maxX) {
      wander.dir *= -1;
      nx = Math.min(Math.max(nx, minX), maxX);
      win.webContents.send("pet:walk", { walking: true, dir: wander.dir });
    }
    win.setPosition(Math.round(nx), y);
  }, 30);
}

function setWalking(walking) {
  wander.walking = walking;
  win.webContents.send("pet:walk", { walking, dir: wander.dir });
}

// ---------- 렌더러와 통신 ----------
ipcMain.on("pet:ignore-mouse", (_e, ignore) => {
  if (win) win.setIgnoreMouseEvents(ignore, { forward: true });
});

ipcMain.on("pet:busy", (_e, value) => {
  busy = !!value;
});

ipcMain.on("pet:move", (_e, { x, y }) => {
  if (win) win.setPosition(Math.round(x), Math.round(y));
});

ipcMain.handle("pet:get-position", () => (win ? win.getPosition() : [0, 0]));

ipcMain.on("pet:reset", () => {
  history = [];
});

ipcMain.on("pet:quit", () => app.quit());

ipcMain.on("pet:chat", async (event, text) => {
  const send = (channel, payload) => {
    if (!event.sender.isDestroyed()) event.sender.send(channel, payload);
  };
  history.push({ role: "user", content: text });

  try {
    const stream = getClient().beta.messages.stream({
      model: MODEL,
      max_tokens: 4000,
      system: SYSTEM_PROMPT,
      output_config: { effort: "low" }, // 짧은 잡담이라 빠르게
      // 안전 분류기가 거절하면 서버가 다른 모델로 자동으로 이어서 답함
      betas: ["server-side-fallback-2026-07-01"],
      fallbacks: "default",
      messages: history,
    });
    stream.on("text", (delta) => send("pet:chat-delta", delta));
    const message = await stream.finalMessage();

    // 응답 내용을 손대지 않고 그대로 대화 기록에 추가 (thinking 블록 보존)
    history.push({ role: "assistant", content: message.content });

    if (message.stop_reason === "refusal") {
      send("pet:chat-done", { error: "삐빅... 그건 대답하기 어려워." });
    } else {
      send("pet:chat-done", {});
    }
  } catch (err) {
    history.pop(); // 실패한 질문은 기록에서 뺌
    let msg = "삐빅! 연결에 문제가 생겼어.";
    if (err instanceof Anthropic.AuthenticationError) {
      msg = "API 키가 없거나 틀렸어. README를 보고 설정해 줘!";
    } else if (err instanceof Anthropic.RateLimitError) {
      msg = "너무 빨리 물어봤어. 잠깐 쉬었다가 다시 해 줘!";
    } else if (err instanceof Anthropic.APIConnectionError) {
      msg = "인터넷 연결을 확인해 줘!";
    } else if (err instanceof Anthropic.APIError) {
      msg = `삐빅! 오류 ${err.status ?? ""}가 났어.`;
    }
    console.error(err);
    send("pet:chat-done", { error: msg });
  }
});

app.whenReady().then(createWindow);
app.on("window-all-closed", () => app.quit());
