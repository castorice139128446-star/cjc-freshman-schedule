@echo off
setlocal enabledelayedexpansion
chcp 65001 >nul
cd /d "%~dp0"
title 牢大课程表 · 一键发布到线上

set "PROJECT=laoda-schedule"
set "DOMAIN=https://laodakebiao.top"

echo.
echo   ======================================================
echo        牢大课程表 · 一键发布到线上 (EdgeOne)
echo   ======================================================
echo.

rem APK 只从 release-config.json 指向的工程产物读取；先预检，再登录或部署。
if "%~1"=="--check" (
  node prepare-release.js --check
  exit /b !errorlevel!
)
set "VER=%~1"
if not defined VER set /p "VER=  输入已构建版本号，回车自动读取工程产物版本: "
node prepare-release.js "%VER%"
if errorlevel 1 goto fail_latest
node verify-release.js
if errorlevel 1 goto fail_latest

rem ============================================================
rem  0. 检查 CLI
rem ============================================================
where edgeone >nul 2>nul
if not errorlevel 1 goto cli_ok
echo   [!] 未检测到 EdgeOne CLI，正在安装...
call npm install -g edgeone --registry=https://registry.npmmirror.com
if errorlevel 1 goto fail_cli
:cli_ok

rem ============================================================
rem  1. 鉴权
rem ============================================================
set "TOKEN_ARG="
set "AUTH_OK=0"

rem 1a) .edgeone-token 文件（推荐）
if not exist ".edgeone-token" goto auth_env
for /f "usebackq delims=" %%L in (".edgeone-token") do (
  if not defined TOKEN set "TOKEN=%%L"
)
if not defined TOKEN goto auth_env
set "TOKEN_ARG=-t !TOKEN!"
set "AUTH_OK=1"
echo   [i] 使用 .edgeone-token 里的 API Token
goto auth_done

rem 1b) 环境变量
:auth_env
if "%EDGEONE_API_TOKEN%"=="" goto auth_login
set "TOKEN_ARG=-t %EDGEONE_API_TOKEN%"
set "AUTH_OK=1"
echo   [i] 使用环境变量 EDGEONE_API_TOKEN
goto auth_done

rem 1c) 已登录
:auth_login
call edgeone whoami >nul 2>nul
if errorlevel 1 goto do_login
set "AUTH_OK=1"
echo   [i] 已登录
goto auth_done

:do_login
echo.
echo   ------------------------------------------------------
echo     [!] 尚未登录 EdgeOne，无法部署
echo   ------------------------------------------------------
echo.
echo     现在开始登录：会弹出浏览器，请在浏览器里完成授权。
echo     若让选择站点，请选 China（国内站）。
echo.
pause
call edgeone login
if errorlevel 1 goto fail_login
echo.
echo   [OK] 登录完成
set "AUTH_OK=1"

:auth_done

rem ============================================================
rem  4. 打包（手动上传时用）
rem ============================================================
echo.
echo   2) 生成手动上传用的压缩包 ...
node build-deploy-zip.js
if errorlevel 1 goto fail_zip

rem ============================================================
rem  5. 部署
rem ============================================================
echo.
echo   3) 上传到 EdgeOne（项目 !PROJECT!，生产环境）...
echo.
node verify-release.js
if errorlevel 1 goto fail_latest
call edgeone makers deploy dist -n !PROJECT! -e production !TOKEN_ARG!
if errorlevel 1 goto fail_deploy

echo.
echo   ======================================================
echo     发布完成
echo   ======================================================
echo.
echo     站点地址 : %DOMAIN%
echo     生效时间 : 通常 1 分钟内
echo.
echo     核对方法：双击「检查线上.bat」
echo.
pause
exit /b 0

rem ============================================================
rem  出错处理
rem ============================================================
:fail_cli
echo.
echo   [失败] CLI 安装失败，请检查网络后重试
pause
exit /b 1

:fail_login
echo.
echo   [失败] 登录未完成。
echo.
echo   改用 API Token 的方式：
echo     1. 打开 https://console.cloud.tencent.com/edgeone/pages?tab=api
echo     2. 切到「API Token」页签，创建 API Token
echo     3. 把 token 存成本目录下的 .edgeone-token 文件（纯文本一行）
echo     4. 重新运行本脚本
echo.
pause
exit /b 1

:fail_latest
echo.
echo   [失败] 发布预检或准备失败，未执行部署
pause
exit /b 1

:fail_zip
echo.
echo   [失败] 打包出错
pause
exit /b 1

:fail_deploy
echo.
echo   ======================================================
echo     部署失败，请把上面的错误信息发给我
echo   ======================================================
pause
exit /b 1
