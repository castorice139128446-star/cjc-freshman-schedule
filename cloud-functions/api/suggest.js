/**
 * 功能建议接收接口
 *
 * EdgeOne Makers Cloud Function。
 * 目录约定：cloud-functions/api/suggest.js  →  访问路径 /api/suggest
 *
 * 行为：
 *   1. 校验并清洗文本
 *   2. 结构化写入运行时日志（控制台 → 可观测性 → 日志分析 可按 SUGGEST 搜到）
 *   3. 若下面 WEBHOOK_URL 填了「群机器人」地址，则同时推送到群里（实时通知）
 *
 * 为什么把 webhook 写在这里、而不是前端：
 *   这是服务端代码，浏览器拿不到这个地址，不会被滥用。
 */

// ── 想实时收到建议就把群机器人地址填这里，留空则只写日志 ──────────
// 支持：飞书 / 钉钉 / 企业微信 的群机器人 webhook
const WEBHOOK_URL = '';

const MAX_LEN = 1000;
const MIN_LEN = 2;

// 简易限流：同一 IP 每小时最多 10 条（内存级，够用即可）
const WINDOW_MS = 60 * 60 * 1000;
const MAX_PER_WINDOW = 10;
const hits = new Map();

function rateLimited(ip) {
  const now = Date.now();
  const rec = hits.get(ip);
  if (!rec || now - rec.start > WINDOW_MS) {
    hits.set(ip, { start: now, count: 1 });
    return false;
  }
  rec.count += 1;
  // 顺手清理过期记录，避免 Map 无限增长
  if (hits.size > 2000) {
    for (const [k, v] of hits) if (now - v.start > WINDOW_MS) hits.delete(k);
  }
  return rec.count > MAX_PER_WINDOW;
}

function json(body, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      'content-type': 'application/json; charset=utf-8',
      'cache-control': 'no-store',
    },
  });
}

/** 按不同机器人的格式组装推送体 */
function buildWebhookPayload(text) {
  // 飞书
  if (/open\.feishu\.cn|lark/i.test(WEBHOOK_URL)) {
    return { msg_type: 'text', content: { text } };
  }
  // 企业微信
  if (/qyapi\.weixin\.qq\.com/i.test(WEBHOOK_URL)) {
    return { msgtype: 'text', text: { content: text } };
  }
  // 钉钉（默认）
  return { msgtype: 'text', text: { content: text } };
}

export default async function onRequest(context) {
  const req = context.request;

  if (req.method === 'OPTIONS') {
    return new Response(null, {
      status: 204,
      headers: {
        'access-control-allow-methods': 'POST, OPTIONS',
        'access-control-allow-headers': 'content-type',
      },
    });
  }

  if (req.method !== 'POST') {
    return json({ ok: false, error: '请用 POST 提交' }, 405);
  }

  // 取真实客户端 IP（EdgeOne 会带上）
  const ip =
    (context.request.headers.get('eo-connecting-ip') ||
      req.headers.get('x-forwarded-for') ||
      'unknown').split(',')[0].trim();

  if (rateLimited(ip)) {
    return json({ ok: false, error: '提交太频繁了，请过一会儿再试' }, 429);
  }

  let payload;
  try {
    payload = await req.json();
  } catch {
    return json({ ok: false, error: '请求格式不对' }, 400);
  }

  const raw = typeof payload?.text === 'string' ? payload.text : '';
  // 去掉控制字符，压掉多余空行
  const text = raw
    .replace(/[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F]/g, '')
    .replace(/\n{3,}/g, '\n\n')
    .trim();

  if (text.length < MIN_LEN) {
    return json({ ok: false, error: '再多写几个字吧' }, 400);
  }
  if (text.length > MAX_LEN) {
    return json({ ok: false, error: `最多 ${MAX_LEN} 个字` }, 400);
  }

  const contact = String(payload?.contact ?? '').slice(0, 80).trim();
  const at = new Date().toISOString();
  const id = Math.random().toString(36).slice(2, 10);

  // ① 写日志：控制台「日志分析」里搜 SUGGEST 就能看到
  console.log(
    '[SUGGEST] ' +
      JSON.stringify({ id, at, ip, contact, text })
  );

  // ② 推送到群（可选）
  if (WEBHOOK_URL) {
    try {
      const body = buildWebhookPayload(
        `【牢大课程表 · 功能建议】\n${text}` +
          (contact ? `\n\n联系方式：${contact}` : '') +
          `\n\n时间：${at}`
      );
      const res = await fetch(WEBHOOK_URL, {
        method: 'POST',
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify(body),
      });
      if (!res.ok) {
        console.error(`[SUGGEST] webhook 推送失败: HTTP ${res.status}`);
      }
    } catch (e) {
      console.error('[SUGGEST] webhook 推送异常: ' + (e && e.message));
    }
  }

  return json({ ok: true, id });
}
