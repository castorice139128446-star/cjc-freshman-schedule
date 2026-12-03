/**
 * 打部署包：把 dist 目录里的文件平铺打成一个 zip。
 *
 * 用途：EdgeOne 控制台「手动上传」时需要 zip；用 CLI 部署时可以直接传 dist 文件夹，
 *       不需要本脚本。
 *
 * 用法：node build-deploy-zip.js [输出文件名]
 *       默认输出 edgeone-deploy.zip
 *
 * 只用 Node 内置模块，不依赖第三方包。
 * zip 采用「存储」方式（不压缩）——APK 本身已是压缩格式，再压收益极小，
 * 而免压缩实现更短、更不容易出错。
 */
const fs = require('fs');
const path = require('path');
const { verifyRelease } = require('./verify-release');

try { verifyRelease(); }
catch (error) {
  console.error('拒绝打包：' + error.message);
  process.exit(1);
}

const ROOT = __dirname;
const DIST = path.join(ROOT, 'dist');
const OUT = path.join(ROOT, process.argv[2] || 'edgeone-deploy.zip');

// ── CRC32 ────────────────────────────────────────────────
const CRC_TABLE = (() => {
  const t = new Int32Array(256);
  for (let i = 0; i < 256; i++) {
    let c = i;
    for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
    t[i] = c;
  }
  return t;
})();

function crc32(buf) {
  let c = 0xffffffff;
  for (let i = 0; i < buf.length; i++) c = CRC_TABLE[(c ^ buf[i]) & 0xff] ^ (c >>> 8);
  return (c ^ 0xffffffff) >>> 0;
}

// ── DOS 时间戳 ───────────────────────────────────────────
function dosDateTime(d) {
  const time = ((d.getHours() & 31) << 11) | ((d.getMinutes() & 63) << 5) | ((d.getSeconds() / 2) & 31);
  const date = (((d.getFullYear() - 1980) & 127) << 9) | (((d.getMonth() + 1) & 15) << 5) | (d.getDate() & 31);
  return { time, date };
}

// ── 收集 dist 下的文件（平铺，保持相对路径）─────────────
function walk(dir, base) {
  const out = [];
  for (const name of fs.readdirSync(dir)) {
    const full = path.join(dir, name);
    const rel = base ? base + '/' + name : name;
    const st = fs.statSync(full);
    if (st.isDirectory()) out.push(...walk(full, rel));
    else out.push({ full, rel, st });
  }
  return out;
}

if (!fs.existsSync(DIST)) {
  console.error('找不到 dist 目录：' + DIST);
  process.exit(1);
}

const files = walk(DIST, '').sort((a, b) => a.rel.localeCompare(b.rel));
if (!files.length) {
  console.error('dist 目录是空的');
  process.exit(1);
}

console.log('打包 ' + files.length + ' 个文件 → ' + path.basename(OUT));

const locals = [];
const centrals = [];
let offset = 0;

for (const f of files) {
  const data = fs.readFileSync(f.full);
  const nameBuf = Buffer.from(f.rel, 'utf8');
  const crc = crc32(data);
  const { time, date } = dosDateTime(f.st.mtime);

  // 本地文件头
  const lh = Buffer.alloc(30);
  lh.writeUInt32LE(0x04034b50, 0);
  lh.writeUInt16LE(20, 4);            // version needed
  lh.writeUInt16LE(0x0800, 6);        // flags: UTF-8
  lh.writeUInt16LE(0, 8);             // method: store
  lh.writeUInt16LE(time, 10);
  lh.writeUInt16LE(date, 12);
  lh.writeUInt32LE(crc, 14);
  lh.writeUInt32LE(data.length, 18);  // compressed size
  lh.writeUInt32LE(data.length, 22);  // uncompressed size
  lh.writeUInt16LE(nameBuf.length, 26);
  lh.writeUInt16LE(0, 28);            // extra length

  locals.push(lh, nameBuf, data);

  // 中央目录项
  const ch = Buffer.alloc(46);
  ch.writeUInt32LE(0x02014b50, 0);
  ch.writeUInt16LE(20, 4);            // version made by
  ch.writeUInt16LE(20, 6);            // version needed
  ch.writeUInt16LE(0x0800, 8);        // flags: UTF-8
  ch.writeUInt16LE(0, 10);            // method: store
  ch.writeUInt16LE(time, 12);
  ch.writeUInt16LE(date, 14);
  ch.writeUInt32LE(crc, 16);
  ch.writeUInt32LE(data.length, 20);
  ch.writeUInt32LE(data.length, 24);
  ch.writeUInt16LE(nameBuf.length, 28);
  ch.writeUInt16LE(0, 30);            // extra
  ch.writeUInt16LE(0, 32);            // comment
  ch.writeUInt16LE(0, 34);            // disk number
  ch.writeUInt16LE(0, 36);            // internal attrs
  ch.writeUInt32LE(0, 38);            // external attrs
  ch.writeUInt32LE(offset, 42);       // local header offset
  centrals.push(ch, nameBuf);

  console.log('  + ' + f.rel.padEnd(38) + (data.length / 1024).toFixed(1).padStart(9) + ' KB');

  offset += lh.length + nameBuf.length + data.length;
}

const centralBuf = Buffer.concat(centrals);
const eocd = Buffer.alloc(22);
eocd.writeUInt32LE(0x06054b50, 0);
eocd.writeUInt16LE(0, 4);
eocd.writeUInt16LE(0, 6);
eocd.writeUInt16LE(files.length, 8);
eocd.writeUInt16LE(files.length, 10);
eocd.writeUInt32LE(centralBuf.length, 12);
eocd.writeUInt32LE(offset, 16);
eocd.writeUInt16LE(0, 20);

fs.writeFileSync(OUT, Buffer.concat([...locals, centralBuf, eocd]));

const total = fs.statSync(OUT).size;
console.log('\n完成：' + OUT);
console.log('大小：' + (total / 1024 / 1024).toFixed(2) + ' MB');
