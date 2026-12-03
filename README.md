# 牢大课程表 · 更新站点与发布工具

站点：https://laodakebiao.top。App 读取 `/latest.json` 检查更新，依据 APK 文件名选择架构。

## 正常发布

1. 在 `C:\cjc-build\proj\androidApp\build.gradle.kts` 同时递增 `versionName`、`versionCode`。修改内置适配资源时，还需递增 `ResourceInitializerManager.kt` 中的 `REPO_BUNDLE_VERSION`。
2. 在 App 工程运行构建脚本：

   ```powershell
   .\build-tools\verify-and-build.ps1
   ```

   脚本运行 Kotlin 测试和 release 构建；`-TestOnly` 只运行测试。它只为当前构建进程设置 JDK、SDK 和 Java 管道临时目录，不修改系统环境变量。
3. 更新本站 `更新说明.txt`，第一行可用 `【v9.40】` 这样的版本标题。标题必须与 APK 一致。
4. 在网站目录运行 `node prepare-release.js 9.40 --check`，或双击前用 `一键发布.bat --check`。仅检查，不登录、不改文件、不部署。
5. 需要上线时运行 `一键发布.bat 9.40`，也可双击后输入已构建版本。脚本先准备并校验 `dist`，再登录、打包、部署 EdgeOne。

`release-config.json` 记录工程构建目录、包名、站点地址和当前已发布证书的 SHA-256 指纹。换电脑后修改构建目录并设置 `ANDROID_HOME`、`JAVA_HOME`。当前签名来自原有 debug 密钥；保持现有升级链，妥善保存原密钥。不要直接生成新密钥替换后发布。

## 本地准备与手动上传

```powershell
node prepare-release.js 9.40
node verify-release.js
node build-deploy-zip.js
```

这些命令都不部署。最后一个生成 `edgeone-deploy.zip`，可手动上传。`发布新版.bat` 也只执行本地准备、校验、打包。

三个架构必须齐全。工具读取 APK 的实际包名、版本、versionCode、ABI 和签名，检查与工程当前版本一致，阻止混版、降级、签名变化，以及只改版本名称不递增 versionCode。`latest.json` 自动写入真实 versionCode、文件大小和 SHA-256；打包和部署前会再次验证。

**网站根目录遗留 APK 不再作为发布来源。** 唯一 APK 来源是配置中的工程 release 产物，部署目录始终是 `dist`。

已有 `dist` 与本次 APK 为同一版本时，准备工具保留已发布更新说明；新版本使用 `更新说明.txt`。仅需重新生成清单时，可在发布目录运行：

```powershell
cd dist
node ..\make-latest.js 9.40 ..\更新说明.txt https://laodakebiao.top
```

该入口同样核对真实 APK，不能把旧包标成新版本。`BASE_URL` 必填且线上必须为公网 HTTPS；本地自测可设 `ALLOW_LOCAL=1`。

## 网站文件

`dist/index.html` 是下载页；`dist/architecture.html` 内嵌架构图。准备发布时同步根目录的 `index.html`、`architecture.html`、`icon.webp`。不要手改生成物 `dist/architecture-diagram.html`。

`dist/cloud-functions/api/suggest.js` 对应建议箱 `/api/suggest`。当前仅写运行日志，未配置 webhook，也没有持久化存储。

App 支持应用内下载、安装授权与授权后继续安装。更新不是静默安装，最终由 Android 系统安装器确认。

## 鉴权与验证

一键发布支持本地 `.edgeone-token`、`EDGEONE_API_TOKEN` 环境变量或 CLI 登录。令牌不应进入版本库或发布目录，`.gitignore` 已排除令牌、EdgeOne 本地状态、APK 和 ZIP。

上线后等待缓存刷新，再核对线上 `latest.json` 和下载 APK 的 SHA-256；本地准备成功不表示线上已更新。

回归测试：`node --test release-tools.test.js`。

从 v9.40 起，App 更新器使用清单中的 `size` 与 `sha256` 校验安装包，确认完整下载、ZIP、包名、版本及签名后才允许安装。发布时继续使用现有工具生成真实清单；不要手写缺少校验值的清单。失败或取消下载会清理残包，完整包在安装授权后可继续复用。
