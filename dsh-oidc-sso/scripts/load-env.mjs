// 从项目根 .env 载入本地凭据（.env 被 .gitignore 忽略，不入库）。
// 已有环境变量优先，.env 不覆盖；文件不存在时静默跳过，保持原有「由环境变量注入」的行为。
// 约定：KEY=VALUE，值不加引号、不含空格；# 开头为注释。
import { readFileSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";

// scripts/ 位于 dsh-oidc-sso/，项目根是上两级
const root = resolve(dirname(fileURLToPath(import.meta.url)), "..", "..");

try {
  for (const line of readFileSync(resolve(root, ".env"), "utf8").split(/\r?\n/)) {
    const trimmed = line.trim();
    if (!trimmed || trimmed.startsWith("#")) continue;
    const eq = trimmed.indexOf("=");
    if (eq < 1) continue;
    const key = trimmed.slice(0, eq).trim();
    const raw = trimmed.slice(eq + 1).trim();
    if (!/^[A-Za-z_][A-Za-z0-9_]*$/.test(key)) continue;
    if (process.env[key] !== undefined) continue;
    process.env[key] = raw.replace(/^['"]|['"]$/g, "");
  }
} catch {
  // .env 不存在或不可读：不改变原有环境变量注入方式
}
