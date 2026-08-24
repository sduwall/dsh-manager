# 客户端管控台（dsh-manager）

前后端分离的客户端状态管控系统：客户端（桌面端）在会话生命周期内上报登录/心跳/关闭状态，管控台 Web 提供实时在线监控、会话明细、版本分布统计、异常追踪能力。

- 后端：Spring Boot 3（JDK 17）＋ MySQL（分区）＋ Redis（可选加速）
- 前端：Vue 3 + TypeScript + Element Plus + Vite
- 需求/计划/任务/接口契约文档见 [`requirements/`](requirements/)

## 功能总览

| 模块 | 能力 |
| --- | --- |
| 状态上报 | LOGIN / HEARTBEAT / CLOSE 三段式统一接口 `POST /api/v1/client/session/report` |
| 数据存储 | 会话主表 `tbl_client_session_report`（upsert 汇总）＋ 明细日志表 `tbl_client_session_report_log`（追加，按月 RANGE 分区） |
| 服务端兜底 | 心跳超时检测（默认 15 分钟置 TIMEOUT）、明细分区预建/清理/p_max 监控（ShedLock 单实例锁） |
| 可配置体系 | 心跳间隔、双写模式（SYNC/ASYNC）、心跳明细模式（FULL/SAMPLED）、补建容错、保留期、鉴权（API_KEY/TOKEN）、Redis 开关 |
| Redis 加速（可选） | 鉴权缓存、在线会话缓存、在线 ZSet（O(1) 在线数/超时扫描）；开关关闭或故障均降级 DB，DB 为唯一真实源 |
| 查询接口 | 实时在线列表/概览、会话详情/上报时序、版本分布统计、异常会话列表（支持状态/时间范围/租户/版本筛选与分页） |
| 管控台 Web | 实时在线监控（30s 轮询可暂停）、会话明细（上报时序）、版本分布统计（ECharts）、异常追踪 四大页面 |

## 技术栈

| 层 | 选型 |
| --- | --- |
| 后端 | JDK 17、Spring Boot 3.2、MyBatis-Plus、MySQL 8（InnoDB/utf8mb4/分区）、Redis（Lettuce）、ShedLock |
| 前端 | Vue 3.4、TypeScript、Element Plus、Pinia、Vue Router、Axios、ECharts、Vite 5 |
| 测试 | JUnit 5 + Mockito（单测）、MockMvc 集成测试、Vitest（前端组件测试） |

## 快速开始

### 1. 依赖环境（Docker）

见 [`docker-compose.yml`](docker-compose.yml)，提供 MySQL 8 + Redis 7（密码均为 `123456`，库 `testdb`）：

```bash
docker compose up -d
```

### 2. 初始化数据库

```bash
# 执行 DDL（建表 + 初始分区 p_202608/p_202609/p_max）
docker cp dsh-manager-backend/src/main/resources/db/V1__create_client_session_report.sql mysql8:/tmp/V1.sql
docker cp dsh-manager-backend/src/main/resources/db/V2__create_client_session_report_log.sql mysql8:/tmp/V2.sql
docker exec mysql8 sh -c "mysql -uroot -p123456 --default-character-set=utf8mb4 testdb < /tmp/V1.sql && mysql -uroot -p123456 --default-character-set=utf8mb4 testdb < /tmp/V2.sql"
```

### 3. 启动后端（端口 8080，激活环境配置）

```bash
cd dsh-manager-backend
# 本地开发（MySQL/Redis 本地，redis.enabled=true）
mvn spring-boot:run -Dspring-boot.run.profiles=dev
# 生产（按 application-prod.yml，无 Redis 时 redis.enabled=false）
mvn spring-boot:run -Dspring-boot.run.profiles=prod
```

> 配置拆分：`application.yml` 仅公共配置；数据源/Redis/业务参数/鉴权按环境放 `application-dev.yml` / `application-prod.yml`。

### 4. 启动前端（端口 5173）

```bash
cd dsh-manager-frontend
npm install   # 镜像源已配置于 .npmrc（清华 TUNA）
npm run dev
```

浏览器打开 `http://localhost:5173`，登录账号 **admin / Admin2026**（写死于后端 `security.auth.username/password`，可改配置）即可进入管控台。

### 5. 测试

```bash
# 后端单元测试（55 个，无需外部依赖）
cd dsh-manager-backend && mvn test

# 后端集成测试（需 MySQL + Redis）
mvn -Pit test

# 前端组件测试
cd dsh-manager-frontend && npm run test
```

## 管控台登录接口

管控台 Web 通过用户名/密码登录，换取后续请求使用的共享鉴权 token。

```
POST /api/v1/auth/login
Content-Type: application/json

{"username":"admin","password":"Admin2026"}
```

返回（成功）：

```json
{"code":0,"message":"success","data":{"mode":"TOKEN","token":"dsh-manager-token-2026"}}
```

- 账号密码写死于后端 `security.auth.username/password`（默认 `admin` / `Admin2026`，生产务必修改）
- 登录成功后前端将 `token` 持久化，后续所有请求自动注入 `Authorization: Bearer <token>`
- 密码错误返回 `{"code":40101,"message":"用户名或密码错误"}`
- 客户端（桌面端）上报不经过本接口，直接使用共享 token 鉴权（见下）

## 客户端状态上报接口

### 调用方式

```
POST /api/v1/client/session/report
Content-Type: application/json
Authorization: Bearer <共享token>            # 鉴权（固定 token，所有客户端共用）
```

统一返回：`{"code":0,"message":"success","data":null}`（非 0 为失败）。

### 三种上报类型

| 类型 | 时机 | 必填差异 |
| --- | --- | --- |
| `LOGIN` | 客户端登录 | 必填 `userIp`（IPv4/IPv6）、`clientVersion` |
| `HEARTBEAT` | 周期心跳（默认 5 分钟） | 必填 `onlineDuration`、`clientVersion`；`userIp` 变化时携带刷新 |
| `CLOSE` | 正常关闭 | 必填 `closeTime`、`onlineDuration`；`exceptionInfo` 可选（≤8KB，超出截断） |

**公共必填**：`reportType`、`clientId`（合法 MAC 地址）、`apiKey`、`loginTime`、`reportTime`；同一会话三种上报必须传**相同** `loginTime`。

> `clientId` 为客户端硬件 MAC 地址（如 `AA:BB:CC:DD:EE:FF` / `AA-BB-CC-DD-EE-FF` / `AABBCCDDEEFF`），保证硬件 ID 唯一，格式非法返回 40001。
> `apiKey` 为**必填**上报信息字段（落库审计/追溯），**不参与鉴权**——鉴权统一用共享 token；不同客户端可上报各自不同的 `apiKey`。
> `userId` / `userName` / `department` / `tenantId` 均为可选字段。

### 请求示例

```json
// LOGIN
{"reportType":"LOGIN","clientId":"AA-BB-CC-DD-EE-01","apiKey":"ak-demo-client-001","userId":"u-100","userName":"张三","department":"研发部","tenantId":"t-1","userIp":"192.168.1.10","clientVersion":"1.2.0","loginTime":"2026-08-20 09:00:00","reportTime":"2026-08-20 09:00:00","onlineDuration":0}

// HEARTBEAT
{"reportType":"HEARTBEAT","clientId":"AA-BB-CC-DD-EE-01","apiKey":"ak-demo-client-001","clientVersion":"1.2.0","loginTime":"2026-08-20 09:00:00","reportTime":"2026-08-20 09:05:00","onlineDuration":300}

// CLOSE
{"reportType":"CLOSE","clientId":"AA-BB-CC-DD-EE-01","apiKey":"ak-demo-client-001","clientVersion":"1.2.0","loginTime":"2026-08-20 09:00:00","closeTime":"2026-08-20 09:10:00","reportTime":"2026-08-20 09:10:00","onlineDuration":600,"exceptionInfo":"可选异常信息"}
```

### 错误码

| code | 含义 | 场景 |
| --- | --- | --- |
| 0 | success | 成功 |
| 40001 | 参数校验失败 | 必填缺失/IP 非法/onlineDuration 为负/时间格式错误 |
| 40101 | 鉴权失败 | API Key/Token 缺失或无效 |
| 40401 | 会话不存在 | HEARTBEAT/CLOSE 找不到会话且未启用补建 |
| 50001 | 服务内部错误 | 数据库异常等 |

### 客户端接入要点

- 崩溃/断电场景无需客户端处理：服务端心跳超时（默认 15 分钟）自动兜底置 `TIMEOUT`
- 心跳间隔与超时阈值由后端配置（`client.report.heartbeat-interval` / `timeout-threshold`），客户端按约定频率上报即可
- IP 变化：心跳上报携带新 `userIp`，服务端自动刷新会话 IP（IP 漂移追踪）

## 查询/统计接口（管控台）

所有查询挂 `/api/v1/client/**`，复用上报鉴权；分页参数 `page`（默认 1）/`size`（默认 20，上限 100）。

| 接口 | 说明 |
| --- | --- |
| `GET /api/v1/client/session/query/online` | 会话列表，`status` 可选（ONLINE/CLOSED/TIMEOUT/不传=全部），多维筛选 + 分页 |
| `GET /api/v1/client/session/query/online/summary` | 在线总数 + 按租户/部门/版本聚合 |
| `GET /api/v1/client/session/query/{clientId}/{loginTime}` | 会话主表详情 |
| `GET /api/v1/client/session/query/{clientId}/{loginTime}/timeline` | 上报时序（LOGIN→HEARTBEAT…→CLOSE/TIMEOUT，按 server_time 升序） |
| `GET /api/v1/client/stats/version` | 版本分布统计（在线数/总数/占比，支持时间范围/租户/状态筛选） |
| `GET /api/v1/client/session/query/exceptions` | 异常会话列表（TIMEOUT 或异常信息非空） |

完整契约见 [`requirements/20260820_api.md`](requirements/20260820_api.md)。

## 目录结构

```
dsh-manager/
├── docker-compose.yml            # MySQL 8 + Redis 7 本地环境
├── requirements/                 # 需求/计划/任务/接口契约文档
├── dsh-manager-backend/          # Spring Boot 后端
│   └── src/main/java/com/dsh/manager/
│       ├── controller/           # report 上报 / query 查询
│       ├── service/              # report/session/log/query/auth/cache/partition
│       ├── scheduler/            # 超时检测、分区维护（@Scheduled + ShedLock）
│       ├── repository/           # MyBatis-Plus Mapper
│       ├── domain/               # 实体、DTO、枚举、VO
│       ├── common/               # 统一响应、工具
│       └── exception/            # 错误码、全局异常处理
└── dsh-manager-frontend/         # Vue 3 管控台
    └── src/
        ├── api/                  # Axios 封装（鉴权头、错误码拦截）
        ├── layouts/              # MainLayout 主布局（侧边栏/顶栏/退出登录）
        ├── views/                # 登录页 + 四大页面
        ├── components/           # 状态标签/IP/时间范围选择器等
        ├── composables/          # usePagination/usePolling/useTimerange
        ├── stores/               # Pinia 鉴权态
        ├── utils/                # 时间格式化（Asia/Shanghai）、错误码映射
        └── __tests__/            # Vitest 组件测试
```

## 关键配置（`application.yml`）

| 配置 | 默认 | 说明 |
| --- | --- | --- |
| `client.report.heartbeat-interval` | 5m | 客户端心跳间隔 |
| `client.report.timeout-threshold` | 15m | 在线超时判定阈值 |
| `client.report.log-retention-months` | 3 | 明细日志保留月数（分区清理依据） |
| `client.report.dual-write-mode` | SYNC | 双写模式：SYNC 同事务 / ASYNC 异步批量 |
| `client.report.heartbeat-detail-mode` | FULL | 心跳明细：FULL 全量 / SAMPLED 采样（`heartbeat-sample-rate` 默认 1/3） |
| `client.report.tolerant-heartbeat-before-login` | true | 心跳早于登录补建容错 |
| `client.report.online-duration-source` | SERVER | 在线时长来源：SERVER 服务端按 loginTime 计算 / CLIENT 沿用客户端上报值（兼容旧客户端） |
| `security.auth.token` | - | 所有客户端共享的固定上报 Token（`Authorization: Bearer <token>`） |
| `security.auth.username` | admin | 管控台登录用户名（写死） |
| `security.auth.password` | Admin2026 | 管控台登录密码（写死，生产务必修改） |
| `redis.enabled` | true | Redis 加速层开关；false 或故障时全部降级 DB |

## 文档

- [需求](requirements/20260820_pm.md)
- [实施计划](requirements/20260820_plan.md)
- [任务分解](requirements/20260820_tasks.md)
- [查询/统计接口契约](requirements/20260820_api.md)
