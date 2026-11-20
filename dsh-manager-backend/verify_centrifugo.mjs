#!/usr/bin/env node
// Centrifugo 实时推送链路分层验证（只读密钥、绝不打印明文）
// ------------------------------------------------------------------
// 用法：
//   node verify_centrifugo.mjs              # 默认跑 A + B
//   node verify_centrifugo.mjs --layer=A    # 只跑中间层（不依赖后端重启）
//   node verify_centrifugo.mjs --layer=B    # 后端签发 token（需新代码 + OIDC）
//   node verify_centrifugo.mjs --layer=C    # 交互监听：去管控台下架一个插件
//   node verify_centrifugo.mjs --layer=all  # A + B + C
// 分层：
//   A 中间层：自签 JWT → WS 连接订阅 → HTTP publish → 确认收到 publication（纯 Centrifugo）
//   B 后端侧：OIDC token → /push/token → 用后端签发的 JWT 连 WS → 确认被接受
//   C 端到端：连 WS 后提示人工下架插件 → 捕获 OFFLINE 事件
// 密钥来源：runtime/centrifugo/config.json（Centrifugo 实际生效的配置），不读 .env、不打印。
// 环境变量：DSH_CENTRIFUGO_URL / _CLIENT_URL / _CHANNEL / BASE_URL / OIDC_ISSUER
//           DSH_ACCESS_TOKEN（可选）或 DSH_OIDC_BOOTSTRAP_PASSWORD（自动 PKCE 取 token）
import { readFileSync, existsSync } from "node:fs";
import { createHmac, randomBytes, createHash } from "node:crypto";
import { resolve, dirname } from "node:path";
import { fileURLToPath } from "node:url";

const HERE = dirname(fileURLToPath(import.meta.url));
const CONFIG = resolve(HERE, "runtime/centrifugo/config.json");
const HTTP = (process.env.DSH_CENTRIFUGO_URL || "http://127.0.0.1:8000").replace(/\/$/, "");
const WS = process.env.DSH_CENTRIFUGO_CLIENT_URL || "ws://127.0.0.1:8000/connection/websocket";
const CHANNEL = process.env.DSH_CENTRIFUGO_CHANNEL || "dsh:capability:catalog";
const BASE = (process.env.BASE_URL || "http://127.0.0.1:8080").replace(/\/$/, "");
const ISSUER = (process.env.OIDC_ISSUER || "http://127.0.0.1:9000").replace(/\/$/, "");
const PASSWORD = process.env.OIDC_PASSWORD || process.env.DSH_OIDC_BOOTSTRAP_PASSWORD || "";
const CLIENT_ID = process.env.OIDC_CLIENT_ID || "dsh-manager-console";
const REDIRECT_URI = process.env.OIDC_REDIRECT_URI || "http://127.0.0.1:5173/oidc/callback";
const USERNAME = process.env.OIDC_USERNAME || "admin";

const arg = process.argv.find((a) => a.startsWith("--layer="));
const LAYER = arg ? arg.split("=")[1].toUpperCase() : "AB";

let pass = 0, fail = 0;
const ok = (m) => { console.log(`  [OK]   ${m}`); pass++; };
const bad = (m) => { console.log(`  [FAIL] ${m}`); fail++; };
const info = (m) => console.log(`  [..]   ${m}`);
const b64url = (v) => Buffer.from(v).toString("base64url");
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

function loadKeys() {
  if (!existsSync(CONFIG)) throw new Error(`配置不存在: ${CONFIG}\n         请先启动 Centrifugo 容器：docker compose up -d centrifugo`);
  const cfg = JSON.parse(readFileSync(CONFIG, "utf8"));
  const apiKey = cfg?.http_api?.key;
  const hmac = cfg?.client?.token?.hmac_secret_key;
  if (!apiKey || !hmac) throw new Error("config.json 缺少 http_api.key 或 client.token.hmac_secret_key");
  return { apiKey, hmac };
}

function signJwt(secret, payload) {
  const h = b64url(JSON.stringify({ alg: "HS256", typ: "JWT" }));
  const p = b64url(JSON.stringify(payload));
  const s = createHmac("sha256", secret).update(`${h}.${p}`).digest("base64url");
  return `${h}.${p}.${s}`;
}

function connect(token, timeoutMs = 8000) {
  return new Promise((resolveC, rejectC) => {
    const ws = new WebSocket(WS);
    const pending = [], waiters = [];
    let settled = false;
    const timer = setTimeout(() => {
      if (!settled) { settled = true; try { ws.close(); } catch {} rejectC(new Error("连接超时")); }
    }, timeoutMs);
    // Centrifugo v6 要求命令 id > 0，否则以 3501 bad request 断连。
    ws.onopen = () => ws.send(JSON.stringify({ id: 1, connect: { token } }));
    ws.onerror = () => {
      if (!settled) { settled = true; clearTimeout(timer); rejectC(new Error("WebSocket 被拒（token 密钥与 Centrifugo 不一致？）")); }
    };
    ws.onmessage = (e) => {
      let msg; try { msg = JSON.parse(e.data); } catch { return; }
      if (msg.connect || msg.connected) {
        if (!settled) { settled = true; clearTimeout(timer); resolveC(api); }
        return;
      }
      if (msg.error) { info(`服务端消息: ${JSON.stringify(msg.error)}`); return; }
      // 服务端订阅（token channels claim）用 push.pub 推送；客户端 subscribe 用 publication。
      const pub = msg.publication || msg.push?.pub || null;
      if (pub) {
        const w = waiters.shift();
        if (w) w(pub); else pending.push(pub);
      }
    };
    const api = {
      waitEvent(ms = 8000) {
        return new Promise((res, rej) => {
          if (pending.length) return res(pending.shift());
          const t = setTimeout(() => rej(new Error("超时未收到事件")), ms);
          waiters.push((p) => { clearTimeout(t); res(p); });
        });
      },
      close() { try { ws.close(); } catch {} },
    };
  });
}

async function publish(apiKey, data) {
  const r = await fetch(`${HTTP}/api/publish`, {
    method: "POST",
    headers: { "content-type": "application/json", "X-API-Key": apiKey },
    body: JSON.stringify({ channel: CHANNEL, data }),
  });
  const j = await r.json().catch(() => ({}));
  if (!r.ok || j.error) throw new Error(`publish 失败 HTTP=${r.status} ${JSON.stringify(j)}`);
  return j;
}

async function layerA() {
  console.log("\n===== A. Centrifugo 中间层（自签 token，不依赖后端）=====");
  const { apiKey, hmac } = loadKeys();
  info("已从 config.json 读取生效密钥（不打印）");
  const probe = await fetch(`${HTTP}/api/info`, {
    method: "POST", headers: { "X-API-Key": apiKey },
  }).catch(() => null);
  if (probe && probe.status !== 404) info(`服务探活 POST /api/info = ${probe.status}（服务在线）`);
  else { bad(`服务探活失败 = ${probe?.status ?? "连接失败"}（Centrifugo 是否在 8000 启动？）`); return; }
  const now = Math.floor(Date.now() / 1000);
  const token = signJwt(hmac, { sub: "verify-local", iat: now, exp: now + 300, channels: [CHANNEL] });
  let ws;
  try {
    ws = await connect(token);
    ok("WebSocket 连接 + 自动订阅频道成功");
    await sleep(300); // 等服务端完成 channels claim 的自动订阅
    const marker = `probe-${Date.now()}`;
    await publish(apiKey, { eventType: "PROBE", marker, source: "verify_centrifugo" });
    info("已发布 PROBE 消息，等待回传...");
    const pub = await ws.waitEvent(8000);
    if (pub?.data?.marker === marker) ok(`收到 publication，marker 匹配`);
    else bad(`收到 publication 但 marker 不符: ${JSON.stringify(pub?.data)}`);
  } catch (e) {
    bad(`中间层闭环失败: ${e.message}`);
  } finally { ws?.close(); }
}

async function obtainToken() {
  if (process.env.DSH_ACCESS_TOKEN) return process.env.DSH_ACCESS_TOKEN;
  if (!PASSWORD) throw new Error("需要 DSH_ACCESS_TOKEN 或 DSH_OIDC_BOOTSTRAP_PASSWORD 才能取 OIDC token");
  const discovery = await (await fetch(`${ISSUER}/.well-known/openid-configuration`)).json();
  const verifier = b64url(randomBytes(32));
  const challenge = createHash("sha256").update(verifier).digest("base64url");
  const state = b64url(randomBytes(16)), nonce = b64url(randomBytes(16));
  const params = new URLSearchParams({
    response_type: "code", client_id: CLIENT_ID, redirect_uri: REDIRECT_URI,
    scope: "openid profile email", state, nonce,
    code_challenge: challenge, code_challenge_method: "S256",
  });
  const form = new URLSearchParams(params);
  form.set("username", USERNAME); form.set("password", PASSWORD);
  const login = await fetch(`${ISSUER}/authorize/login`, {
    method: "POST", headers: { "content-type": "application/x-www-form-urlencoded" },
    body: form, redirect: "manual",
  });
  if (login.status !== 302) throw new Error(`IdP 登录失败 ${login.status}，检查口令`);
  const cookies = (login.headers.getSetCookie
    ? login.headers.getSetCookie()
    : [login.headers.get("set-cookie")].filter(Boolean)
  ).map((c) => c.split(";")[0]).join("; ");
  const auth = await fetch(`${discovery.authorization_endpoint}?${params}`, { redirect: "manual", headers: { cookie: cookies } });
  const loc = new URL(auth.headers.get("location"), ISSUER);
  const code = loc.searchParams.get("code");
  if (!code) throw new Error("授权码获取失败");
  const tr = await fetch(discovery.token_endpoint, {
    method: "POST", headers: { "content-type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({ grant_type: "authorization_code", code, redirect_uri: REDIRECT_URI, client_id: CLIENT_ID, code_verifier: verifier }),
  });
  const tj = await tr.json();
  if (!tj.access_token) throw new Error(`换取 token 失败 ${JSON.stringify(tj)}`);
  return tj.access_token;
}

async function layerB() {
  console.log("\n===== B. 后端签发 token（需重启后的新代码 + OIDC）=====");
  let accessToken;
  try { accessToken = await obtainToken(); info(`已取得 OIDC token（len=${accessToken.length}）`); }
  catch (e) { bad(`取 token 失败: ${e.message}`); return; }
  const r = await fetch(`${BASE}/api/v1/capability/push/token`, {
    headers: { authorization: `Bearer ${accessToken}` },
  }).catch(() => null);
  const j = await r?.json().catch(() => ({})) ?? {};
  if (r?.ok && j.code === 0 && j.data?.enabled && j.data?.token) {
    ok(`/push/token 返回 enabled=true（channel=${j.data.channel}）`);
  } else {
    bad(`/push/token 异常 HTTP=${r?.status ?? "连接失败"} code=${j.code}（后端是否仍为旧代码/未重启？）`);
    return;
  }
  const d = j.data;
  let ws;
  try {
    ws = await connect(d.token);
    ok("后端签发的 token 被 Centrifugo 接受（连接成功）");
    await sleep(300); // 等服务端完成 channels claim 的自动订阅
    const { apiKey } = loadKeys();
    const marker = `probe-backend-${Date.now()}`;
    await publish(apiKey, { eventType: "PROBE", marker });
    const pub = await ws.waitEvent(8000);
    if (pub?.data?.marker === marker) ok("用后端 token 的连接收到发布事件");
    else bad("未收到事件");
  } catch (e) { bad(`后端 token 验证失败: ${e.message}`); }
  finally { ws?.close(); }
}

async function layerC() {
  console.log("\n===== C. 下架端到端（交互监听 60s）=====");
  let accessToken;
  try { accessToken = await obtainToken(); }
  catch (e) { bad(`取 token 失败: ${e.message}`); return; }
  const jr = await fetch(`${BASE}/api/v1/capability/push/token`, { headers: { authorization: `Bearer ${accessToken}` } }).catch(() => null);
  const j = await jr?.json().catch(() => ({})) ?? {};
  if (!j?.data?.token) { bad("无法取得推送 token，跳过"); return; }
  const ws = await connect(j.data.token).catch((e) => { bad(e.message); return null; });
  if (!ws) return;
  ok("监听已就绪 → 请现在去管控台【插件管理】下架任意一个已上架插件");
  try {
    const pub = await ws.waitEvent(60000);
    const t = String(pub?.data?.eventType || "").toUpperCase();
    if (t === "OFFLINE" || pub?.data?.status === 0) ok(`捕获下架事件: ${JSON.stringify(pub.data)}`);
    else ok(`捕获目录变更事件（非 OFFLINE）: ${JSON.stringify(pub.data)}`);
  } catch (e) { bad(`60s 内未捕获事件: ${e.message}`); }
  finally { ws.close(); }
}

async function main() {
  console.log("====================================================");
  console.log(" Centrifugo 实时推送链路验证");
  console.log(` HTTP=${HTTP}  WS=${WS}`);
  console.log(` CH=${CHANNEL}  LAYER=${LAYER}`);
  console.log("====================================================");
  if (["A", "ALL", "AB"].includes(LAYER)) await layerA();
  if (["B", "ALL", "AB"].includes(LAYER)) await layerB();
  if (LAYER === "C") await layerC();
  console.log("\n====================================================");
  console.log(` 通过 ${pass}  失败 ${fail}`);
  console.log("====================================================");
  process.exit(fail ? 1 : 0);
}
main().catch((e) => { console.error("验证脚本异常:", e); process.exit(2); });
