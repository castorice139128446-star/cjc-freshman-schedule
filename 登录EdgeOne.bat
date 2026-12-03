@echo off
chcp 65001 >nul
cd /d "%~dp0"
title 登录 EdgeOne

echo.
echo   ======================================================
echo        登录 EdgeOne（只需做一次）
echo   ======================================================
echo.
echo   现在会弹出浏览器，请在浏览器里完成授权。
echo   如果让你选择站点，请选 China（国内站）。
echo.
pause

where edgeone >nul 2>nul
if errorlevel 1 (
  echo   [!] 未检测到 EdgeOne CLI，正在安装...
  npm install -g edgeone --registry=https://registry.npmmirror.com
  if errorlevel 1 (
    echo   [失败] 安装失败
    pause
    exit /b 1
  )
)

edgeone login
if errorlevel 1 (
  echo.
  echo   [失败] 登录未完成
  pause
  exit /b 1
)

echo.
echo   ---- 确认登录状态 ----
edgeone whoami

echo.
echo   [OK] 完成。之后双击「一键发布.bat」即可发布。
pause
