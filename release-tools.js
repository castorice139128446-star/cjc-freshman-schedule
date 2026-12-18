'use strict';

const fs = require('node:fs');
const path = require('node:path');
const os = require('node:os');
const crypto = require('node:crypto');
const { execFileSync } = require('node:child_process');
const CONFIG = require('./release-config.json');
const ABIS = ['arm64-v8a', 'armeabi-v7a', 'x86_64'];
const apkName = abi => `laoda-schedule-${abi}.apk`;
const readJson = file => JSON.parse(fs.readFileSync(file, 'utf8').replace(/^\uFEFF/, ''));
const sha256 = file => crypto.createHash('sha256').update(fs.readFileSync(file)).digest('hex');

function normalizeVersion(version) {
  const value = String(version || '').trim().replace(/^v/i, '');
  if (!/^\d+(\.\d+)*$/.test(value)) throw new Error(`版本号格式不正确：${version}`);
  return value;
}

function compareVersion(left, right) {
  const a = normalizeVersion(left).split('.').map(Number);
  const b = normalizeVersion(right).split('.').map(Number);
  for (let i = 0; i < Math.max(a.length, b.length); i++) {
    const diff = (a[i] || 0) - (b[i] || 0);
    if (diff) return Math.sign(diff);
  }
  return 0;
}

function resolveBaseUrl(value) {
  if (!value) throw new Error('BASE_URL 必填，例如 https://laodakebiao.top');
  let url;
  try { url = new URL(value); } catch { throw new Error('BASE_URL 不是有效网址'); }
  const host = url.hostname.replace(/^\[|\]$/g, '');
  const local = /^(localhost$|127\.|0\.|10\.|192\.168\.|169\.254\.|172\.(1[6-9]|2\d|3[01])\.|::1$|f[cd][\da-f]{2}:|fe[89ab][\da-f]:)/i.test(host);
  if (!['http:', 'https:'].includes(url.protocol) || url.username || url.password || url.search || url.hash) {
    throw new Error('BASE_URL 必须是没有账号、查询参数和片段的 http(s) 地址');
  }
  if (process.env.ALLOW_LOCAL !== '1' && (url.protocol !== 'https:' || local)) {
    throw new Error('线上 BASE_URL 必须是公网 https 地址；本地测试可设 ALLOW_LOCAL=1');
  }
  return url.href.replace(/\/+$/, '');
}

function findTools() {
  const sdk = process.env.ANDROID_HOME || process.env.ANDROID_SDK_ROOT ||
    path.join(process.env.LOCALAPPDATA || '', 'Android', 'Sdk');
  const builds = path.join(sdk, 'build-tools');
  if (!fs.existsSync(builds)) throw new Error('未找到 Android SDK，请设置 ANDROID_HOME');
  const dirs = fs.readdirSync(builds).sort((a, b) => b.localeCompare(a, 'en', { numeric: true }));
  const aaptName = process.platform === 'win32' ? 'aapt.exe' : 'aapt';
  const dir = dirs.map(name => path.join(builds, name)).find(dir =>
    fs.existsSync(path.join(dir, aaptName)) && fs.existsSync(path.join(dir, 'lib', 'apksigner.jar')));
  if (!dir) throw new Error('Android build-tools 缺少 aapt 或 apksigner.jar');
  const javaName = process.platform === 'win32' ? 'java.exe' : 'java';
  const homes = [process.env.JAVA_HOME, 'C:/cjc-build/jdk21'].filter(Boolean);
  const java = homes.map(home => path.join(home, 'bin', javaName)).find(file => fs.existsSync(file)) || 'java';
  return { aapt: path.join(dir, aaptName), signer: path.join(dir, 'lib', 'apksigner.jar'), java };
}

// aapt 在部分 Windows 环境不能读取中文路径，检查副本始终放在临时目录。
function inspectApk(file, tools = findTools()) {
  if (!fs.existsSync(file)) throw new Error(`缺少 APK：${file}`);
  const temp = fs.mkdtempSync(path.join(os.tmpdir(), 'laoda-apk-'));
  const copy = path.join(temp, 'app.apk');
  try {
    fs.copyFileSync(file, copy);
    const run = (command, args) => execFileSync(command, args, {
      encoding: 'utf8', windowsHide: true, timeout: 30000, maxBuffer: 4 * 1024 * 1024,
      stdio: ['ignore', 'pipe', 'pipe'],
    });
    const badging = run(tools.aapt, ['dump', 'badging', copy]);
    const pkg = badging.match(/^package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'/m);
    const native = badging.match(/^native-code:\s*(.+)$/m);
    if (!pkg || !native) throw new Error('无法读取包名、版本或架构');
    const certs = [...run(tools.java, ['-jar', tools.signer, 'verify', '--print-certs', copy])
      .matchAll(/^Signer #\d+ certificate SHA-256 digest: ([a-f\d]{64})\s*$/gmi)].map(match => match[1].toLowerCase());
    if (certs.length !== 1) throw new Error('APK 必须通过签名校验并且仅包含一个当前签名证书');
    return {
      file, applicationId: pkg[1], versionCode: Number(pkg[2]), versionName: normalizeVersion(pkg[3]),
      abis: [...native[1].matchAll(/'([^']+)'/g)].map(match => match[1]),
      signerSha256: certs[0], size: fs.statSync(copy).size, sha256: sha256(copy),
    };
  } catch (error) {
    throw new Error(`${path.basename(file)} 校验失败：${error.stderr?.toString().trim() || error.message}`);
  } finally {
    if (fs.existsSync(copy)) fs.unlinkSync(copy);
    fs.rmdirSync(temp);
  }
}

function validateRecords(records, version, config = CONFIG) {
  if (records.length !== ABIS.length) throw new Error('必须包含三个架构的 APK');
  const requested = version ? normalizeVersion(version) : records[0].versionName;
  const code = records[0].versionCode;
  if (!Number.isSafeInteger(code) || code <= 0) throw new Error('APK versionCode 必须为正整数');
  for (let i = 0; i < ABIS.length; i++) {
    const record = records[i];
    if (record.applicationId !== config.applicationId) throw new Error(`${ABIS[i]} 包名不匹配`);
    if (record.versionName !== requested || record.versionCode !== code) throw new Error(`${ABIS[i]} APK 实际版本与发布版本不一致`);
    if (record.abis.length !== 1 || record.abis[0] !== ABIS[i]) throw new Error(`${ABIS[i]} APK 架构不匹配`);
    if (record.signerSha256 !== config.signerSha256) throw new Error(`${ABIS[i]} APK 签名与当前发布证书不一致`);
  }
  return { version: requested, versionCode: code, records };
}

function inspectRelease(directory, version, config = CONFIG) {
  const tools = findTools();
  return validateRecords(ABIS.map(abi => inspectApk(path.join(directory, apkName(abi)), tools)), version, config);
}

function preventDowngrade(report, previous) {
  if (!previous) return;
  const comparison = compareVersion(report.version, previous.tag_name);
  if (comparison < 0) throw new Error(`拒绝降级：当前 ${previous.tag_name}，准备 v${report.version}`);
  const code = Number(previous.versionCode || 0);
  if (code > 0 && (report.versionCode < code || (comparison > 0 && report.versionCode <= code))) {
    throw new Error('新版本的 versionCode 必须高于当前发布版本');
  }
  if (code > 0 && comparison === 0 && report.versionCode !== code) {
    throw new Error('同一 versionName 不能对应不同 versionCode，请同时递增版本名称');
  }
  if (comparison === 0 && report.records.some((record, index) => {
    const old = previous.assets?.find(asset => asset.name === apkName(ABIS[index]));
    return old?.sha256 && old.sha256 !== record.sha256;
  })) {
    throw new Error('同一版本的 APK 内容发生变化，请递增 versionName 和 versionCode');
  }
}

function createPayload(report, body, baseUrl) {
  const base = resolveBaseUrl(baseUrl);
  return {
    tag_name: 'v' + report.version, versionCode: report.versionCode,
    body: body.split(/\r?\n/).map(line => line.trim()).filter(Boolean).join('\n'),
    html_url: base + '/', published_at: new Date().toISOString(),
    assets: report.records.map((record, i) => ({
      name: apkName(ABIS[i]), size: record.size, sha256: record.sha256,
      browser_download_url: `${base}/${apkName(ABIS[i])}?v=${encodeURIComponent(report.version)}`,
    })),
  };
}

function validateManifest(report, manifest, baseUrl = CONFIG.baseUrl) {
  const expected = createPayload(report, manifest.body || '', baseUrl);
  if (manifest.tag_name !== expected.tag_name || manifest.versionCode !== expected.versionCode) {
    throw new Error('latest.json 版本与 APK 实际版本不一致，请重新准备发布');
  }
  if (manifest.html_url !== expected.html_url || manifest.assets?.length !== ABIS.length) {
    throw new Error('latest.json 站点地址或架构数量不正确');
  }
  for (const asset of expected.assets) {
    const matches = manifest.assets.filter(item => item.name === asset.name);
    if (matches.length !== 1 || ['size', 'sha256', 'browser_download_url'].some(key => matches[0][key] !== asset[key])) {
      throw new Error(`latest.json 与 ${asset.name} 的大小、校验值或下载地址不一致`);
    }
  }
}

function writeJson(file, value) {
  const temp = file + `.tmp-${process.pid}`;
  try {
    fs.writeFileSync(temp, JSON.stringify(value, null, 2) + '\n', 'utf8');
    fs.renameSync(temp, file);
  } finally { if (fs.existsSync(temp)) fs.unlinkSync(temp); }
}

module.exports = { CONFIG, ABIS, apkName, readJson, sha256, normalizeVersion, resolveBaseUrl,
  inspectApk, inspectRelease, validateRecords, preventDowngrade, createPayload, validateManifest, writeJson };
