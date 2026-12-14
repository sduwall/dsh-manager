# 外部服务下载与使用说明

[English](EXTERNAL_SERVICES.md) · 简体中文

dsh-manager 的部分能力依赖第三方服务。本文说明这些服务的**用途、版本、下载方式、离线部署与许可证边界**。

> 这些服务**不随 dsh-manager 源码或安装包分发**：dsh-manager 通过 Docker Compose 引用官方镜像，或由用户自行部署。桌面端（Wall Harness Desk）同样不内置、不下载它们。

## 总览

| 服务 | 用途 | 是否由本仓库编排 | 许可证 |
| --- | --- | --- | --- |
| MySQL 5.7.28 | 业务数据存储 | 是（`docker-compose.yml`） | GPL-2.0（MySQL 社区版） |
| Redis 7 | 在线状态缓存 / 可选加速 | 是（`docker-compose.yml`） | RSAL / SSPL（Redis 7 起）；本项目仅通过官方镜像使用 |
| Centrifugo v6.10.3 | 实时推送（目录变更、通知、在线状态） | 是（`docker-compose.yml`） | Apache-2.0 |
| Langfuse（可选） | AI 会话可观测（OpenTelemetry trace） | **否**，由用户自行部署或使用 Langfuse Cloud | 核心 MIT；`ee/` 等目录为商业许可 |

> 许可证以各组件官方仓库与镜像内随附的 LICENSE 为准；上表仅为概览。

## Centrifugo（实时推送）

### 用途

桌面客户端通过 dsh-manager 签发的短期 token 连接 Centrifugo WebSocket，订阅能力目录变更、通知等频道；连接不可用时客户端会退化为定时拉取，因此 Centrifugo 不是唯一数据通道，但要获得实时体验需要运行它。

### 版本与下载

- 镜像：`centrifugo/centrifugo:v6.10.3`（与 `docker-compose.yml` 锁定版本一致）
- 上游：<https://github.com/centrifugal/centrifugo>
- 许可证：Apache License 2.0

有外网的机器上，`docker compose up -d` 会自动拉取；也可手动拉取：

```bash
docker pull centrifugo/centrifugo:v6.10.3
```

### 配置与凭据

Centrifugo 的运行配置由 dsh-manager 后端生成，写入：

```text
dsh-manager-backend/runtime/centrifugo/config.json
```

该目录以 bind mount 方式挂到容器 `/centrifugo/cfg`，容器以 `--watch-config-file` 运行，后端轮换密钥后会热加载。首次启动若配置文件不存在，compose 会用以下两个环境变量作为冷启动种子生成配置（见根目录 `.env.example`）：

| 变量 | 用途 |
| --- | --- |
| `DSH_CENTRIFUGO_HMAC_SECRET` | 客户端连接 token 的 HMAC 密钥种子 |
| `DSH_CENTRIFUGO_API_KEY` | 后端调用 Centrifugo HTTP API 的密钥种子 |

> 这两个值仅用于首次生成；运行期真实密钥保存在 `config.json` 中并由后端原地覆写。请使用足够随机的长字符串（例如 `openssl rand -hex 32`），不要提交到仓库。

### 启动与验证

```bash
docker compose up -d centrifugo
docker compose ps
docker logs centrifugo6
```

Centrifugo 默认监听 `8000` 端口（compose 已映射到宿主机）。可访问 `http://localhost:8000/health` 确认进程存活；客户端是否成功订阅可在桌面端日志与后端日志中查看。

### 离线 / 内网环境

在有外网的机器上导出镜像：

```bash
docker pull centrifugo/centrifugo:v6.10.3
docker save -o centrifugo-v6.10.3.tar centrifugo/centrifugo:v6.10.3
```

拷贝到内网机器后导入：

```bash
docker load -i centrifugo-v6.10.3.tar
docker compose up -d centrifugo
```

MySQL、Redis 镜像可用同样的 `docker pull` / `docker save` / `docker load` 方式离线搬运。

### 许可证与修改声明

本项目**未修改 Centrifugo 源码**，仅使用官方镜像并通过挂载的 `config.json` 配置。若你修改了 Centrifugo 并对外分发其镜像或源码（例如推送到公开镜像仓库、随安装包提供），按 Apache-2.0 要求需要：

1. 保留原始版权、LICENSE 与 NOTICE 文件；
2. 在被修改的文件上标注变更；
3. 若分发源码，随附对应许可证文本。

Apache-2.0 属于宽松许可，**不强制公开你自己的修改源码**；但分发行为本身仍需履行上述归属与声明义务。

## Langfuse（可选的 AI 可观测）

### 用途

桌面端的“设置 → 可观测”页面通过 `@sduwall/dsh-langfuse` 插件，把 dsh 会话以 OpenTelemetry trace 上报到 Langfuse。该能力是**可选**的：不安装插件、不配置地址时不影响核心功能。

### 两种使用方式

1. **Langfuse Cloud（最简单）**：在 Langfuse 官网注册后，把项目的 Public Key / Secret Key 填入桌面端“可观测”设置，服务地址留空即可。数据发送到 Langfuse 官方云，请注意输入内容可能包含 system prompt、工具定义与用户输入（默认不上报输入内容，需手动开启）。
2. **自行部署（数据留在内网）**：按 Langfuse 官方文档使用其 Docker Compose 部署（依赖 PostgreSQL、ClickHouse、Redis、对象存储等）：
   - 自托管文档：<https://langfuse.com/self-hosting>
   - 上游仓库：<https://github.com/langfuse/langfuse>
   - Compose 使用的官方镜像：`docker.langfuse.com/langfuse/langfuse`、`docker.langfuse.com/langfuse/langfuse-worker`（启用 AI 网关时还有 `langfuse/ai-gateway`），版本由 `LANGFUSE_IMAGE_TAG` 控制（默认 `4`）。

   部署完成后，在桌面端填写自建实例地址（例如 `http://localhost:3000`）与密钥。

> dsh-manager 的 `docker-compose.yml` **不包含 Langfuse 服务**，也不负责其安装、升级或备份；请按官方文档独立运维。

### 许可证边界（重要）

Langfuse 采用多许可结构：

- 核心代码（`ee/`、`web/src/ee/`、`worker/src/ee/`、`packages/shared/src/server/ee/` 之外的部分）为 **MIT Expat** 许可，版权归 ClickHouse, Inc.；
- 上述 `ee/` 等目录属于**商业许可**（见 Langfuse 仓库内 `ee/LICENSE`），企业级功能需要有效的商业授权。

因此：

- 仅使用官方镜像 / Langfuse Cloud、不修改、不再分发时，按其官方条款使用即可；
- 没有企业 license key 时，EE 模块不会运行。根据 Langfuse 官方 FAQ，仅自托管 OSS 镜像且不提供 key 时不会执行 EE 功能；除非主动修改或绕过 license 校验，否则不存在“误用商业功能”的风险；
- 本项目仅通过 `.env` 等外部配置使用官方镜像，不自行构建、修改或分发 Langfuse 源码与镜像。维护者本地的 Compose 覆盖文件（例如镜像加速、端口调整）仅用于开发环境，**不**随本开源项目发布，也不是部署的必要条件；使用 Langfuse 官方 Compose 即可；
- **不要**公开分发包含 `ee/` 目录的 Langfuse 源码快照或自建镜像。维护者自身的 Langfuse 源码 fork（含 EE 目录）仅用于本地调试，应放在**私有仓库**，不得随 dsh-manager 开源；
- 若你需要修改 Langfuse 并对外分发，或启用 EE 商业功能，请先确认相应授权，并保留 MIT 部分的版权与许可声明。

## 其他基础镜像

`docker-compose.yml` 还使用：

- `mysql:5.7.28`（数据持久化到 `mysql_data` 卷；从 MySQL 8.0 降级到 5.7 需清空数据卷，详见 compose 内注释）；
- `redis:7-alpine`（密码由 `DSH_REDIS_PASSWORD` 注入，数据持久化到 `redis_data` 卷）。

两者均为官方镜像，离线搬运方式同上。生产环境请按各自官方文档进行备份、升级与安全加固。

## 合规小结

- 引用官方镜像 + 外部配置、不修改源码、不随产品分发二进制，是义务最轻的集成方式；本项目对 Centrifugo 即采用此方式。
- “不作为自研开源”不等于可以删除第三方版权声明：请在分发物中保留各组件的 LICENSE / NOTICE 与本说明。
- 一旦你**修改并对外分发**（公开镜像、安装包内置、公开源码仓），或使用了 Langfuse EE 等商业组件，需要重新评估对应许可证与授权。
