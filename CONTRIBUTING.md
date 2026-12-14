# 贡献指南

感谢你参与 dsh-manager！本项目是前后端分离的客户端状态管控系统，欢迎 Issue、Pull Request 与文档改进。参与本项目即表示你同意遵守[行为准则](CODE_OF_CONDUCT.md)。

## 开发环境

- JDK 17、Maven 3.8+
- Node.js 18+ 与 pnpm（前端）
- Docker / Docker Compose（MySQL、Redis、Centrifugo）
- 建议使用 IntelliJ IDEA（后端）与 VS Code（前端）

### 1. 准备凭据与基础服务

```bash
cp .env.example .env
# 按 README「本地配置与凭据」填写 DSH_DB_PASSWORD / DSH_REDIS_PASSWORD /
# DSH_OIDC_BOOTSTRAP_PASSWORD / DSH_CENTRIFUGO_HMAC_SECRET / DSH_CENTRIFUGO_API_KEY
docker compose up -d
```

### 2. 启动后端

```bash
cd dsh-manager-backend
mvn spring-boot:run
```

数据库初始化、OIDC IdP（`dsh-oidc-sso`）与 profile 说明见后端 README 与 `external_docs/`。

### 3. 启动前端

```bash
cd dsh-manager-frontend
pnpm install
pnpm dev
```

前端接口地址、代理与构建配置见前端 README 与 `requirements/`。

## 测试

```bash
# 后端单元测试
cd dsh-manager-backend && mvn test

# 后端集成测试（使用独立库 testdb_it，不会清空开发库 testdb）
mvn -Pit test

# 前端类型检查、单测与构建
cd dsh-manager-frontend
pnpm typecheck
pnpm test
pnpm build
```

提交前请确保相关测试与构建通过；新增功能请补充对应的后端测试或前端组件测试。

## 提交与 Pull Request

1. Fork 仓库并从最新 `main` 切出分支，例如 `feat/xxx`、`fix/xxx`、`docs/xxx`。
2. 提交信息建议使用 Conventional Commits（`feat:`、`fix:`、`docs:`、`test:`、`refactor:`、`chore:` 等）。
3. 不要提交 `.env`、`application-local.yml` 中的真实密码、`runtime/centrifugo/config.json`、`target/`、`node_modules/`、`dist/` 等构建产物或本地数据卷。
4. PR 描述请说明：改动目的、实现方式、测试方式、是否涉及数据库变更 / 配置项 / 接口契约变更；若有界面变化请附截图。
5. 涉及 API 契约、数据库表结构或部署方式变化时，请同步更新 `external_docs/`、`requirements/` 与根 README。

## 文档语言

文档同时维护中文（默认）与英文（`*.en.md` / `docs/*.md`）。修改面向用户的说明时，请尽量同时更新两种语言；代码注释以清晰准确为先。

## 安全问题

请不要在公开 Issue 中披露安全漏洞，按[安全策略](SECURITY.md)私下报告。

## 第三方服务

Centrifugo、Langfuse、MySQL、Redis 等外部服务的版本、下载、离线部署与许可证边界见[外部服务文档](docs/EXTERNAL_SERVICES.zh-CN.md)。
