@echo off
title IntelliDraw - 后端服务运行中
echo ========================================
echo       IntelliDraw 智能画板 - 启动服务
echo ========================================
echo.

if not exist ".venv\Scripts\activate.bat" (
    echo [错误] 未找到虚拟环境！请先运行 1_一键安装环境.bat
    pause
    exit /b
)

echo [提示] 正在激活虚拟环境...
call .venv\Scripts\activate.bat
cd server

echo [提示] 正在启动 FastAPI 后端服务...
python main.py --qr

pause
