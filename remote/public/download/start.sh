#!/bin/bash
# 원격 조작 도우미 (Mac / Linux)
set -e
SITE="__SITE__"
DIR="$HOME/.remote-agent"
mkdir -p "$DIR"
if ! command -v python3 >/dev/null 2>&1; then
  echo "python3가 필요해요. Mac은 터미널에 xcode-select --install 을 입력해 설치한 뒤 다시 실행하세요."
  exit 1
fi
echo "도우미 프로그램을 준비하는 중..."
curl -fsSL "$SITE/download/agent.py" -o "$DIR/agent.py"
[ -x "$DIR/venv/bin/python" ] || python3 -m venv "$DIR/venv"
"$DIR/venv/bin/pip" install -q --disable-pip-version-check pyautogui pyperclip "websockets>=13"
if [ "$(uname)" = "Darwin" ]; then
  echo "처음 한 번: 시스템 설정 > 개인정보 보호 및 보안 > 손쉬운 사용 에서 '터미널'을 켜야 조작돼요."
fi
exec "$DIR/venv/bin/python" "$DIR/agent.py" --allow "$SITE"
