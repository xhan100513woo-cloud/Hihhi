# 뽀짝이 - 바탕화면 AI 펫

바탕화면 위를 돌아다니는 작은 민트색 로봇 **뽀짝이**예요. 클릭하면 말풍선으로 대화할 수 있고, 대답은 Claude AI가 해요.

## 기능
- 항상 맨 위에 떠 있는 투명 창. 캐릭터가 아닌 곳은 클릭이 뒤로 통과해요.
- 화면 아래쪽을 혼자 걸어 다녀요. 마우스로 잡아서 옮길 수도 있어요.
- 캐릭터를 **클릭**하면 대화창이 열려요. 대답이 실시간으로 말풍선에 써져요.
- 대답 기분에 따라 표정이 바뀌어요 (신남, 놀람, 슬픔, 생각 중, 말하는 중).
- 가끔 혼잣말을 해요.
- 대화창 버튼: **새 대화**(기억 지우기), **닫기**(Esc), **종료**.

## 설치와 실행
[Node.js](https://nodejs.org) 20 이상이 필요해요.

```bash
cd desktop-pet
npm install
```

Claude API 인증을 한 번 해 주세요. 둘 중 하나만 하면 돼요.

1. 브라우저 로그인 (Claude Console 계정, API 키를 따로 만들 필요 없음)
   ```bash
   ant auth login
   ```
2. 또는 [Claude Console](https://platform.claude.com)에서 API 키를 만들어 환경변수로 설정
   ```bash
   # macOS / Linux
   export ANTHROPIC_API_KEY=sk-ant-...
   # Windows PowerShell
   $env:ANTHROPIC_API_KEY="sk-ant-..."
   ```

그 다음 실행:

```bash
npm start
```

## 요금
대화할 때마다 Claude API 사용량만큼 요금이 나와요 (모델: `claude-opus-5-5`, 빠르게 답하도록 effort `low`).
대화가 길어질수록 매번 보내는 기록이 커지니까, 주제가 바뀌면 **새 대화** 버튼을 눌러 주세요.

## 바꿔 보기
- 성격/말투: `main.js`의 `SYSTEM_PROMPT`
- 생김새/색깔: `index.html`의 SVG
- 혼잣말: `renderer.js`의 `IDLE_LINES`
- 걷는 빈도/속도: `main.js`의 `startWandering()`
