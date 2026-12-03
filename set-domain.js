#!/usr/bin/env node
/**
 * 设置公网更新地址
 *
 * 用法：
 *     node set-domain.js https://你的域名
 *
 * 会一次性改好三个地方：
 *   1. dist/latest.json             —— 把三个 APK 的下载地址换成新域名
 *   2. App 源码 UpdateConfig.kt      —— 把 BASE_URL 换成新域名
 *   3. dist/_headers                —— 保持不变（按路径匹配，与域名无关）
 *
 * 改完 App 源码后需要重新构建 APK，新包才会去公网检查更新。
 */

const fs = require('fs');
const path = require('path');

const DOMAIN = (process.argv[2] || '').trim().replace(/\/+$/, '');

if (!/^https?:\/\/.+/.test(DOMAIN)) {
  console.error('错误：请输入完整地址，例如  https://laoda-schedule.pages.dev');
  process.exit(1);
}

const SITE = __dirname;
const DIST = path.join(SITE, 'dist');
const CHANGELOG = path.join(SITE, '更新说明.txt');
const KOTLIN_CONFIG = path.join(
  'C:', 'cjc-build', 'proj', 'shared', 'src', 'commonMain', 'kotlin',
  'com', 'xingheyuzhuan', 'shiguangschedule', 'tool', 'UpdateConfig.kt'
);

console.log('');
console.log('  目标地址: ' + DOMAIN);
console.log('  ─────────────────────────────────────────────');

// ── 1) dist/latest.json ──────────────────────────────
const latestPath = path.join(DIST, 'latest.json');
if (fs.existsSync(latestPath)) {
  const data = JSON.parse(fs.readFileSync(latestPath, 'utf8'));
  let changed = 0;
  for (const asset of data.assets || []) {
    const fileName = asset.name || path.basename(asset.browser_download_url || '');
    const newUrl = `${DOMAIN}/${fileName}`;
    if (asset.browser_download_url !== newUrl) {
      asset.browser_download_url = newUrl;
      changed++;
    }
  }
  data.html_url = `${DOMAIN}/`;
  fs.writeFileSync(latestPath, JSON.stringify(data, null, 2), 'utf8');
  console.log(`  [1/2] latest.json 已更新（${changed} 个下载地址）`);
  for (const a of data.assets || []) {
    console.log('        ' + a.browser_download_url);
  }
} else {
  console.log('  [1/2] 未找到 dist/latest.json —— 请先运行：');
  console.log('        cd dist && node ../make-latest.js <版本号> ../更新说明.txt');
}

// ── 2) App 源码 UpdateConfig.kt ──────────────────────
if (fs.existsSync(KOTLIN_CONFIG)) {
  let kt = fs.readFileSync(KOTLIN_CONFIG, 'utf8');
  const before = kt;
  kt = kt.replace(
    /const val BASE_URL: String = "[^"]*"/,
    `const val BASE_URL: String = "${DOMAIN}"`
  );
  if (kt !== before) {
    fs.writeFileSync(KOTLIN_CONFIG, kt, 'utf8');
    console.log('  [2/2] App 源码 BASE_URL 已更新');
    console.log('        ' + KOTLIN_CONFIG);
  } else {
    console.log('  [2/2] App 源码 BASE_URL 已是该地址，无需修改');
  }
} else {
  console.log('  [2/2] 未找到 App 源码（路径不存在），跳过');
  console.log('        ' + KOTLIN_CONFIG);
}

console.log('  ─────────────────────────────────────────────');
console.log('');
console.log('  接下来：');
console.log('    1. 把 dist/ 里的文件上传到 Cloudflare Pages');
console.log('    2. 重新构建 App（让新包指向公网地址），命令：');
console.log('       cd /d C:\\cjc-build\\proj');
console.log('       gradlew.bat :androidApp:assembleRelease --no-configuration-cache');
console.log('');
