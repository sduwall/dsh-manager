# 客户端管控台（dsh-manager）

前后端分离的客户端状态管控系统：客户端（桌面端）在会话生命周期内上报登录/心跳/关闭状态，管控台 Web 提供实时在线监控、会话明细、版本分布统计、异常追踪、模型管理能力。

- 后端：Spring Boot 3（JDK 17）＋ MySQL（分区）＋ Redis（可选加速）
- 前端：Vue 3 + TypeScript + Element Plus + Vite

## 功能总览

| 模块 | 能力 |
| --- | --- |
| 状态上报 | LOGIN / HEARTBEAT / CLOSE 三段式统一接口 |
| 数据存储 | 会话汇总表（upsert）＋ 明细日志表（按月 RANGE 分区） |
| 服务端兜底 | 心跳超时自动置 TIMEOUT、明细分区预建/清理（ShedLock 单实例锁） |
| Redis 加速（可选） | 在线会话缓存与在线 ZSet；关闭或故障均降级 DB，DB 为唯一真实源 |
| 查询接口 | 在线列表/概览、会话详情/上报时序、版本分布统计、异常会话列表、模型管理 |
| 管控台 Web | 实时在线监控、会话明细、版本分布统计、异常追踪、模型管理 |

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

## 本地配置与凭据（换环境必读）

**仓库零明文凭据**：`application-local.yml`、`application-it.yml`、`application-verify.yml`、`docker-compose.yml` 以及全部文档中的口令/密钥都改为环境变量占位符。配置本体（数据源地址、Redis、上报参数、OIDC、限流、埋点等）全部入库，换环境 clone 后不会丢；凭据放本机 `.env`（不入库）或系统环境变量，按新环境重设一次即可。

**方式一（推荐）：项目根 `.env`** —— 已被 `.gitignore` 忽略，不入库。clone 后只需做一次：

```bash
cp .env.example .env
# 编辑 .env，按本机情况填写三个值（KEY=VALUE，值不加引号、不含空格）
```

之后 `docker compose`、后端、IdP、`verify_local.sh` 与两个 OIDC 自检脚本会自动读取，**不需要再设置任何环境变量**。已在系统环境变量中注入的值优先，临时换口令直接 `export` 覆盖即可；换机器 / 换开发者只需改自己本机这份 `.env`，其余入库配置不用动。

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
