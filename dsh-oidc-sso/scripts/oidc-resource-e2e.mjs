#!/usr/bin/env node
// 跨服务端到端自检：IdP（标准 OIDC）签发的 access_token → dsh-manager-backend
// 本地 JWKS 验签 → 真实用户写入安装包上传/下载记录 → 管控端查询下载记录。
//
// 前置：IdP 在 9000、backend 在 8081（verify profile 自动跑 V12~V20 幂等迁移）。
//   node scripts/oidc-resource-e2e.mjs
//   DSH_RESOURCE_BASE=https://api.example.com node scripts/oidc-resource-e2e.mjs
//
// 只调用标准 OIDC 端点和 dsh-manager 的业务端点，不读任何一方的数据库，
// 因此替换 IdP / 资源服务实现后同样适用。
import { randomBytes, createHash } from "node:crypto";
import { readFileSync } from "node:fs";
import { resolve, dirname } from "node:path";
import { fileURLToPath } from "node:url";

const here = dirname(fileURLToPath(import.meta.url));
const ISSUER = process.env.OIDC_ISSUER || "http://127.0.0.1:9000";
const RESOURCE = (process.env.DSH_RESOURCE_BASE || "http://127.0.0.1:8081").replace(/\/$/, "");
const CLIENT_ID = process.env.OIDC_CLIENT_ID || "dsh-manager-console";
const REDIRECT_URI = "http://127.0.0.1:5173/oidc/callback";
const USERNAME = process.env.OIDC_USERNAME || "admin";
const AUDIENCE = process.env.OIDC_AUDIENCE || "dsh-manager";

function localBootstrapPassword() {
  try {
    const text = readFileSync(resolve(here, "../src/main/resources/application-local.yml"), "utf8");
    const lines = text.split(/\r?\n/);
    const start = lines.findIndex((l) => l.includes("bootstrap:"));
    for (let i = start + 1; i < lines.length; i++) {
      const m = lines[i].match(/^\s+password:\s*["']?([^"'\s]+)["']?\s*$/);
      if (m) return m[1];
      if (lines[i].trim() && !lines[i].startsWith(" ") && start >= 0) break;
    }
  } catch { /* 交给环境变量 */ }
  return "";
}
const PASSWORD = process.env.OIDC_PASSWORD || localBootstrapPassword();

let passed = 0;
const b64url = (data) => Buffer.from(data).toString("base64url");
const check = (condition, message) => { if (!condition) throw new Error(message); };
const pass = (name, detail) => {
  passed += 1;
  console.log(`PASS  ${name}${detail ? " — " + detail : ""}`);
};

async function obtainToken() {
  const discovery = await (await fetch(`${ISSUER}/.well-known/openid-configuration`)).json();
  const verifier = b64url(randomBytes(32));
  const challenge = createHash("sha256").update(verifier).digest("base64url");
  const state = b64url(randomBytes(16));
  const nonce = b64url(randomBytes(16));
  const params = new URLSearchParams({
    response_type: "code", client_id: CLIENT_ID, redirect_uri: REDIRECT_URI,
    scope: "openid profile email", state, nonce,
    code_challenge: challenge, code_challenge_method: "S256",
  });
  const form = new URLSearchParams(params);
  form.set("username", USERNAME);
  form.set("password", PASSWORD);
  const login = await fetch(`${ISSUER}/authorize/login`, {
    method: "POST",
    headers: { "content-type": "application/x-www-form-urlencoded" },
    body: form,
    redirect: "manual",
  });
  check(login.status === 302, `IdP 登录失败（${login.status}），请检查 OIDC_PASSWORD`);
  const cookies = login.headers.getSetCookie ? login.headers.getSetCookie() : [login.headers.get("set-cookie")].filter(Boolean);
  const cookie = cookies.map((c) => c.split(";")[0]).join("; ");
  const auth = await fetch(`${discovery.authorization_endpoint}?${params}`, { redirect: "manual", headers: { cookie } });
  check(auth.status === 302, `带会话访问 authorize 应 302，实际 ${auth.status}`);
  const location = new URL(auth.headers.get("location"), ISSUER);
  const code = location.searchParams.get("code");
  check(code && location.searchParams.get("state") === state, "授权码或 state 校验失败");
  const tokenResp = await fetch(discovery.token_endpoint, {
    method: "POST",
    headers: { "content-type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "authorization_code", code, redirect_uri: REDIRECT_URI,
      client_id: CLIENT_ID, code_verifier: verifier,
    }),
  });
  const tokens = await tokenResp.json();
  check(tokenResp.status === 200 && tokens.access_token, `换取令牌失败：${JSON.stringify(tokens)}`);
  const userinfo = await (await fetch(discovery.userinfo_endpoint, {
    headers: { authorization: `Bearer ${tokens.access_token}` },
  })).json();
  check(userinfo.sub, "userinfo 未返回 sub");
  return { accessToken: tokens.access_token, sub: userinfo.sub, name: userinfo.name || userinfo.preferred_username };
}

async function api(path, { token, body, method = "POST" } = {}) {
  const resp = await fetch(`${RESOURCE}${path}`, {
    method,
    headers: {
      ...(token ? { authorization: `Bearer ${token}` } : {}),
      "content-type": "application/json",
    },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
  });
  return { status: resp.status, json: await resp.json().catch(() => ({})) };
}

async function main() {
  check(PASSWORD, "缺少 bootstrap 口令：请设置 OIDC_PASSWORD 或提供 application-local.yml");
  const { accessToken, sub, name } = await obtainToken();
  pass("OIDC PKCE 换取真实用户令牌", `sub=${sub} name=${name}`);

  const anonymous = await api("/api/v1/client/app-package/list");
  check(anonymous.json.code === 40101, `无令牌应返回业务码 40101，实际 ${JSON.stringify(anonymous.json)}`);
  pass("资源服务拒绝无令牌请求", "code=40101");

  const invalid = await api("/api/v1/client/app-package/list", { token: "not-a-jwt" });
  check(invalid.json.code === 40101, `伪造令牌应返回 40101，实际 ${JSON.stringify(invalid.json)}`);
  pass("资源服务拒绝伪造 JWT", "code=40101");

  const listed = await api("/api/v1/client/app-package/list", { token: accessToken });
  check(listed.json.code === 0, `真 JWT 未被资源服务接受：${JSON.stringify(listed.json)}`);
  pass("JWKS 本地验签通过", `列表 ${listed.json.data?.length ?? 0} 条`);

  // 上传一个临时的合法 windows 安装包（.exe 后缀 + 合法 semver），发布后下载。
  const version = "9.9.9";
  const fd = new FormData();
  fd.set("file", new Blob([Buffer.from("E2E test package - not an installer")]), "wall-e2e-test.exe");
  fd.set("version", version);
  fd.set("os", "windows");
  fd.set("arch", "x86_64");
  fd.set("notes", "OIDC E2E 临时数据");
  fd.set("publishNow", "true");
  const upload = await fetch(`${RESOURCE}/api/v1/client/app-package/upload`, {
    method: "POST",
    headers: { authorization: `Bearer ${accessToken}` },
    body: fd,
  });
  const uploaded = await upload.json();
  check(uploaded.code === 0 && uploaded.data?.id, `上传失败：${JSON.stringify(uploaded)}`);
  const pkg = uploaded.data;
  check(pkg.createBy === sub, `上传 createBy 应为 OIDC sub，实际 ${pkg.createBy}`);
  check(pkg.createByName === name, `上传 createByName 应为真实用户名，实际 ${pkg.createByName}`);
  check(pkg.updateBy === sub && pkg.updateByName === name, "上传未记录最后操作人");
  pass("上传记录真实用户", `createBy=${pkg.createBy} createByName=${pkg.createByName}`);

  const downloadId = `e2e-${b64url(randomBytes(12))}`;
  const dl1 = await fetch(`${RESOURCE}${pkg.downloadPath}`, {
    headers: { authorization: `Bearer ${accessToken}`, "X-Download-Id": downloadId },
  });
  check(dl1.status === 200, `下载失败 HTTP ${dl1.status}`);
  const bytes = await dl1.arrayBuffer();
  check(bytes.byteLength > 0, "下载内容为空");
  const dl2 = await fetch(`${RESOURCE}${pkg.downloadPath}`, {
    headers: { authorization: `Bearer ${accessToken}`, "X-Download-Id": downloadId },
  });
  check(dl2.status === 200, `重复下载失败 HTTP ${dl2.status}`);
  await dl2.arrayBuffer();
  pass("安装包流式下载", `${bytes.byteLength} bytes，重试携带同一幂等键`);

  const logs = await api("/api/v1/client/app-package/download-logs", { token: accessToken, body: { limit: 50 } });
  check(logs.json.code === 0, `下载记录查询失败：${JSON.stringify(logs.json)}`);
  const mine = (logs.json.data || []).filter((row) => row.messageId === downloadId);
  check(mine.length === 1, `幂等键去重失败：同一 X-Download-Id 写入了 ${mine.length} 条`);
  const row = mine[0];
  check(row.userSub === sub, `下载记录 userSub 应为 ${sub}，实际 ${row.userSub}`);
  check(row.userName === name, `下载记录 userName 应为 ${name}，实际 ${row.userName}`);
  check(row.version === version && row.os === "windows" && row.arch === "x86_64", "下载记录版本/平台快照不符");
  check(row.clientId === CLIENT_ID, `下载记录 clientId 应为 ${CLIENT_ID}，实际 ${row.clientId}`);
  pass("下载记录写入真实用户 + 幂等去重", `userSub=${row.userSub} clientIp=${row.clientIp}`);

  const removed = await api(`/api/v1/client/app-package/delete/${pkg.id}`, { token: accessToken });
  check(removed.json.code === 0, `清理临时包失败：${JSON.stringify(removed.json)}`);
  pass("清理 E2E 临时安装包", `id=${pkg.id}`);

  console.log(`\n全部 ${passed} 项跨服务端到端自检通过（${ISSUER} → ${RESOURCE}）`);
}

main().catch((error) => {
  console.error(`FAIL  ${error.message}`);
  process.exit(1);
});
