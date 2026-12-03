@echo off
setlocal
chcp 65001 >nul
cd /d "%~dp0"
echo 本脚本仅准备发布目录并打包，不会部署线上。
set "VER=%~1"
if not defined VER set /p "VER=输入已构建版本号，回车读取工程产物: "
node prepare-release.js "%VER%"
if errorlevel 1 goto fail
node build-deploy-zip.js
if errorlevel 1 goto fail
echo 本地发布包准备完成。部署线上请使用一键发布.bat。
pause
exit /b 0
:fail
echo 准备失败，未执行部署。
pause
exit /b 1
