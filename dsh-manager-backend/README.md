# dsh-manager-backend

客户端管控端**后端服务**：接收客户端（桌面端）状态上报（LOGIN/HEARTBEAT/CLOSE），提供实时在线监控、会话明细、版本分布统计、异常追踪、模型管理等查询接口，并内置心跳超时兜底与分区维护定时任务。

本 README 覆盖后端完整说明（环境、建库、配置、接口协议）；需求/计划/任务/接口契约见本模块 [`external_docs/requirements/`](external_docs/requirements/)。

## 技术栈

| 类别 | 选型 |
| --- | --- |
| 运行环境 | JDK 17 |
| 框架 | Spring Boot 3.2（Web / Validation / Data Redis） |
| ORM | MyBatis-Plus |
| 数据库 | MySQL 8（InnoDB / utf8mb4，按月 RANGE 分区） |
| 缓存（可选） | Redis（Lettuce + commons-pool2），`redis.enabled` 开关，故障/关闭降级 DB |
| 定时任务 | Spring `@Scheduled` + ShedLock（单实例锁） |
| 测试 | JUnit 5 + Mockito、MockMvc 集成测试 |

## 快速开始

### 1. 依赖环境

需要 MySQL 8，Redis 可选。本地可用仓库根目录的 `docker-compose.yml` 一键起 MySQL 8 + Redis 7（凭据由项目根 `.env` 自动提供，也可用 `DSH_DB_PASSWORD` 等环境变量覆盖，库 `testdb`）：

```bash
docker compose up -d
```

### 2. 初始化数据库

表名统一带 `tbl_` 前缀。开发期执行 `src/main/resources/db/` 下三个 DDL 脚本（建表 + 初始分区 `p_202608`/`p_202609`/`p_max`），生产上线可用整合脚本 [`external_docs/sql/20260820/tables.sql`](external_docs/sql/20260820/tables.sql)。

```bash
docker cp src/main/resources/db/V1__create_client_session_report.sql mysql8:/tmp/V1.sql
docker cp src/main/resources/db/V2__create_client_session_report_log.sql mysql8:/tmp/V2.sql
docker cp src/main/resources/db/V3__create_model_info.sql mysql8:/tmp/V3.sql
docker exec -e MYSQL_PWD="$DSH_DB_PASSWORD" mysql8 sh -c "mysql -uroot --default-character-set=utf8mb4 testdb < /tmp/V1.sql && mysql -uroot --default-character-set=utf8mb4 testdb < /tmp/V2.sql && mysql -uroot --default-character-set=utf8mb4 testdb < /tmp/V3.sql"
```

### 3. 启动（端口 8080）

```bash
mvn spring-boot:run   # 默认 spring.profiles.active=local，连本机 MySQL(testdb) + Redis
```

> 配置拆分：`application.yml` 仅公共配置；数据源/Redis/业务参数/鉴权统一放已入库的 `application-local.yml`（凭据由项目根 `.env` 或环境变量注入）。集成测试用 `src/test/resources/application-it.yml`，本地联调自动建表用 `application-verify.yml`，三者都连本机库；仓库不再提供 dev / prod 环境配置。

### 4. 测试

```bash
mvn test          # 单元测试（无需外部依赖）
mvn -Pit test     # 集成测试（需 MySQL + Redis，配置见 src/test/resources/application-it.yml）
```

## 鉴权（OIDC 单点登录）

后端作为 OIDC **资源服务**：受保护接口须带 `Authorization: Bearer <access_token>`，服务端用 IdP 的 JWKS 本地验签（校验 `iss` / `aud` / `exp` / 签名），不信任任何静态共享 token。`apiKey` 仅作客户端上报信息字段（落库审计/追溯），**不参与鉴权**。

- access_token 由管控台 SPA 或桌面端走标准 OIDC PKCE 流程从 `dsh-oidc-sso`（或任意兼容 IdP）换取，后端不提供登录接口。
- 无令牌 / 令牌无效返回业务码 `40101`（HTTP 200），响应头带 `WWW-Authenticate: Bearer`。
- 用户身份取 JWT 的 `sub`，上传/下载记录等审计字段写入真实用户；限流键同样按 `sub`。
- 本地联调取令牌：见 `dsh-oidc-sso/scripts/oidc-resource-e2e.mjs`，口令走 `OIDC_PASSWORD` / `DSH_OIDC_BOOTSTRAP_PASSWORD` 环境变量。

> 历史说明：早期版本的「静态共享 Token + `/api/v1/auth/login` 密码登录」已整体下线，相关配置类与接口均已删除。`external_docs/` 下的历史设计/测试文档有归档标注，请勿照抄其中的鉴权示例。

## 客户端状态上报接口

```
POST /api/v1/client/session/report
Content-Type: application/json
Authorization: Bearer <共享token>
```

统一返回：`{"code":0,"message":"success","data":null}`（非 0 为失败）。

### 三种上报类型

| 类型 | 时机 | 必填差异 |
| --- | --- | --- |
| `LOGIN` | 客户端登录 | 必填 `userIp`（IPv4/IPv6）、`clientVersion` |
| `HEARTBEAT` | 周期心跳（默认 5 分钟） | 必填 `clientVersion`；`userIp` 变化时携带刷新 |
| `CLOSE` | 正常关闭 | 必填 `closeTime`；`exceptionInfo` 可选（≤8KB，超出截断） |

**公共必填**：`reportType`、`clientId`（合法 MAC 地址）、`loginTime`、`reportTime`；同一会话三种上报必须传**相同** `loginTime`。

> `clientId` 为客户端硬件 MAC 地址（如 `AA:BB:CC:DD:EE:FF` / `AA-BB-CC-DD-EE-FF` / `AABBCCDDEEFF`），保证硬件 ID 唯一，格式非法返回 40001。
> `apiKey` 为**可选**上报字段，不同客户端可上报各自不同的值，不传也能正常上报。
> `userId` / `userName` / `department` / `tenantId` 均为可选字段。
> `onlineDuration` 为**可选**：默认服务端计算（`client.report.online-duration-source=SERVER`），客户端可不传，传了也被忽略；仅当配置为 `CLIENT` 时才采用上报值。携带时必须 ≥ 0，否则返回 40001。
> 时间字段（`loginTime` / `closeTime` / `reportTime`）同时接受 `2026-08-20 09:00:00` 与 ISO `2026-08-20T09:00:00`，秒后小数（`.SSS` / `.SSSSSS`）可选；查询接口的 `startTime` / `endTime` 与路径参数 `loginTime` 同样兼容。响应输出统一为 `yyyy-MM-dd HH:mm:ss`。

### 请求示例

```json
// LOGIN
{"reportType":"LOGIN","clientId":"AA-BB-CC-DD-EE-01","apiKey":"ak-demo-client-001","userId":"u-100","userName":"张三","department":"研发部","tenantId":"t-1","userIp":"192.168.1.10","clientVersion":"1.2.0","loginTime":"2026-08-20 09:00:00","reportTime":"2026-08-20 09:00:00"}

// HEARTBEAT
{"reportType":"HEARTBEAT","clientId":"AA-BB-CC-DD-EE-01","apiKey":"ak-demo-client-001","clientVersion":"1.2.0","loginTime":"2026-08-20 09:00:00","reportTime":"2026-08-20 09:05:00"}

// CLOSE
{"reportType":"CLOSE","clientId":"AA-BB-CC-DD-EE-01","apiKey":"ak-demo-client-001","clientVersion":"1.2.0","loginTime":"2026-08-20 09:00:00","closeTime":"2026-08-20 09:10:00","reportTime":"2026-08-20 09:10:00","exceptionInfo":"可选异常信息"}
```

> 上例均未传 `onlineDuration`（SERVER 模式下服务端按 `loginTime` 计算）。旧客户端继续传 `"onlineDuration":300` 也能正常接收。

### 错误码

| code | 含义 | 场景 |
| --- | --- | --- |
| 0 | success | 成功 |
| 40001 | 参数校验失败 | 必填缺失/IP 非法/携带的 onlineDuration 为负/时间格式错误 |
| 40101 | 鉴权失败 | Token 缺失或无效 |
| 40401 | 会话不存在 | HEARTBEAT/CLOSE 找不到会话且未启用补建 |
| 50001 | 服务内部错误 | 数据库异常等 |

### 客户端接入要点

- 崩溃/断电场景无需客户端处理：服务端心跳超时（默认 15 分钟）自动兜底置 `TIMEOUT`
- 心跳间隔与超时阈值由后端配置（`client.report.heartbeat-interval` / `timeout-threshold`），客户端按约定频率上报即可
- IP 变化：心跳上报携带新 `userIp`，服务端自动刷新会话 IP（IP 漂移追踪）
- **在线时长无需客户端维护**：服务端按 `loginTime` 与本次上报时间自动计算（LOGIN/HEARTBEAT 取 `reportTime`，CLOSE 取 `closeTime`，超时兜底取 `lastHeartbeatTime`）

## 查询/统计接口

所有查询挂 `/api/v1/client/**`，复用共享 Token 鉴权；分页参数 `page`（默认 1）/`size`（默认 20，上限 100）。

| 接口 | 说明 |
| --- | --- |
| `GET /api/v1/client/session/query/online` | 会话列表，`status` 可选（ONLINE/CLOSED/TIMEOUT/不传=全部），支持 clientId/apiKey/userId/userName/department/tenantId/clientVersion/userIp 多维筛选 + 分页 |
| `GET /api/v1/client/session/query/online/summary` | 在线总数 + 按租户/部门/版本聚合 |
| `GET /api/v1/client/session/query/{clientId}/{loginTime}` | 会话主表详情 |
| `GET /api/v1/client/session/query/{clientId}/{loginTime}/timeline` | 上报时序（LOGIN→HEARTBEAT…→CLOSE/TIMEOUT，按 server_time 升序） |
| `GET /api/v1/client/stats/version` | 版本分布统计（在线数/总数/占比，支持时间范围/租户/状态筛选） |
| `GET /api/v1/client/session/query/exceptions` | 异常会话列表（`status=TIMEOUT` 或 `exception_info` 有值；NULL 与空字符串均不计入） |
| `POST /api/v1/client/model/list` | 模型列表，`displayModelId`/`realModelId` 模糊筛选，`paged=false` 返回全量（服务端硬上限 500 条） |
| `POST /api/v1/client/model/detail/{id}` | 模型详情 |
| `POST /api/v1/client/model/create` | 新增模型 |
| `POST /api/v1/client/model/update/{id}` | 更新模型 |
| `POST /api/v1/client/model/delete/{id}` | 删除模型（逻辑删除） |

完整契约（请求/响应字段、示例、错误码）见 [`external_docs/requirements/20260820_api.md`](external_docs/requirements/20260820_api.md)。

## 关键配置

| 配置 | 默认 | 说明 |
| --- | --- | --- |
| `client.report.heartbeat-interval` | 5m | 客户端心跳间隔 |
| `client.report.timeout-threshold` | 15m | 在线超时判定阈值 |
| `client.report.log-retention-months` | 3 | 明细日志保留月数（分区清理依据） |
| `client.report.dual-write-mode` | SYNC | 双写模式：SYNC 同事务 / ASYNC 异步批量 |
| `client.report.heartbeat-detail-mode` | FULL | 心跳明细：FULL 全量 / SAMPLED 采样（`heartbeat-sample-rate` 默认 1/3） |
| `client.report.tolerant-heartbeat-before-login` | true | 心跳早于登录补建容错 |
| `client.report.online-duration-source` | SERVER | 在线时长来源：SERVER 服务端按 loginTime 计算 / CLIENT 沿用客户端上报值（兼容旧客户端） |
| `security.oidc.issuer` / `audience` / `jwks-uri` | 见 `application-local.yml` | OIDC 资源服务验签参数；凭据不落盘 |
| `redis.enabled` | true | Redis 加速层开关；false 或故障时全部降级 DB |

## 模块结构

```
src/main/java/com/dsh/manager/
├── controller/           # report 上报 / query 查询 / model 模型管理（鉴权由 OIDC 过滤器统一处理，无登录接口）
├── service/              # report 上报核心 / session 主表 / log 明细
│                         # query 查询 / auth 鉴权 / cache Redis 加速 / partition 分区
├── scheduler/            # 超时检测、分区维护（@Scheduled + ShedLock）
├── repository/           # MyBatis-Plus Mapper
├── domain/               # 实体、DTO、枚举、VO
├── common/               # 统一响应、工具（IP/MAC 校验、异常截断）
└── exception/            # 错误码、全局异常处理
```

## 关键设计

- **双表存储**：`tbl_client_session_report`（汇总 upsert，`client_id+login_time` 唯一）+ `tbl_client_session_report_log`（追加，按月 RANGE 分区）
- **三段式上报**：LOGIN / HEARTBEAT / CLOSE，服务端心跳超时（默认 15 分钟）兜底置 TIMEOUT
- **clientId = MAC 地址**：保证硬件 ID 唯一，格式非法返回 40001
- **异常口径**：写入侧 `NULLIF(exceptionInfo,'')` 规整为 NULL，查询侧 `exception_info IS NOT NULL AND exception_info <> ''`，空串不算异常
- **可配置**：心跳间隔、双写模式、心跳明细模式、补建容错、保留期、在线时长来源、Redis 开关，集中于 `application-local.yml`

## 文档

- [需求](external_docs/requirements/20260820_pm.md)
- [实施计划](external_docs/requirements/20260820_plan.md)
- [任务分解](external_docs/requirements/20260820_tasks.md)
- [查询/统计接口契约](external_docs/requirements/20260820_api.md)
- [反馈与版本发布接口契约](external_docs/requirements/20260901_settings_feedback_release.md)（前端交互见前端模块内同名文档）
- [生产上线建表脚本](external_docs/sql/20260820/tables.sql)
- [客户端埋点接入契约](external_docs/test/client_reference.md)
- [测试用例与联调命令](external_docs/test/testing.md)
