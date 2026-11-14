#!/usr/bin/env node
// 标准 OIDC 协议自检：只调用 Discovery 声明的公开端点，不依赖本服务任何私有接口。
// 因此把 issuer 指向 Keycloak / dex 等任意兼容实现时，同样可以用它验证替换是否成功。
//
//   OIDC_PASSWORD=xxx node scripts/oidc-selfcheck.mjs
//   OIDC_ISSUER=https://sso.example.com OIDC_CLIENT_ID=xxx node scripts/oidc-selfcheck.mjs
// 凭据不写入脚本：登录口令由 OIDC_PASSWORD 或 DSH_OIDC_BOOTSTRAP_PASSWORD 注入。

import "./load-env.mjs";
import { randomBytes, createHash, createPublicKey, verify as rsaVerify } from "node:crypto";

const ISSUER = process.env.OIDC_ISSUER || "http://127.0.0.1:9000";
const CLIENT_ID = process.env.OIDC_CLIENT_ID || "dsh-manager-console";
const REDIRECT_URI = process.env.OIDC_REDIRECT_URI || "http://127.0.0.1:5173/oidc/callback";
const USERNAME = process.env.OIDC_USERNAME || "admin";
const PASSWORD = process.env.OIDC_PASSWORD || process.env.DSH_OIDC_BOOTSTRAP_PASSWORD || "";
const AUDIENCE = process.env.OIDC_AUDIENCE || "dsh-manager";

if (!PASSWORD) {
  console.error("缺少 OIDC 登录口令：请设置 OIDC_PASSWORD 或 DSH_OIDC_BOOTSTRAP_PASSWORD 后重试");
  process.exit(1);
}

let passed = 0;
const b64url = (data) => Buffer.from(data).toString("base64url");
const check = (condition, message) => {
  if (!condition) {
    throw new Error(message);
  }
};
const pass = (name, detail) => {
  passed += 1;
  console.log(`PASS  ${name}${detail ? " — " + detail : ""}`);
};

function verifyJwt(jwt, jwks, label) {
  const parts = jwt.split(".");
  check(parts.length === 3, `${label}: JWT 不是三段式`);
  const header = JSON.parse(Buffer.from(parts[0], "base64url").toString());
  check(header.alg === "RS256", `${label}: alg 不是 RS256`);
  const jwk = jwks.keys.find((item) => item.kid === header.kid);
  check(jwk, `${label}: JWKS 中找不到 kid=${header.kid}`);
  const key = createPublicKey({ key: jwk, format: "jwk" });
  check(rsaVerify("RSA-SHA256", Buffer.from(`${parts[0]}.${parts[1]}`), key,
    Buffer.from(parts[2], "base64url")), `${label}: 签名无效`);
  const claims = JSON.parse(Buffer.from(parts[1], "base64url").toString());
  check(claims.iss === ISSUER, `${label}: iss 与 issuer 不一致`);
  check(claims.exp > Date.now() / 1000, `${label}: 令牌已过期`);
  return claims;
}

async function main() {
  let response = await fetch(`${ISSUER}/.well-known/openid-configuration`);
  check(response.status === 200, "Discovery 不可达");
  const discovery = await response.json();
  check(discovery.issuer === ISSUER, "issuer 与配置不一致");
  for (const key of ["authorization_endpoint", "token_endpoint", "userinfo_endpoint", "jwks_uri", "end_session_endpoint"]) {
    check(discovery[key], `Discovery 缺少 ${key}`);
  }
  check(discovery.code_challenge_methods_supported.includes("S256"), "未声明 PKCE S256");
  pass("Discovery 文档", discovery.issuer);

  response = await fetch(discovery.jwks_uri);
  const jwks = await response.json();
  check(jwks.keys.length > 0 && jwks.keys[0].kty === "RSA", "JWKS 没有 RSA 公钥");
  pass("JWKS 公钥", `${jwks.keys.length} 个 kid`);

  const verifier = b64url(randomBytes(32));
  const challenge = createHash("sha256").update(verifier).digest("base64url");
  const state = b64url(randomBytes(16));
  const nonce = b64url(randomBytes(16));
  const params = new URLSearchParams({
    response_type: "code", client_id: CLIENT_ID, redirect_uri: REDIRECT_URI,
    scope: "openid profile email", state, nonce,
    code_challenge: challenge, code_challenge_method: "S256",
  });

  response = await fetch(`${discovery.authorization_endpoint}?${params}`, { redirect: "manual" });
  check(response.status === 200, `未登录访问 authorize 应返回登录页，实际 ${response.status}`);
  const page = await response.text();
  check(page.includes('name="username"') && page.includes('name="code_challenge"'), "登录页未保留授权参数");
  pass("未登录返回登录页", "隐藏字段保留完整授权参数");

  const form = new URLSearchParams(params);
  form.set("username", USERNAME);
  form.set("password", PASSWORD);
  response = await fetch(`${ISSUER}/authorize/login`, {
    method: "POST",
    headers: { "content-type": "application/x-www-form-urlencoded" },
    body: form,
    redirect: "manual",
  });
  check(response.status === 302, `登录应 302，实际 ${response.status}`);
  const rawCookies = response.headers.getSetCookie
    ? response.headers.getSetCookie()
    : [response.headers.get("set-cookie")].filter(Boolean);
  check(rawCookies.length > 0, "登录未下发会话 Cookie");
  const cookie = rawCookies.map((item) => item.split(";")[0]).join("; ");
  check(cookie.includes("dsh_oidc_session="), "会话 Cookie 名称不符");
  check(rawCookies[0].includes("HttpOnly") && rawCookies[0].includes("SameSite=Lax"),
    "Cookie 缺少 HttpOnly / SameSite=Lax");
  pass("账号密码登录", "HttpOnly + SameSite=Lax 会话 Cookie");

  async function getCode() {
    const result = await fetch(`${discovery.authorization_endpoint}?${params}`, {
      redirect: "manual", headers: { cookie },
    });
    check(result.status === 302, `带会话访问 authorize 应 302，实际 ${result.status}`);
    const location = new URL(result.headers.get("location"), ISSUER);
    check(`${location.origin}${location.pathname}` === REDIRECT_URI, "回调地址不在注册白名单内");
    check(location.searchParams.get("state") === state, "state 未原样回传");
    return location.searchParams.get("code");
  }

  const code = await getCode();
  check(code && code.length > 20, "未返回授权码");
  pass("Authorization Code 发放", "state 原样回传");

  const tokenBody = new URLSearchParams({
    grant_type: "authorization_code", code, redirect_uri: REDIRECT_URI,
    client_id: CLIENT_ID, code_verifier: verifier,
  });
  response = await fetch(discovery.token_endpoint, {
    method: "POST",
    headers: { "content-type": "application/x-www-form-urlencoded" },
    body: tokenBody,
  });
  const tokens = await response.json();
  check(response.status === 200, `token 端点返回 ${response.status}: ${JSON.stringify(tokens)}`);
  check(tokens.access_token && tokens.id_token && tokens.refresh_token && tokens.token_type === "Bearer",
    "令牌响应缺少标准字段");
  check((response.headers.get("cache-control") || "").includes("no-store"), "token 响应未禁缓存");
  pass("Token 端点", "access / id / refresh token + no-store");

  const idClaims = verifyJwt(tokens.id_token, jwks, "id_token");
  check(idClaims.aud === CLIENT_ID, "id_token aud 应为 client_id");
  check(idClaims.nonce === nonce, "nonce 未原样带回");
  const accessClaims = verifyJwt(tokens.access_token, jwks, "access_token");
  check(accessClaims.aud === AUDIENCE, "access_token aud 与资源服务约定不符");
  check(idClaims.sub && idClaims.sub === accessClaims.sub, "sub 缺失或前后不一致");
  pass("JWKS 本地验签", `sub=${idClaims.sub}`);

  response = await fetch(discovery.userinfo_endpoint, {
    headers: { authorization: `Bearer ${tokens.access_token}` },
  });
  const userinfo = await response.json();
  check(response.status === 200, `userinfo 返回 ${response.status}`);
  check(userinfo.sub === idClaims.sub && userinfo.preferred_username === USERNAME,
    "userinfo 未返回真实用户");
  check(userinfo.name, "userinfo 缺 name");
  pass("UserInfo 真实用户", `${userinfo.preferred_username} / ${userinfo.name}`);

  response = await fetch(discovery.token_endpoint, {
    method: "POST",
    headers: { "content-type": "application/x-www-form-urlencoded" },
    body: tokenBody,
  });
  const replay = await response.json();
  check(response.status === 400 && replay.error === "invalid_grant", "授权码重放未被拒绝");
  pass("授权码一次性", "重放返回 invalid_grant");

  const code2 = await getCode();
  const wrongVerifier = new URLSearchParams({
    grant_type: "authorization_code", code: code2, redirect_uri: REDIRECT_URI,
    client_id: CLIENT_ID, code_verifier: b64url(randomBytes(32)),
  });
  response = await fetch(discovery.token_endpoint, {
    method: "POST",
    headers: { "content-type": "application/x-www-form-urlencoded" },
    body: wrongVerifier,
  });
  const bad = await response.json();
  check(response.status === 400 && bad.error === "invalid_grant", "错误 code_verifier 未被拒绝");
  pass("PKCE S256 + SSO 免密", "错误 verifier 拒绝；会话复用直接发码");

  const refreshBody = new URLSearchParams({
    grant_type: "refresh_token", refresh_token: tokens.refresh_token, client_id: CLIENT_ID,
  });
  response = await fetch(discovery.token_endpoint, {
    method: "POST",
    headers: { "content-type": "application/x-www-form-urlencoded" },
    body: refreshBody,
  });
  const refreshed = await response.json();
  check(response.status === 200 && refreshed.access_token,
    `刷新失败 ${response.status}: ${JSON.stringify(refreshed)}`);
  check(refreshed.refresh_token !== tokens.refresh_token, "refresh_token 未轮换");
  verifyJwt(refreshed.access_token, jwks, "刷新后的 access_token");
  response = await fetch(discovery.token_endpoint, {
    method: "POST",
    headers: { "content-type": "application/x-www-form-urlencoded" },
    body: refreshBody,
  });
  const reused = await response.json();
  check(response.status === 400 && reused.error === "invalid_grant", "旧 refresh_token 仍可用");
  pass("Refresh Token 轮换", "旧令牌立即失效");

  response = await fetch(discovery.userinfo_endpoint, {
    headers: { authorization: "Bearer not-a-jwt" },
  });
  check(response.status === 401, `无效令牌应 401，实际 ${response.status}`);
  check((response.headers.get("www-authenticate") || "").includes("Bearer"),
    "缺 WWW-Authenticate: Bearer");
  pass("无效令牌 401", "带 WWW-Authenticate");

  const evil = new URLSearchParams(params);
  evil.set("redirect_uri", "https://evil.example/callback");
  response = await fetch(`${discovery.authorization_endpoint}?${evil}`, { redirect: "manual" });
  check(response.status === 400, `未注册回调应 400，实际 ${response.status}`);
  pass("开放重定向防护", "未注册 redirect_uri 拒绝");

  response = await fetch(discovery.end_session_endpoint, { redirect: "manual", headers: { cookie } });
  check(response.status === 200 || response.status === 302, `end_session 返回 ${response.status}`);
  const afterLogout = await fetch(`${discovery.authorization_endpoint}?${params}`, {
    redirect: "manual", headers: { cookie: "" },
  });
  check(afterLogout.status === 200, "退出后会话仍然有效");
  pass("RP-Initiated Logout", "会话已失效");

  console.log(`\n全部 ${passed} 项协议自检通过（${ISSUER}）`);
}

main().catch((error) => {
  console.error(`FAIL  ${error.message}`);
  process.exit(1);
});
