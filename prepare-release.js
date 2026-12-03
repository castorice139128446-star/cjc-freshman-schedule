#!/usr/bin/env node
'use strict';

const fs = require('node:fs');
const path = require('node:path');
const tools = require('./release-tools');

function prepareRelease({ version, checkOnly = false, buildDirectory = tools.CONFIG.buildDirectory,
  dist = path.join(__dirname, 'dist'), changelog = path.join(__dirname, '更新说明.txt') } = {}) {
  const metadata = tools.readJson(path.join(buildDirectory, 'output-metadata.json'));
  const requested = tools.normalizeVersion(version || metadata.elements?.[0]?.versionName);
  if (metadata.applicationId !== tools.CONFIG.applicationId || metadata.variantName !== 'release') {
    throw new Error('构建元数据不是本项目的 release 产物');
  }
  const records = tools.ABIS.map(abi => {
    const entries = metadata.elements.filter(element => element.filters.some(filter => filter.filterType === 'ABI' && filter.value === abi));
    if (entries.length !== 1) throw new Error(`构建元数据缺少或重复架构 ${abi}`);
    const entry = entries[0];
    if (path.basename(entry.outputFile) !== entry.outputFile) throw new Error('构建元数据中的文件名不合法');
    const record = tools.inspectApk(path.join(buildDirectory, entry.outputFile));
    if (entry.versionName !== record.versionName || entry.versionCode !== record.versionCode) throw new Error('构建元数据与 APK 版本不一致');
    return record;
  });
  const report = tools.validateRecords(records, requested);
  const buildScript = fs.readFileSync(path.resolve(buildDirectory, '../../../../build.gradle.kts'), 'utf8');
  const sourceVersion = buildScript.match(/versionName\s*=\s*"([^"]+)"/)?.[1];
  const sourceCode = Number(buildScript.match(/versionCode\s*=\s*(\d+)/)?.[1]);
  if (sourceVersion !== report.version || sourceCode !== report.versionCode) {
    throw new Error('APK 与工程当前版本不一致，请先重新构建 release');
  }
  const latestPath = path.join(dist, 'latest.json');
  const previous = fs.existsSync(latestPath) ? tools.readJson(latestPath) : null;
  tools.preventDowngrade(report, previous);
  // 同版整理元数据时保留已发布说明；新版本才读取更新说明文件。
  const body = previous?.tag_name === 'v' + report.version ? previous.body : fs.readFileSync(changelog, 'utf8');
  const headingVersion = body?.match(/【v?(\d+(?:\.\d+)*)/)?.[1];
  if (headingVersion && headingVersion !== report.version) throw new Error('更新说明的版本标题与待发布版本不一致');
  const payload = tools.createPayload(report, body, tools.CONFIG.baseUrl);
  console.log(`预检通过：v${report.version} / code ${report.versionCode}，三个架构、包名和签名一致。`);
  if (checkOnly) {
    console.log('仅检查，未写入文件，也未部署。');
    return report;
  }
  // 所有源文件均校验完成后才替换 dist；latest.json 最后写入。
  fs.mkdirSync(dist, { recursive: true });
  for (let i = 0; i < records.length; i++) {
    const destination = path.join(dist, tools.apkName(tools.ABIS[i]));
    const staging = destination + `.tmp-${process.pid}`;
    try {
      fs.copyFileSync(records[i].file, staging);
      if (tools.sha256(staging) !== records[i].sha256) throw new Error('复制期间 APK 发生变化，停止发布');
      fs.renameSync(staging, destination);
    } finally { if (fs.existsSync(staging)) fs.unlinkSync(staging); }
  }
  for (const file of ['index.html', 'architecture.html', 'icon.webp']) {
    const source = path.join(__dirname, file);
    if (fs.existsSync(source)) fs.copyFileSync(source, path.join(dist, file));
  }
  tools.writeJson(latestPath, payload);
  console.log(`已准备 ${dist}；本步骤不执行部署。`);
  return report;
}

if (require.main === module) {
  try {
    const args = process.argv.slice(2);
    if (args.some(arg => arg.startsWith('--') && arg !== '--check')) throw new Error('用法：node prepare-release.js [版本号] [--check]');
    const versions = args.filter(arg => arg !== '--check');
    if (versions.length > 1) throw new Error('只能指定一个版本号');
    prepareRelease({ version: versions[0], checkOnly: args.includes('--check') });
  } catch (error) { console.error('准备发布失败：' + error.message); process.exitCode = 1; }
}
module.exports = { prepareRelease };
