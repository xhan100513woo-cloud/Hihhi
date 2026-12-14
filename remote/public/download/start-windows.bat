@echo off
chcp 65001 >nul
title 원격 조작 도우미
setlocal
set "SITE=__SITE__"
set "DIR=%LOCALAPPDATA%\remote-agent"
set "PYEXE=%LOCALAPPDATA%\Programs\Python\Python312\python.exe"
if not exist "%DIR%" mkdir "%DIR%"

set PY=
where py >nul 2>nul && set PY=py -3
if not defined PY if exist "%PYEXE%" set PY="%PYEXE%"
if defined PY goto have_python

echo 파이썬이 없어서 설치합니다. 1~2분 정도 걸려요...
winget install -e --id Python.Python.3.12 --scope user --accept-source-agreements --accept-package-agreements
if exist "%PYEXE%" set PY="%PYEXE%"
if defined PY goto have_python
echo.
echo 파이썬 자동 설치에 실패했어요.
echo https://www.python.org/downloads/ 에서 파이썬을 설치한 뒤 이 파일을 다시 실행해 주세요.
pause
exit /b 1

:have_python
echo 도우미 프로그램을 준비하는 중...
curl -fsSL "%SITE%/download/agent.py" -o "%DIR%\agent.py"
if errorlevel 1 goto fail
%PY% -m pip install --user -q --disable-pip-version-check pyautogui pyperclip "websockets>=13"
if errorlevel 1 goto fail
set PYTHONIOENCODING=utf-8
%PY% "%DIR%\agent.py" --allow "%SITE%"
pause
exit /b 0

:fail
echo.
echo 준비 중에 문제가 생겼어요. 인터넷 연결을 확인하고 다시 실행해 주세요.
pause
exit /b 1
