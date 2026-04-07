@echo off
title IntelliDraw - 环境清理
echo ========================================
echo       IntelliDraw 智能画板 - 清理环境
echo ========================================
echo.
echo [警告] 此操作将删除：
echo  - Python 虚拟环境 (.venv)
echo  - 所有 .pyc / __pycache__ 缓存文件
echo.
echo  (保护机制：您的测试图片和视频媒体文件将安全保留，不会被删除)
echo.
echo 按任意键继续，或直接关闭此窗口取消操作...
pause >nul

echo.
echo [提示] 正在清理虚拟环境 (.venv)...
if exist ".venv" rmdir /s /q .venv

echo [提示] 正在清理 Python 缓存 (__pycache__)...
for /f "delims=" %%i in ('dir /A:D /S /B "__pycache__" 2^>nul') do (
    rmdir /S /Q "%%i"
)

echo.
echo ========================================
echo 清理完成！您的项目现已恢复至初始状态。
echo ========================================
pause
