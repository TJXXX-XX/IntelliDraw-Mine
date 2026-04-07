@echo off
title IntelliDraw - 后端环境安装
echo ========================================
echo       IntelliDraw 智能画板 - 环境安装
echo ========================================
echo.
echo 正在检查 Python 环境...
python --version >nul 2>&1
if %errorlevel% neq 0 (
    echo [错误] 未检测到 Python，请确保已安装 Python 并在安装时勾选了 "Add to PATH"。
    pause
    exit /b
)

echo [提示] 正在创建虚拟环境 (.venv)...
python -m venv .venv
if %errorlevel% neq 0 (
    echo [错误] 虚拟环境创建失败！
    pause
    exit /b
)

echo [提示] 正在激活虚拟环境...
call .venv\Scripts\activate.bat

echo [提示] 正在配置清华大学 pip 镜像源加速下载...
python -m pip config set global.index-url https://pypi.tuna.tsinghua.edu.cn/simple

echo [提示] 正在升级 pip...
python -m pip install --upgrade pip -q

echo [提示] 正在安装依赖包 (如卡住请耐心等待，这可能需要几分钟)...
cd server
pip install -r requirements.txt
pip install qrcode[pil] colorama
cd ..

echo.
echo ========================================
echo 安装完成！
echo 请运行 2_启动后端服务.bat 来启动服务器。
echo ========================================
pause
