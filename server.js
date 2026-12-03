#!/usr/bin/env node
/**
 * 牢大课程表 —— 更新站点的本地测试服务器
 *
 * 作用：把本目录当静态站点发布，供手机 App 检查更新、下载新版本。
 * 不依赖任何第三方包，只用 Node 内置模块。
 *
 * 用法：
 *     node server.js            # 默认 8080 端口
 *     node server.js 9000       # 指定端口
 *
 * 手机需与本机处于同一局域网，然后访问  http://<本机IP>:<端口>/
 */

const http = require('http');
const fs = require('fs');
const path = require('path');
const os = require('os');

const ROOT = __dirname;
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

const server = http.createServer((req, res) => {
  let urlPath;
  try {
    urlPath = decodeURIComponent(new URL(req.url, 'http://localhost').pathname);
  } catch {
    return send(res, 400, 'Bad Request');
  }

  if (urlPath === '/') urlPath = '/index.html';

  // 防目录穿越
  const filePath = path.join(ROOT, urlPath);
  if (!filePath.startsWith(ROOT)) {
    return send(res, 403, 'Forbidden');
  }

  fs.stat(filePath, (err, stat) => {
    if (err || !stat.isFile()) {
      console.log(`  404  ${req.method} ${urlPath}`);
      return send(res, 404, 'Not Found');
    }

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

    const stream = fs.createReadStream(filePath);
    stream.on('error', () => res.destroy());
    stream.pipe(res);
  });
});

server.listen(PORT, '0.0.0.0', () => {
  const ips = lanAddresses();
  console.log('');
  console.log('  牢大课程表 —— 更新站点已启动');
  console.log('  ─────────────────────────────────────────────');
  console.log(`  站点根目录 : ${ROOT}`);
  console.log(`  本机访问   : http://localhost:${PORT}/`);
  for (const ip of ips) {
    console.log(`  手机访问   : http://${ip}:${PORT}/`);
  }
  console.log('');
  console.log('  App 里的更新地址应指向上面「手机访问」的地址');
  console.log('  按 Ctrl+C 停止');
  console.log('');
});
