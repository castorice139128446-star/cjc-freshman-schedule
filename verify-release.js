#!/usr/bin/env node
'use strict';
const fs = require('node:fs');
const path = require('node:path');
const tools = require('./release-tools');

function verifyRelease(directory = path.join(__dirname, 'dist')) {
  function requireFile(relative) {
    const file = fs.lstatSync(path.join(directory, relative), { throwIfNoEntry: false });
    if (!file?.isFile() || !file.size) throw new Error('缺少或空文件：' + relative);
  }
  requireFile('index.html');
  requireFile('cloud-functions/api/suggest.js');
  // 即使整个子应用被漏打包，也必须阻止发布。
  const apps = new Set(['mj-scanner']);
  for (const entry of fs.readdirSync(path.join(directory, 'apps'), { withFileTypes: true })) {
    if (entry.isDirectory()) apps.add(entry.name);
  }
  for (const app of apps) requireFile('apps/' + app + '/index.html');

  const manifest = tools.readJson(path.join(directory, 'latest.json'));
  const report = tools.inspectRelease(directory, manifest.tag_name);
  tools.validateManifest(report, manifest);
  console.log(`发布目录校验通过：v${report.version} / code ${report.versionCode}，三个 APK 的版本、架构、签名、SHA-256 和下载地址一致，首页、反馈函数及 ${apps.size} 个子应用入口已校验。`);
  return report;
}
if (require.main === module) {
  try { verifyRelease(process.argv[2]); }
  catch (error) { console.error('发布目录校验失败：' + error.message); process.exitCode = 1; }
}
module.exports = { verifyRelease };
