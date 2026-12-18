'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const tools = require('./release-tools');

function records() {
  return tools.ABIS.map(abi => ({
    applicationId: 'com.cjc.schedule', versionName: '9.34', versionCode: 124, abis: [abi],
    signerSha256: tools.CONFIG.signerSha256, size: 100000, sha256: 'a'.repeat(64),
  }));
}
test('旧 APK 不能使用新版本号发布（v9.29 覆盖问题回归）', () => {
  const old = records().map(record => ({ ...record, versionName: '9.29', versionCode: 119 }));
  assert.throws(() => tools.validateRecords(old, '9.34'), /实际版本/);
});
test('禁止三个架构混用不同版本或 versionCode', () => {
  const mixed = records(); mixed[1].versionCode = 123;
  assert.throws(() => tools.validateRecords(mixed, '9.34'), /实际版本/);
});
test('缺少架构、错误包名、调换架构或更换签名都停止发布', () => {
  assert.throws(() => tools.validateRecords(records().slice(0, 2)), /三个架构/);
  for (const patch of [{ applicationId: 'other.app' }, { abis: ['x86_64'] }, { signerSha256: 'b'.repeat(64) }]) {
    const changed = records(); Object.assign(changed[0], patch);
    assert.throws(() => tools.validateRecords(changed));
  }
});
test('versionCode 自动从 APK 生成，同时登记实际文件校验值与防缓存版本参数', () => {
  const report = tools.validateRecords(records());
  const payload = tools.createPayload(report, '修复拖拽', 'https://laodakebiao.top');
  assert.equal(payload.versionCode, 124);
  assert.equal(payload.tag_name, 'v9.34');
  assert.equal(payload.assets.length, 3);
  assert.equal(payload.assets[0].sha256, 'a'.repeat(64));
  assert.equal(payload.assets[0].browser_download_url, 'https://laodakebiao.top/laoda-schedule-arm64-v8a.apk?v=9.34');
  tools.validateManifest(report, payload);
});
test('打包前发现安装包或 latest.json 不一致时阻止发布', () => {
  const report = tools.validateRecords(records());
  for (const change of [
    payload => { payload.versionCode = 0; },
    payload => { payload.assets[0].sha256 = 'b'.repeat(64); },
    payload => { payload.assets[0].size++; },
    payload => { payload.assets[0].browser_download_url = 'https://other.example/app.apk'; },
    payload => { payload.assets[1] = { ...payload.assets[0] }; },
  ]) {
    const payload = tools.createPayload(report, '', tools.CONFIG.baseUrl); change(payload);
    assert.throws(() => tools.validateManifest(report, payload));
  }
});
test('阻止降级以及只改版本名称不升 versionCode', () => {
  const report = tools.validateRecords(records());
  assert.throws(() => tools.preventDowngrade(report, { tag_name: 'v9.35', versionCode: 125 }), /降级/);
  assert.throws(() => tools.preventDowngrade(report, { tag_name: 'v9.33', versionCode: 124 }), /versionCode/);
  assert.throws(() => tools.preventDowngrade(report, { tag_name: 'v9.34', versionCode: 123 }), /不同 versionCode/);
  assert.doesNotThrow(() => tools.preventDowngrade(report, { tag_name: 'v9.33', versionCode: 123 }));
  assert.doesNotThrow(() => tools.preventDowngrade(report, { tag_name: 'v9.34', versionCode: 124 }));
  assert.doesNotThrow(() => tools.preventDowngrade(report, { tag_name: 'v9.33', versionCode: 0 }));
});
test('拒绝缺少 BASE_URL、明文 http 和本机地址，保留本地测试开关', () => {
  const saved = process.env.ALLOW_LOCAL;
  try {
    delete process.env.ALLOW_LOCAL;
    for (const url of ['', 'http://laodakebiao.top', 'https://10.0.0.1', 'https://[::1]', 'https://admin:password@example.com']) {
      assert.throws(() => tools.resolveBaseUrl(url));
    }
    process.env.ALLOW_LOCAL = '1';
    assert.equal(tools.resolveBaseUrl('http://localhost:8080/'), 'http://localhost:8080');
  } finally { if (saved === undefined) delete process.env.ALLOW_LOCAL; else process.env.ALLOW_LOCAL = saved; }
});
test('阻止同版本替换不同内容，避免 App 继续使用按版本缓存的旧包', () => {
  const report = tools.validateRecords(records());
  const previous = tools.createPayload(report, '', tools.CONFIG.baseUrl);
  assert.doesNotThrow(() => tools.preventDowngrade(report, previous));
  const changed = tools.validateRecords(records());
  changed.records[0].sha256 = 'b'.repeat(64);
  assert.throws(() => tools.preventDowngrade(changed, previous), /内容发生变化/);
});
