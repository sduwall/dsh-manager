# dsh-manager-backend

客户端管控端**后端服务**：接收客户端（桌面端）状态上报（LOGIN/HEARTBEAT/CLOSE），提供实时在线监控、会话明细、版本分布统计、异常追踪、模型管理等查询接口，并内置心跳超时兜底与分区维护定时任务。

本 README 覆盖后端完整说明（环境、建库、配置、接口协议）；需求/计划/任务/接口契约见本模块 [`external_docs/requirements/`](external_docs/requirements/)。

## 技术栈

| 类别 | 选型 |
| --- | --- |
| 运行环境 | JDK 17 |
| 框架 | Spring Boot 3.4（Web / Validation / Data Redis） |
| ORM | MyBatis-Plus |
| 数据库 | MySQL 5.7（InnoDB / utf8mb4，按月 RANGE 分区） |
| 缓存（可选） | Redis（Lettuce + commons-pool2），`redis.enabled` 开关，故障/关闭降级 DB |
| 定时任务 | Spring `@Scheduled` + ShedLock（单实例锁） |
| 测试 | JUnit 5 + Mockito、MockMvc 集成测试 |

## 快速开始

### 1. 依赖环境

需要 MySQL 5.7，Redis 可选。本地可用仓库根目录的 `docker-compose.yml` 一键起 MySQL 5.7 + Redis 7（凭据由项目根 `.env` 自动提供，也可用 `DSH_DB_PASSWORD` 等环境变量覆盖，库 `testdb`）：

```bash
docker compose up -d
```

### 2. 初始化数据库

表名统一带 `tbl_` 前缀。仓库内 SQL 分三条轨道，用途与权威关系如下：

| 轨道 | 位置 | 用途 | 是否自动执行 |
| --- | --- | --- | --- |
| 全量基线 | `external_docs/sql/all_tables.sql` | 全新开发库的最终态结构 + 菜单/角色/权限种子，逐条拷贝执行即可建出完整库 | 否，手工导入 |
| 集成测试自举 | `external_docs/sql/it_bootstrap.sql` | 集成测试独立库 `testdb_it` 一次性建表，结构与开发库零差异 | 否，手工导入 |
| 历史增量归档 | `src/main/resources/db/V*.sql`、`external_docs/sql/YYYYMMDD/*.sql` | 版本演进过程中的 DDL/DML 留档，供老库升级回溯 | 否：`local` profile 显式 `spring.flyway.enabled: false`，不跑 Flyway 自动迁移 |

- 全新开发库推荐直接执行 `all_tables.sql`；老库升级再按编号顺序回放 `V*.sql` 或对应日期目录的手工脚本。
- 菜单、角色、权限种子的**唯一权威源**是 `dsh-oidc-sso/src/main/resources/db/schema.sql`；`all_tables.sql` 与 `it_bootstrap.sql` 中的菜单段由 `external_docs/sql/sync_menu_sql.py` 从该源抽取同步，请勿手工编辑基线里的菜单段——改菜单/角色请先改 IdP schema，再运行同步脚本。
- `application-verify.yml` 只是本地联调兜底 profile（重放 V12–V24 早期幂等增量），不作为初始化路径，也未纳入 V25+ 脚本。

```bash
docker exec -i mysql5 mysql -uroot -p"$DSH_DB_PASSWORD" --default-character-set=utf8mb4 testdb \
  < external_docs/sql/all_tables.sql
```

### 3. 启动（端口 8080）

```bash
mvn spring-boot:run   # 默认 spring.profiles.active=local，连本机 MySQL(testdb) + Redis
```

> 配置拆分：`application.yml` 仅公共配置；数据源/Redis/业务参数/鉴权统一放已入库的 `application-local.yml`（凭据由项目根 `.env` 或环境变量注入）。集成测试用 `src/test/resources/application-it.yml`（连独立库 `testdb_it`），本地联调自动建表用 `application-verify.yml`，三者都连本机 MySQL 实例；仓库不再提供 dev / prod 环境配置。

### 4. 测试

```bash
mvn test          # 单元测试（无需外部依赖）
mvn -Pit test     # 集成测试（需 MySQL + Redis，连接参数见 src/test/resources/application-it.yml）
```

> **集成测试不连任何固定外部库**：`application-it.yml` 的 MySQL/Redis 地址、端口、账号、密码都可被
> `DSH_DB_URL` / `DSH_DB_USERNAME` / `DSH_DB_PASSWORD` / `DSH_REDIS_HOST` / `DSH_REDIS_PORT` /
> `DSH_REDIS_PASSWORD` 覆盖，缺省指向本机临时库。本地用 `docker compose up -d` 起本机 MySQL 5.7 + Redis 7；
> GitHub Actions 的后端 job 则在 `mysql:5.7` + `redis:7-alpine` **service 临时容器**里自动建 `testdb_it`、
> 导入 `it_bootstrap.sql` 后跑 `-Pit`，流水线结束容器即销毁。仓库内不存放可外连的测试库地址或真实数据。

> **集成测试连独立库 `testdb_it`，与开发库 `testdb` 物理隔离。**
> 各 `*IT` 的 `@Sql` 直接引用 `db/V*.sql`，其中 `V5`/`V9` 等带 `DROP TABLE` 语义
> （重建表并让自增归 1）。若与开发库共库，跑一次 IT 会清空开发库的真实用户数据，
> 且主表自增归 1 而从表 `tbl_feedback_reply` 不重建、旧行留存，新反馈复用旧 ID 后
> 历史回复会错挂（曾表现为管控端「集成测试管理员」自动回复了真实用户反馈）。
>
> 首次使用需一次性建库（表结构与开发库零差异，取自 `mysqldump --no-data` 导出；脚本可重复执行）：
>
> ```bash
> docker exec -i mysql5 mysql --default-character-set=utf8mb4 -uroot -p"$DSH_DB_PASSWORD" \
>   < external_docs/sql/it_bootstrap.sql
> ```
>
> 若本机此前导入过旧版本、导入后仍缺列，先手动 `DROP DATABASE testdb_it;` 再执行上面命令，避免旧表残留未被覆盖。

## 鉴权（OIDC 单点登录）

后端作为 OIDC **资源服务**：受保护接口须带 `Authorization: Bearer <access_token>`，服务端用 IdP 的 JWKS 本地验签（校验 `iss` / `aud` / `exp` / 签名），不信任任何静态共享 token。`apiKey` 仅作客户端上报信息字段（落库审计/追溯），**不参与鉴权**。

- access_token 由管控台 SPA 或桌面端走标准 OIDC PKCE 流程从 `dsh-oidc-sso`（或任意兼容 IdP）换取，后端不提供登录接口。
- 无令牌 / 令牌无效返回业务码 `40101`（HTTP 200），响应头带 `WWW-Authenticate: Bearer`。
- 用户身份取 JWT 的 `sub`，上传/下载记录等审计字段写入真实用户；限流键同样按 `sub`。
- 本地联调取令牌：见 `dsh-oidc-sso/scripts/oidc-resource-e2e.mjs`，口令走 `OIDC_PASSWORD` / `DSH_OIDC_BOOTSTRAP_PASSWORD` 环境变量。

### 鉴权策略（默认拒绝）

`AuthFilter` 采用**默认全验证**：除放行清单登记的路径外，所有接口（含之后新增的接口）都必须携带有效 access_token；新接口无需登记即自动受保护。

放行清单的**运行时唯一来源是通用配置表**：`tbl_dict` 的 `authPermitAllPaths`（块「鉴权与安全」），在管控端「通用配置 → 鉴权与安全」编辑。值为逗号 / 分号 / 换行分隔的 Ant 路径，支持 `**`：

```
/api/v1/auth/register,/actuator/health,/public/**
```

- **改配置即时生效、不重启服务**：保存走 `GeneralSettingService`，事务内 +1 版本并写 `tbl_dict_his`，提交后本节点立即刷新快照，其它节点由 Redis Pub/Sub 广播唤醒（Redis 关闭时由 15s 版本探测兜底）。`AuthPermitPaths` 每次请求只读一次进程内不可变快照，并按原始串缓存解析结果，配置未变时零分配。
- 留空 = 零豁免。保存时会拒绝 `/**` / `/*` 等全局通配、非 `/` 开头、含空格 / `?` / `..` 的路径，避免一次误配让全站裸奔；绕过管理端直接改库写入的非法片段，运行期只会被忽略并告警。
- `security.auth.permit-all-paths` 只是**冷启动兜底**（配置表缺该行时才生效），`application.yml` 默认 `[]`；代码与 yml 都不硬编码放行路径，保证只有一个权威来源。特殊场景才用启动参数 `--security.auth.permit-all-paths[0]=/xxx` 或环境变量 `SECURITY_AUTH_PERMIT_ALL_PATHS=/xxx` 指定。
- 受 `dict_value varchar(100)` 限制，清单最长 100 字符，请优先用 Ant 通配压缩；项目约定不改 `tbl_dict` 的 11 列结构。
- CORS 预检 OPTIONS 按规范不携带 `Authorization`，属协议级例外，不占清单。生产若由本服务托管 SPA 静态资源，须把静态路径一并登记。
- **缺行自愈**：`GeneralSettingService` 启动时若发现 `tbl_dict` 没有 `authPermitAllPaths`，会用默认值
  `/api/v1/auth/register` 幂等补种，并在同一事务里 +1 版本、写一条 INSERT 历史，让其它节点由版本探测立即收敛；
  已有行（含管控端改过的值）一律不覆盖。因此存量库**重启一次新版本服务即可自动出现该配置项**，
  管控台「通用配置 → 鉴权与安全」默认展开，页面顶部还有定位入口与缺行告警。
- 手工脚本 `external_docs/sql/20261115/auth_permit_all_setting.sql` 仍保留，用于「暂不重启服务、需要立即补齐」的场景
  （幂等，含 INSERT 历史 + 版本 +1，约 15s 内各节点收敛）；全新库跑 `all_tables.sql`、verify profile 由 V16 自动补齐。
  ⚠️ 服务未重启且脚本也没跑时，配置表缺行 + yml 兜底为空 = **零豁免，匿名注册接口也会被拦**；
  已登录用户不受影响（所有请求都带 token），补齐后无需重启即恢复。

**客户端隔离**：`security.auth.console-client-ids` 登记管控端 client（默认 `dsh-manager-console`）。用户 / 角色 / 权限管理接口只接受管控端 token；桌面客户端（如 `wall-harness-desk`）没有管理员概念，只能 `GET /api/v1/users/me` 查看自己、`POST /api/v1/users/update/{自己 sub}` 修改自己，列出 / 查询 / 删除他人一律 `40301`。IdP 侧同时拒绝 ADMIN 角色账号登录非管控端 client（配置项 `dsh.oidc.console-only-roles`）。

**角色授权到期（临时授权）**：`tbl_oidc_user_role.expire_time` 为 `NULL` 表示永久；IdP 签发/刷新令牌与后端权限、菜单查询统一按 `expire_time IS NULL OR expire_time > NOW()` 过滤。控制台编辑用户时可为每个功能角色设置到期时间，`POST /api/v1/users/update/{sub}` 接受 `roleGrants:[{roleCode,expireTime}]`（优先于旧的 `roleCodes`）；批量授权 `POST /api/v1/users/batch-roles` 的 `expireTime` 只对本次新授予的角色生效，已存在角色保留原到期、不自动续期。过期授权行保留不删，可在编辑弹窗续期；「最后一个启用管理员」保护只认未过期的 ADMIN。已签发 access_token 最长在其 TTL（默认 1h）内仍带旧权限，菜单缓存最长 60s 重算。详见根 README「角色授权到期」。

**OIDC 令牌时长热配置**：access/id/refresh/code/session 五个 TTL 存于 `tbl_dict`（块「鉴权与安全」，键见根 README 表格），后端启动补种、保存时校验整数与范围；IdP `OidcTtlProvider` 轮询读取（默认 10s），`dsh.oidc.redis.enabled=true` 时订阅 `dsh:general-setting:refresh` 近实时刷新，DB 缺失/非法/越界回退 yml 默认。仅影响新签发令牌与新会话。

> 历史说明：早期版本的「静态共享 Token + `/api/v1/auth/login` 密码登录」已整体下线，相关配置类与接口均已删除。`external_docs/` 下的历史设计/测试文档有归档标注，请勿照抄其中的鉴权示例；其中「`/api/v1/admin/**` 不在保护范围」的描述同样已失效。

## 客户端状态上报接口

```
POST /api/v1/client/session/report
Content-Type: application/json
Authorization: Bearer <access_token>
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

所有查询挂 `/api/v1/client/**`，统一走 OIDC Bearer 鉴权（AuthFilter 默认全验证）；分页参数 `page`（默认 1）/`size`（默认 20，上限 100）。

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
- [角色到期与 OIDC TTL 升级脚本（V56 手工版）](external_docs/sql/20261214/user_role_expire_and_oidc_ttl.sql)
- [客户端埋点接入契约](external_docs/test/client_reference.md)
- [测试用例与联调命令](external_docs/test/testing.md)
