# 安全策略

## 报告漏洞

如果你发现安全漏洞，请**不要**在公开 Issue、讨论区或 PR 中披露。请通过 GitHub 私密安全公告私下报告：

<https://github.com/sduwall/dsh-manager/security/advisories/new>

报告时建议包含：影响版本、复现步骤、影响范围、可能的利用方式，以及你建议的修复方向。我们会在确认后尽快回复并协调修复与披露。

## 支持版本

当前以 `main` 分支与最新发布版本为主；0.x 阶段不保证长期维护旧版本。

## 凭据与密钥

- 仓库不包含真实密码、令牌或私钥；所有敏感值均通过环境变量或本地 `.env` 注入。
- 不要提交 `.env`、`application-local.yml` / `application-it.yml` / `application-verify.yml` 中的真实口令、`dsh-manager-backend/runtime/centrifugo/config.json`（含明文 HMAC/API 密钥）或数据库数据文件。
- 若发现密钥已进入提交历史或日志，请立即轮换（数据库密码、Redis 密码、OIDC 引导口令、Centrifugo HMAC/API 密钥、访问令牌等），仅删除当前文件不足以清除历史。
- 生产部署请使用强随机密钥、最小权限数据库账号、HTTPS 与网络隔离，并按官方文档加固 MySQL/Redis/Centrifugo。

## 第三方组件

Centrifugo、Langfuse、MySQL、Redis 等第三方服务的许可证与部署注意事项见[外部服务文档](docs/EXTERNAL_SERVICES.zh-CN.md)。Langfuse 的 EE 目录为商业许可，未经授权不得公开分发或启用其企业功能。
