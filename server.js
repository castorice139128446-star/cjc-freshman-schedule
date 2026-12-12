#!/usr/bin/env node
/**
 * 牢大课程表 —— 更新站点的本地测试服务器
 *
 * 作用：仅预览 dist 目录，供手机 App 检查更新、下载新版本。
 * 不依赖任何第三方包，只用 Node 内置模块。
 *
 * 用法：
 *     node server.js            # 默认 8080 端口
 *     node server.js 9000       # 指定端口
 *
 * 默认仅本机访问。局域网预览需显式设置环境变量 HOST=0.0.0.0。
 */

const http = require('http');
const fs = require('fs');
const path = require('path');
const os = require('os');

const dist = path.join(__dirname, 'dist');
if (!fs.lstatSync(dist).isDirectory()) throw new Error('dist 必须是实际目录');
const ROOT = fs.realpathSync.native(dist);
const HOST = process.env.HOST === '0.0.0.0' ? '0.0.0.0' : '127.0.0.1';
const PORT = Number(process.argv[2] || 8080);

const MIME = {
  '.html': 'text/html; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.js': 'application/javascript; charset=utf-8',
  '.png': 'image/png',
  '.jpg': 'image/jpeg',
  '.webp': 'image/webp',
  '.svg': 'image/svg+xml',
  '.ico': 'image/x-icon',
  // 这个 MIME 让浏览器把文件当成"可安装的 App"来下载
  '.apk': 'application/vnd.android.package-archive',
};

/** 取本机局域网 IPv4，用于提示手机该访问哪个地址 */
function lanAddresses() {
  const out = [];
  for (const list of Object.values(os.networkInterfaces())) {
    for (const ni of list || []) {
      if (ni.family === 'IPv4' && !ni.internal) out.push(ni.address);
    }
  }
  return out;
}

function send(res, status, body, headers = {}) {
  res.writeHead(status, { 'Cache-Control': 'no-store', ...headers });
  res.end(body);
}

const server = http.createServer(async (req, res) => {
  if (req.method !== 'GET' && req.method !== 'HEAD') {
    return send(res, 405, 'Method Not Allowed', { Allow: 'GET, HEAD' });
  }

  let urlPath;
  try {
    // 在 URL 规范化消去 .. 之前检查原始路径，兼顾 Windows 分隔符和盘符。
    urlPath = decodeURIComponent(req.url.split('?', 1)[0]);
  } catch {
    return send(res, 400, 'Bad Request');
  }
  if (!urlPath.startsWith('/') || urlPath.startsWith('//') || /[\\:\x00-\x1f]/.test(urlPath) ||
      urlPath.split('/').some(part => part.startsWith('.') || /[. ]$/.test(part))) {
    return send(res, 403, 'Forbidden');
  }
  if (urlPath.endsWith('/')) urlPath += 'index.html';

  try {
    // 再检查真实路径，防止链接或目录联接越过 dist 或指向隐藏文件。
    const filePath = await fs.promises.realpath(path.join(ROOT, urlPath));
    const relative = path.relative(ROOT, filePath);
    if (path.isAbsolute(relative) || relative.split(path.sep).some(part => part.startsWith('.'))) {
      return send(res, 403, 'Forbidden');
    }
    const stat = await fs.promises.stat(filePath);
    if (!stat.isFile()) return send(res, 404, 'Not Found');

    const ext = path.extname(filePath).toLowerCase();
    const sizeMB = (stat.size / 1024 / 1024).toFixed(2);
    console.log(`  200  ${req.method} ${urlPath}  (${sizeMB} MB)`);

    res.writeHead(200, {
      'Content-Type': MIME[ext] || 'application/octet-stream',
      'Content-Length': stat.size,
      'Cache-Control': 'no-store',
      // 让浏览器把 APK 当附件下载，而不是尝试打开
      ...(ext === '.apk'
        ? { 'Content-Disposition': `attachment; filename="${path.basename(filePath)}"` }
        : {}),
    });

    if (req.method === 'HEAD') return res.end();
    const stream = fs.createReadStream(filePath);
    stream.on('error', () => res.destroy());
    stream.pipe(res);
  } catch {
    if (res.headersSent) return res.destroy();
    return send(res, 404, 'Not Found');
  }
});

server.listen(PORT, HOST, () => {
  const ips = HOST === '0.0.0.0' ? lanAddresses() : [];
  const port = server.address().port;
  console.log('');
  console.log('  牢大课程表 —— 更新站点已启动');
  console.log('  ─────────────────────────────────────────────');
  console.log(`  站点根目录 : ${ROOT}`);
  console.log(`  本机访问   : http://127.0.0.1:${port}/`);
  for (const ip of ips) {
    console.log(`  手机访问   : http://${ip}:${port}/`);
  }
  console.log('');
  if (!ips.length) console.log('  局域网预览请设置 HOST=0.0.0.0 后重启。');
  console.log('  按 Ctrl+C 停止');
  console.log('');
});
