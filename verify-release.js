#!/usr/bin/env node
'use strict';
const path = require('node:path');
const tools = require('./release-tools');

function verifyRelease(directory = path.join(__dirname, 'dist')) {
  const manifest = tools.readJson(path.join(directory, 'latest.json'));
  const report = tools.inspectRelease(directory, manifest.tag_name);
  tools.validateManifest(report, manifest);
  console.log(`发布目录校验通过：v${report.version} / code ${report.versionCode}，三个 APK 的版本、架构、签名、SHA-256 和下载地址一致。`);
  return report;
}
if (require.main === module) {
  try { verifyRelease(process.argv[2]); }
  catch (error) { console.error('发布目录校验失败：' + error.message); process.exitCode = 1; }
}
module.exports = { verifyRelease };
