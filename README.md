# 客户端管控台（dsh-manager）

[English](README.en.md) · 简体中文

[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

前后端分离的客户端状态管控系统：客户端（桌面端）在会话生命周期内上报登录/心跳/关闭状态，管控台 Web 提供实时在线监控、会话明细、版本分布统计、异常追踪、模型管理能力。

- 后端：Spring Boot 3（JDK 17）＋ MySQL（分区）＋ Redis（可选加速）
- 前端：Vue 3 + TypeScript + Element Plus + Vite

代码在 GitHub 与 Gitee 双平台等权维护：[GitHub](https://github.com/sduwall/dsh-manager) · [Gitee](https://gitee.com/sduwall/dsh-manager)。外部服务（Centrifugo、Langfuse、MySQL、Redis）的下载、离线部署与许可证说明见 [外部服务文档](docs/EXTERNAL_SERVICES.zh-CN.md)。

## 功能总览

| 模块 | 能力 |
| --- | --- |
| 状态上报 | LOGIN / HEARTBEAT / CLOSE 三段式统一接口 |
| 数据存储 | 会话汇总表（upsert）＋ 明细日志表（按月 RANGE 分区） |
| 服务端兜底 | 心跳超时自动置 TIMEOUT、明细分区预建/清理（ShedLock 单实例锁） |
| Redis 加速（可选） | 在线会话缓存与在线 ZSet；关闭或故障均降级 DB，DB 为唯一真实源 |
| 查询接口 | 在线列表/概览、会话详情/上报时序、版本分布统计、异常会话列表、模型管理 |
| 管控台 Web | 实时在线监控、会话明细、版本分布统计、异常追踪、模型管理 |

## 插件 / 技能下线通知

管控端把插件/技能目录项下架（`PUT /api/v1/plugin/info` 的 `status=0`）或删除后，会通过内置的
[Centrifugo](https://github.com/centrifugal/centrifugo) 中间通道向在线桌面客户端发布 `OFFLINE` 事件；客户端收到后立即重新拉取
`/api/v1/capability/catalog/list`。离线客户端由「启动拉取 + 每 5 分钟定时拉取」兜底，最终一致。

- 部署：在根 `.env` 配置 `DSH_CENTRIFUGO_HMAC_SECRET` / `DSH_CENTRIFUGO_API_KEY`（仅作冷启动种子），
  然后 `docker compose up -d` 会一并启动 `centrifugo:8000`（以 `--watch-config-file` 运行）。凭据缺失时
  后端自动 no-op，不影响上下架本身，客户端仅退化为定时兜底。
- 客户端凭证：`GET /api/v1/capability/push/token`（OIDC Bearer），返回短期 HS256 token 与订阅频道；
  该路径落在桌面端已有 `/api/v1/capability` 白名单内，无需新增 Rust 命令。
- 事件体：`{eventType, capCode, capType, version, status, eventTime}`，只带变更标识，客户端自行拉全量目录。
  发布失败只记 WARN，管理操作不回滚。

### 密钥轮换（不重启生效）

两个凭据的权威值在管控台「通用配置 → 实时推送」块，启动时从 `.env` 种子补齐；接口一律返回掩码，
不回传明文：

| 配置项 | 作用 | 轮换方式 |
| --- | --- | --- |
| `centrifugoApiKey` | 服务端 `POST /api/publish` 的 `X-API-Key` | 改值即生效：后端立即用它发布，并重写配置文件；Centrifugo watch 到变化后进程内重建，在线连接短断自动重连。 |
| `centrifugoHmacSecret` | 签发客户端连接 JWT | 改值后自动把旧值写入 `centrifugoHmacPreviousSecret` 并给 24h 重叠期，旧 token 期间仍可重连，到期前客户端已续签新 token。 |
| `centrifugoHmacPreviousSecret` / `centrifugoHmacPreviousValidUntil` | 旧密钥与失效时间（Unix 秒） | 一般留空由系统自动管理；需要强制缩短重叠期时才手工填。 |

流程：管控台保存 → `tbl_dict` 版本 +1 → 本节点立即生效、其它节点经 Redis 广播 / 15s 探测收敛 →
`CentrifugoConfigWriter` 每 5s 原地覆写 `dsh-manager-backend/runtime/centrifugo/config.json`（含 previous key）
→ Centrifugo 在 250ms 内感知并在**同一进程内**重建，无需 `docker restart`。HMAC 用 `hmac_previous_secret_key`
保证轮换窗口内旧 token 不被踢下线。若把密钥改回空值，则回退到 `.env` 种子。

> 注意：`config.json` 含明文密钥，已被 `.gitignore` 忽略；compose 挂载其所在目录，容器首次启动时若文件不存在
> 会用 `.env` 种子生成初始值。密钥长度至少 16 字符，建议 `openssl rand -hex 32`。

## 子模块

| 子模块 | 说明 | 文档 |
| --- | --- | --- |
| [`dsh-manager-backend`](dsh-manager-backend/) | Spring Boot 后端：上报接口、查询统计接口、定时任务 | [后端 README](dsh-manager-backend/README.md)、[`external_docs/`](dsh-manager-backend/external_docs/) |
| [`dsh-manager-frontend`](dsh-manager-frontend/) | Vue 3 管控台 Web | [前端 README](dsh-manager-frontend/README.md)、[`requirements/`](dsh-manager-frontend/requirements/) |

> 客户端接入指南、接口契约、配置说明、部署与测试命令均在各子模块 README 与其文档目录内（后端为 `external_docs/`，前端为 `requirements/`），子模块可独立交付。

## 本地依赖环境

见 [`docker-compose.yml`](docker-compose.yml)，提供 MySQL 5.7.28 + Redis 7（本地默认库 `testdb`）。**起库前必须先注入下方两个凭据变量**，compose 用 `${VAR:?}` 强制校验，未设置会直接报错终止，不会以空密码启动：

```bash
docker compose up -d
```

随后按 [后端 README](dsh-manager-backend/README.md) 初始化数据库并启动后端，按 [前端 README](dsh-manager-frontend/README.md) 启动管控台，另需启动 [`dsh-oidc-sso`](dsh-oidc-sso/) 提供单点登录。

> 集成测试（`mvn -Pit test`）使用独立库 `testdb_it`，不碰开发库 `testdb` —— 避免测试脚本重建表时清掉本地真实数据。建库方式见 [后端 README](dsh-manager-backend/README.md#4-测试)。

## 本地配置与凭据（换环境必读）

**仓库零明文凭据**：`application-local.yml`、`application-it.yml`、`application-verify.yml`、`docker-compose.yml` 以及全部文档中的口令/密钥都改为环境变量占位符。配置本体（数据源地址、Redis、上报参数、OIDC、限流、埋点等）全部入库，换环境 clone 后不会丢；凭据放本机 `.env`（不入库）或系统环境变量，按新环境重设一次即可。

**方式一（推荐）：项目根 `.env`** —— 已被 `.gitignore` 忽略，不入库。clone 后只需做一次：

```bash
cp .env.example .env
# 编辑 .env，按本机情况填写三个值（KEY=VALUE，值不加引号、不含空格）
```

之后 `docker compose`、后端、IdP、`verify_local.sh` 与两个 OIDC 自检脚本会自动读取，**不需要再设置任何环境变量**。已在系统环境变量中注入的值优先，临时换口令直接 `export` 覆盖即可；换机器 / 换开发者只需改自己本机这份 `.env`，其余入库配置不用动。

> ⚠️ **`.env` 不随代码分发，每个环境都要自己建、自己填**：clone 到新机器、换开发者、CI/生产环境都必须重新 `cp .env.example .env` 并填入本机的真实值——入库的只有模板 `.env.example`，数据库数据文件同样不入库。不要因为「数据库里已经有 admin 账号」就以为不用配 `DSH_OIDC_BOOTSTRAP_PASSWORD`：IdP 首次播种账号时用的是它的**明文**，库里只存不可逆的 PBKDF2 hash，无法反推；OIDC 自检和推送链路验证脚本需要明文口令登录换 token，所以本机 `.env` 里这个值**必须与库里 admin 的口令一致**，否则登录与验证会失败。首次建号之后改 `.env` 不会覆盖库里已有口令，改口令需直接改库。

**方式二：系统环境变量**（不想放文件时用）—— Windows 用 `setx` 永久生效（设置后需重开终端），Linux/macOS 写 `~/.profile`；也可在 IDE 运行配置里设置，或用 `-Dxxx=...` 覆盖。

| 变量 | 用途 | 使用者 |
| --- | --- | --- |
| `DSH_DB_PASSWORD` | MySQL 密码 | compose、后端（local/it/verify）、IdP、文档示例命令 |
| `DSH_REDIS_PASSWORD` | Redis 密码 | compose、后端（local/it） |
| `DSH_OIDC_BOOTSTRAP_PASSWORD` | IdP 初始 admin 口令 | IdP、`scripts/oidc-selfcheck.mjs`、`scripts/oidc-resource-e2e.mjs` |
| `DSH_ACCESS_TOKEN` | OIDC access_token | `dsh-manager-backend/verify_local.sh` 冒烟验证 |

```bash
# Windows（设置后需重开终端）
setx DSH_DB_PASSWORD "<本机 MySQL 密码>"
setx DSH_REDIS_PASSWORD "<本机 Redis 密码>"
setx DSH_OIDC_BOOTSTRAP_PASSWORD "<初始 admin 口令>"

# Linux / macOS
export DSH_DB_PASSWORD=... DSH_REDIS_PASSWORD=... DSH_OIDC_BOOTSTRAP_PASSWORD=...
```

所有 profile（local / it / verify）都连本机库，`DSH_DB_PASSWORD` / `DSH_REDIS_PASSWORD` 设为本机 Docker 的密码即可；仓库不再保留 dev / prod 环境，也没有环境专用的第三方密钥变量。

> - IdP 的初始账号只在首次启动时创建（`INSERT IGNORE`，不会覆盖已有账号），改口令需直接改库。
> - 自检脚本会自动载入项目根 `.env`，也读 `OIDC_PASSWORD` 或 `DSH_OIDC_BOOTSTRAP_PASSWORD` 环境变量；替换成 Keycloak / dex 后把 `OIDC_ISSUER` / `OIDC_CLIENT_ID` / `OIDC_PASSWORD` 指过去即可。
> - 历史归档文档（`external_docs/`、`requirements/` 下带「归档说明」的文件）描述已下线的静态 token 登录，其中 token / 口令字面量均为占位符，请勿当作可用凭据。

## 贡献与许可

欢迎通过 Issue 与 Pull Request 参与贡献，提交前请阅读[贡献指南](CONTRIBUTING.md)。本项目基于 [MIT 许可证](LICENSE)发布。Centrifugo、Langfuse、MySQL、Redis 等第三方服务的归属、版本与分发边界见[外部服务文档](docs/EXTERNAL_SERVICES.zh-CN.md)。安全漏洞请按[安全策略](SECURITY.md)私下报告，不要公开披露。

## 致谢

本项目在开发过程中参考了 [misswell/deepseek-harness-desk](https://github.com/misswell/deepseek-harness-desk)（MIT）的客户端对接设计；dsh-manager 服务端代码为独立实现。
