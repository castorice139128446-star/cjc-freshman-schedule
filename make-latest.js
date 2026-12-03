#!/usr/bin/env node
'use strict';

// 在发布目录运行：node ..\make-latest.js <版本> <说明文件或文本> <https站点>
// 版本与 versionCode 从真实 APK 校验，不允许给旧包套上新版本号。
const fs = require('node:fs');
const path = require('node:path');
const tools = require('./release-tools');

function makeLatest(version, changelogArg, baseUrl, directory = process.cwd()) {
  const requested = tools.normalizeVersion(version);
  const base = tools.resolveBaseUrl(baseUrl);
  const report = tools.inspectRelease(directory, requested);
  if (process.env.VERSION_CODE && Number(process.env.VERSION_CODE) !== report.versionCode) {
    throw new Error('VERSION_CODE 环境变量与 APK 实际版本不一致');
  }
  const target = path.join(directory, 'latest.json');
  tools.preventDowngrade(report, fs.existsSync(target) ? tools.readJson(target) : null);
  const arg = changelogArg || '';
  const source = path.resolve(directory, arg);
  let body;
  if (arg && fs.existsSync(source) && fs.statSync(source).isFile()) body = fs.readFileSync(source, 'utf8');
  else {
    if (/\.(txt|md)$/i.test(arg)) throw new Error(`更新说明文件不存在：${source}`);
    body = arg.split('|').join('\n');
  }
  tools.writeJson(target, tools.createPayload(report, body, base));
  console.log(`已生成 ${target}：v${report.version} / code ${report.versionCode}，三个架构均已校验。`);
}

if (require.main === module) {
  try {
    if (process.argv.length < 5 || process.argv.length > 6) throw new Error('用法：node make-latest.js <版本> <说明文件或文本> <BASE_URL>');
    makeLatest(process.argv[2], process.argv[3], process.argv[4]);
  } catch (error) { console.error('生成失败：' + error.message); process.exitCode = 1; }
}
module.exports = { makeLatest };
