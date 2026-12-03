@echo off
chcp 65001 >nul
cd /d "%~dp0"
echo.
echo   牢大课程表 - 更新站点
echo   ============================================
echo.
where node >nul 2>nul
if errorlevel 1 (
  echo   [错误] 没有找到 Node.js，请先安装：https://nodejs.org/
  echo.
  pause
  exit /b 1
)
node server.js 8080
pause
