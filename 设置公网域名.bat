@echo off
chcp 65001 >nul
cd /d "%~dp0"
echo.
echo   设置公网更新地址
echo   ============================================
echo.
echo   用途：拿到 Cloudflare Pages（或其他静态托管）分配的
echo         域名后，运行本脚本一次性改好网站与 App 源码。
echo.
echo   示例域名：https://laoda-schedule.pages.dev
echo.
set /p DOMAIN=请输入你的站点地址（含 https://，结尾不要带 /）: 
if "%DOMAIN%"=="" (
  echo   [取消] 未输入
  pause
  exit /b 1
)
echo.
node set-domain.js "%DOMAIN%"
echo.
pause
