param(
    [switch]$TestOnly,
    [string]$JdkHome = 'C:\cjc-build\jdk21',
    [string]$AndroidSdk = "$env:LOCALAPPDATA\Android\Sdk"
)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$socketDirectory = Join-Path $projectRoot '.gradle\nio-tmp'
if (-not (Test-Path -LiteralPath (Join-Path $JdkHome 'bin\java.exe'))) { throw "JDK 不存在：$JdkHome" }
if (-not (Test-Path -LiteralPath $AndroidSdk)) { throw "Android SDK 不存在：$AndroidSdk" }
New-Item -ItemType Directory -Path $socketDirectory -Force | Out-Null
$saved = @{}
foreach ($name in @('JAVA_HOME','ANDROID_HOME','ANDROID_SDK_ROOT','PATH','JAVA_TOOL_OPTIONS')) {
    $saved[$name] = [Environment]::GetEnvironmentVariable($name, 'Process')
}
$resultCode = 1
Push-Location $projectRoot
try {
    $env:JAVA_HOME = $JdkHome
    $env:ANDROID_HOME = $AndroidSdk
    $env:ANDROID_SDK_ROOT = $AndroidSdk
    $env:PATH = "$JdkHome\bin;$env:PATH"
    # 当前 Windows 的 TEMP 使用 8.3 短路径，JDK 21 的 AF_UNIX 管道连接会失败。
    # JAVA_TOOL_OPTIONS 同时传给 Gradle 客户端、Daemon、Kotlin 和测试进程。
    $env:JAVA_TOOL_OPTIONS = (($env:JAVA_TOOL_OPTIONS + ' "-Djdk.net.unixdomain.tmpdir=' + $socketDirectory + '"').Trim())
    $tasks = @(':shared:testAndroidHostTest')
    if (-not $TestOnly) { $tasks += ':androidApp:assembleRelease' }
    & .\gradlew.bat @tasks --no-configuration-cache --console=plain
    $resultCode = $LASTEXITCODE
} finally {
    Pop-Location
    foreach ($name in $saved.Keys) { [Environment]::SetEnvironmentVariable($name, $saved[$name], 'Process') }
}
exit $resultCode
