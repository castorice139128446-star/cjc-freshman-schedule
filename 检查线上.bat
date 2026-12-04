@echo off
chcp 65001 >nul
cd /d "%~dp0"
title 检查线上状态

set "HOST=laodakebiao.top"
set "DOMAIN=https://%HOST%"

echo.
echo   ======================================================
echo     检查线上状态
echo   ======================================================
echo.

echo   --- 1) 线上 latest.json 的版本号 ---
curl -s -k "%DOMAIN%/latest.json" -o "%TEMP%\laoda-latest.json"
if errorlevel 1 (
  echo   [失败] 无法访问
) else (
  findstr /c:"tag_name" "%TEMP%\laoda-latest.json"
)

echo.
echo   --- 2) 线上首页是否为新版 ---
curl -s -k -o "%TEMP%\laoda-index.html" -w "   HTTP %%{http_code}   %%{size_download} 字节\n" "%DOMAIN%/"
findstr /c:"class=\"bg-wash\"" "%TEMP%\laoda-index.html" >nul 2>nul
if errorlevel 1 (
  echo   [!] 首页是【旧版】（非新版浅色主题）
) else (
  echo   [OK] 首页是【新版】（晨光浅色主题）
)

echo.
echo   --- 3) HTTPS 证书（关键）---
rem /A 会正常校验证书：证书没问题才返回 0
curl -s -o NUL "%DOMAIN%/" >nul 2>nul
if errorlevel 1 (
  echo   [X] 证书【不匹配】-- 浏览器会提示风险网站，
  echo       App 的「检查更新」也会失败
  echo.
  echo       解决：Makers 控制台 - 域名管理 - %HOST%
  echo             在 HTTPS 列点「配置」- 申请免费证书 - 自动验证 - 保存
) else (
  echo   [OK] 证书有效，HTTPS 正常
)

echo.
echo   --- 4) 当前实际提供的证书主体 ---
rem 用 PowerShell 读证书，脚本里内嵌最小实现
powershell -NoProfile -Command ^
  "try{" ^
  " $c=New-Object Net.Sockets.TcpClient('%HOST%',443);" ^
  " $s=New-Object Net.Security.SslStream($c.GetStream(),$false,({$true} -as [Net.Security.RemoteCertificateValidationCallback]));" ^
  " $s.AuthenticateAsClient('%HOST%');" ^
  " $x=New-Object Security.Cryptography.X509Certificates.X509Certificate2($s.RemoteCertificate);" ^
  " Write-Host ('   主体: '+$x.Subject);" ^
  " Write-Host ('   到期: '+$x.NotAfter.ToString('yyyy-MM-dd'));" ^
  " if($x.Subject -match 'laodakebiao'){Write-Host '   [OK] 证书包含本域名'}else{Write-Host '   [X] 证书不含本域名（还是默认证书）'};" ^
  " $s.Dispose();$c.Dispose()" ^
  "}catch{Write-Host '   读取失败'}"

echo.
echo   --- 5) HTTP 是否可用（证书没好时的临时通道）---
curl -s -o NUL -w "   HTTP %%{http_code}\n" "http://%HOST%/latest.json"

echo.
echo   ======================================================
echo     对照：本地 dist\latest.json 的版本号
echo   ======================================================
findstr /c:"tag_name" "dist\latest.json"

echo.
echo   线上版本 与 本地不一致 = 还没部署成功
echo   证书不匹配            = 需要去控制台申请免费证书
echo.
pause
