"""원격 조작 도우미

화면을 공유하는 PC에서 실행해 두면, 같은 PC의 브라우저(공유 페이지)가 보내는
마우스·키보드 신호를 실제 입력으로 바꿔 준다.

- 127.0.0.1(이 PC 안)에서만 접속을 받는다. 다른 PC나 폰은 직접 붙을 수 없다.
- --allow 로 지정한 사이트(Origin)에서 온 연결만 받는다.
- 마우스를 화면 모서리로 빠르게 밀면 그 신호는 무시된다 (pyautogui 안전장치).

실행: python agent.py --allow https://내사이트주소
"""
import argparse
import asyncio
import json
import platform
import sys

try:  # 리눅스에서 tkinter가 없으면 mouseinfo가 프로그램을 끝내 버리므로 건너뛴다 (조작에는 필요 없음)
    import tkinter  # noqa: F401
except ImportError:
    sys.modules["mouseinfo"] = None

import pyautogui
import pyperclip
from websockets.asyncio.server import serve
from websockets.http11 import Response
from websockets.datastructures import Headers

PORT = 47100
IS_MAC = platform.system() == "Darwin"
IS_WIN = platform.system() == "Windows"

pyautogui.PAUSE = 0
pyautogui.FAILSAFE = True
pyautogui.MINIMUM_DURATION = 0

BUTTONS = {"left", "right", "middle"}
KEYS = set(pyautogui.KEYBOARD_KEYS)
MODS = {"ctrl", "alt", "shift", "win", "command", "option"}


def log(*a):
    print(*a, flush=True)


def to_screen(m):
    w, h = pyautogui.size()
    x = min(max(float(m["x"]), 0.0), 1.0)
    y = min(max(float(m["y"]), 0.0), 1.0)
    return round(x * (w - 1)), round(y * (h - 1))


def mod_key(k):
    """'mod' = 윈도우의 Ctrl / 맥의 Command"""
    if k == "mod":
        return "command" if IS_MAC else "ctrl"
    if k == "win" and IS_MAC:
        return "command"
    return k


def type_text(s):
    s = str(s)[:2000]
    if s.isascii() and s.isprintable():
        pyautogui.write(s)
    else:  # 한글 등은 클립보드 붙여넣기로 입력
        pyperclip.copy(s)
        pyautogui.hotkey(mod_key("mod"), "v")


def handle(m):
    t = m.get("t")
    if t == "move":
        pyautogui.moveTo(*to_screen(m), _pause=False)
    elif t in ("down", "up"):
        b = m.get("b", "left")
        if b not in BUTTONS:
            return
        x, y = to_screen(m)
        (pyautogui.mouseDown if t == "down" else pyautogui.mouseUp)(x, y, button=b, _pause=False)
    elif t == "click":
        b = m.get("b", "left")
        if b not in BUTTONS:
            return
        n = 2 if m.get("n") == 2 else 1
        pyautogui.click(*to_screen(m), clicks=n, interval=0.05, button=b, _pause=False)
    elif t == "scroll":
        dy = max(-20, min(20, int(m.get("dy", 0))))  # 휠 칸 수 (+는 위로)
        if "x" in m:
            pyautogui.moveTo(*to_screen(m), _pause=False)
        if dy:
            pyautogui.scroll(dy * 120 if IS_WIN else dy, _pause=False)
    elif t == "key":
        k = mod_key(str(m.get("k", "")))
        if k in KEYS:
            pyautogui.press(k, _pause=False)
    elif t == "hotkey":
        keys = [mod_key(str(k)) for k in m.get("keys", [])][:4]
        if keys and all(k in KEYS for k in keys) and any(k in MODS for k in keys[:-1]):
            pyautogui.hotkey(*keys, _pause=False)
    elif t == "text":
        type_text(m.get("s", ""))


def main():
    ap = argparse.ArgumentParser(description="원격 조작 도우미")
    ap.add_argument("--allow", action="append", required=True, help="허용할 사이트 주소 (예: https://example.com)")
    ap.add_argument("--port", type=int, default=PORT)
    args = ap.parse_args()
    allowed = {a.rstrip("/") for a in args.allow}

    def check_origin(connection, request):
        origin = request.headers.get("Origin", "")
        if origin not in allowed:
            log(f"[거부] 허용되지 않은 사이트의 연결: {origin or '(알 수 없음)'}")
            return Response(403, "Forbidden", Headers(), b"origin not allowed")
        return None

    async def session(ws):
        log("[연결] 공유 페이지와 연결됨 – 원격 조작이 켜졌어요.")
        try:
            async for raw in ws:
                try:
                    m = json.loads(raw)
                    if m.get("t") == "hello":
                        w, h = pyautogui.size()
                        await ws.send(json.dumps({"t": "info", "w": w, "h": h, "os": platform.system()}))
                    else:
                        handle(m)
                except pyautogui.FailSafeException:
                    pass
                except Exception as e:  # 잘못된 신호 하나로 멈추지 않게
                    log("[오류]", type(e).__name__, e)
        finally:
            log("[끊김] 원격 조작이 꺼졌어요.")

    async def run():
        async with serve(session, "127.0.0.1", args.port, process_request=check_origin, max_size=64 * 1024):
            log("=" * 50)
            log(" 원격 조작 도우미 실행 중")
            log(f" 허용된 사이트: {', '.join(sorted(allowed))}")
            log(" 공유 페이지에서 '원격 조작 허용'을 누르세요.")
            log(" 끝내려면 이 창을 닫거나 Ctrl+C")
            log("=" * 50)
            await asyncio.Future()

    try:
        asyncio.run(run())
    except KeyboardInterrupt:
        pass
    except OSError as e:
        log(f"[오류] 포트 {args.port}를 열 수 없어요. 도우미가 이미 실행 중인지 확인하세요. ({e})")
        sys.exit(1)


if __name__ == "__main__":
    main()
