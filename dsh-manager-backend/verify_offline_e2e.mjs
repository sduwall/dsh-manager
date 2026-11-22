#!/usr/bin/env node
// 端到端验证：服务端下架插件 -> 客户端 WS 收到 OFFLINE 通知
// ------------------------------------------------------------------
// 用法：
//   node --env-file=../.env verify_offline_e2e.mjs
//   （需先启动：mysql5 / redis7 / centrifugo6 / 后端 8080 / OIDC 9000）
// 流程：
//   1. PKCE 登录 OIDC 拿 access_token
//   2. 调后端 /api/v1/capability/push/token 拿 Centrifugo JWT（模拟客户端）
//   3. 用该 JWT 连 WS 并订阅 dsh:capability:catalog
//   4. 调 PUT /api/v1/plugin/info 把某个已上架(status=1)插件改为下架(status=0)
//   5. 断言 WS 收到 eventType=OFFLINE 且 capCode 匹配
//   6. 无论成败，finally 里把插件状态恢复为 1（不残留副作用）
// 说明：不读取/打印任何 Centrifugo 密钥，连接 token 走后端正常签发。
import { createHash, randomBytes } from "node:crypto";

const BASE = (process.env.BASE_URL || "http://127.0.0.1:8080").replace(/\/$/, "");
const WS = process.env.DSH_CENTRIFUGO_CLIENT_URL || "ws://127.0.0.1:8000/connection/websocket";
const ISSUER = (process.env.OIDC_ISSUER || "http://127.0.0.1:9000").replace(/\/$/, "");
const PASSWORD = process.env.OIDC_PASSWORD || process.env.DSH_OIDC_BOOTSTRAP_PASSWORD || "";
const CLIENT_ID = process.env.OIDC_CLIENT_ID || "dsh-manager-console";
const REDIRECT_URI = process.env.OIDC_REDIRECT_URI || "http://127.0.0.1:5173/oidc/callback";
const USERNAME = process.env.OIDC_USERNAME || "admin";

let pass = 0, fail = 0;
const ok = (m) => { console.log(`  [OK]   ${m}`); pass++; };
const bad = (m) => { console.log(`  [FAIL] ${m}`); fail++; };
const info = (m) => console.log(`  [..]   ${m}`);
const b64url = (v) => Buffer.from(v).toString("base64url");
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

async function obtainToken() {
  if (process.env.DSH_ACCESS_TOKEN) return process.env.DSH_ACCESS_TOKEN;
  if (!PASSWORD) throw new Error("需要 DSH_ACCESS_TOKEN 或 DSH_OIDC_BOOTSTRAP_PASSWORD");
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

function connect(token, timeoutMs = 8000) {
  return new Promise((resolveC, rejectC) => {
    const ws = new WebSocket(WS);
    const pending = [], waiters = [];
    let settled = false;
    const timer = setTimeout(() => {
      if (!settled) { settled = true; try { ws.close(); } catch {} rejectC(new Error("连接超时")); }
    }, timeoutMs);
    ws.onopen = () => ws.send(JSON.stringify({ id: 1, connect: { token } }));
    ws.onerror = () => {
      if (!settled) { settled = true; clearTimeout(timer); rejectC(new Error("WebSocket 被拒")); }
    };
    ws.onmessage = (e) => {
      let msg; try { msg = JSON.parse(e.data); } catch { return; }
      if (msg.connect || msg.connected) {
        if (!settled) { settled = true; clearTimeout(timer); resolveC(api); }
        return;
      }
      if (msg.error) { info(`服务端消息: ${JSON.stringify(msg.error)}`); return; }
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

async function main() {
  console.log("====================================================");
  console.log(" 插件下线 -> 客户端通知 端到端验证");
  console.log(` BASE=${BASE}  WS=${WS}`);
  console.log("====================================================");

  let accessToken;
  try { accessToken = await obtainToken(); info("OIDC token 已取得"); }
  catch (e) { bad(`取 token 失败: ${e.message}`); return finish(); }
  const authH = { authorization: `Bearer ${accessToken}` };

  // 1) 拿后端签发的推送 token（模拟客户端）
  const pr = await fetch(`${BASE}/api/v1/capability/push/token`, { headers: authH }).catch(() => null);
  const pj = await pr?.json().catch(() => ({})) ?? {};
  if (!pj?.data?.token) { bad(`/push/token 失败 HTTP=${pr?.status ?? "连接失败"} 请确认后端新代码已部署`); return finish(); }
  info(`推送 token 已取得（channel=${pj.data.channel || "dsh:capability:catalog"}）`);

  // 2) 连 WS（模拟客户端在线）
  let ws;
  try { ws = await connect(pj.data.token); ok("客户端 WS 连接 + 订阅成功"); }
  catch (e) { bad(`WS 连接失败: ${e.message}`); return finish(); }
  await sleep(300);

  // 3) 找一个已上架插件（status=1）
  const lr = await fetch(`${BASE}/api/v1/plugin/list`, { headers: authH }).catch(() => null);
  const lj = await lr?.json().catch(() => ({})) ?? {};
  const list = Array.isArray(lj.data) ? lj.data : [];
  const target = list.find((x) => Number(x.status) === 1);
  if (!target) {
    bad("列表里没有 status=1 的已上架插件，请先上架一个再验证");
    ws.close(); return finish();
  }
  info(`选中插件: capCode=${target.capCode} id=${target.id} status=${target.status}`);

  try {
    // 4) 下架：status 1 -> 0（触发 OFFLINE）
    const off = await fetch(`${BASE}/api/v1/plugin/info`, {
      method: "PUT",
      headers: { ...authH, "content-type": "application/json" },
      body: JSON.stringify({ id: target.id, status: 0 }),
    });
    const offj = await off.json().catch(() => ({}));
    if (!off.ok || offj.code !== 0) { bad(`下架请求失败 HTTP=${off.status} ${JSON.stringify(offj)}`); return finish(); }
    ok(`已下架 capCode=${target.capCode}（status 1->0）`);

    // 5) 断言客户端收到 OFFLINE
    const pub = await ws.waitEvent(8000);
    const d = pub?.data || {};
    const t = String(d.eventType || "").toUpperCase();
    if (t === "OFFLINE" && Number(d.status) === 0 && d.capCode === target.capCode) {
      ok(`客户端收到 OFFLINE 通知: ${JSON.stringify(d)}`);
    } else {
      bad(`事件不符预期: ${JSON.stringify(d)}（期望 eventType=OFFLINE status=0 capCode=${target.capCode}）`);
    }
  } catch (e) {
    bad(`端到端失败: ${e.message}`);
  } finally {
    ws.close();
    // 6) 恢复原状态，不残留副作用
    try {
      const back = await fetch(`${BASE}/api/v1/plugin/info`, {
        method: "PUT",
        headers: { ...authH, "content-type": "application/json" },
        body: JSON.stringify({ id: target.id, status: 1 }),
      });
      const bj = await back.json().catch(() => ({}));
      if (back.ok && bj.code === 0) ok(`已恢复插件 status=1（capCode=${target.capCode}）`);
      else bad(`恢复失败，请手动把 capCode=${target.capCode} 重新上架: ${JSON.stringify(bj)}`);
    } catch (e) { bad(`恢复失败（${e.message}），请手动重新上架 capCode=${target.capCode}`); }
  }
  finish();
}

function finish() {
  console.log("====================================================");
  console.log(` 通过 ${pass}  失败 ${fail}`);
  console.log("====================================================");
  process.exit(fail ? 1 : 0);
}

main().catch((e) => { console.error("脚本异常:", e); process.exit(2); });
