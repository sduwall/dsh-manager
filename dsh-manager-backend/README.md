# dsh-manager-backend

客户端管控端**后端服务**：接收客户端（桌面端）状态上报（LOGIN/HEARTBEAT/CLOSE），提供实时在线监控、会话明细、版本分布统计、异常追踪等查询接口，并内置超时兜底与分区维护定时任务。

> 完整项目说明、客户端接入指南与接口契约见[项目根 README](../README.md) 与 [`requirements/`](../requirements/)。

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

```bash
# 依赖：MySQL + Redis（可选）见项目根 docker-compose.yml

# 1) 初始化数据库（表名带 tbl_ 前缀；生产上线脚本见 sql/20260820/tables.sql）
#    执行 src/main/resources/db/V1、V2 脚本（或 sql/20260820/tables.sql）

# 2) 启动（激活环境配置：本地 dev / 生产 prod）
mvn spring-boot:run -Dspring-boot.run.profiles=dev      # 本地：MySQL(testdb)+Redis
mvn spring-boot:run -Dspring-boot.run.profiles=prod     # 生产：按 application-prod.yml，无 Redis 时 redis.enabled=false

# 4) 测试
mvn test          # 单元测试（53 个，无需外部依赖）
mvn -Pit test     # 集成测试（需 MySQL + Redis，配置见 src/test/resources/application-it.yml）
```

## 核心接口

| 接口 | 说明 |
| --- | --- |
| `POST /api/v1/auth/login` | 管控台登录（用户名密码 → 共享 token），不在鉴权保护内 |
| `POST /api/v1/client/session/report` | 客户端状态上报（LOGIN/HEARTBEAT/CLOSE） |
| `GET /api/v1/client/session/query/online` | 会话列表（status 可选：ONLINE/CLOSED/TIMEOUT/全部，多维筛选分页） |
| `GET /api/v1/client/session/query/online/summary` | 在线总数 + 按租户/部门/版本聚合 |
| `GET /api/v1/client/session/query/{clientId}/{loginTime}` | 会话主表详情 |
| `GET /api/v1/client/session/query/{clientId}/{loginTime}/timeline` | 上报时序（按 server_time 升序） |
| `GET /api/v1/client/stats/version` | 版本分布统计 |
| `GET /api/v1/client/session/query/exceptions` | 异常会话列表 |

**鉴权**：统一共享 Token 模式——请求头 `Authorization: Bearer <共享token>`（`security.auth.token`，固定静态值，所有客户端共用，保持不变）。登录仅用用户名 + 密码换取该 token。`apiKey` 仅作客户端上报信息字段（落库审计），不参与鉴权。

## 模块结构

```
src/main/java/com/dsh/manager/
├── controller/           # report 上报 / query 查询 / auth 登录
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
- **可配置**：心跳间隔、双写模式（SYNC/ASYNC）、心跳明细模式（FULL/SAMPLED）、补建容错、保留期、Redis 开关，均集中于 `application.yml`

## 文档

- 接口契约：[`requirements/20260820_api.md`](../requirements/20260820_api.md)
- 需求/计划/任务：[`requirements/`](../requirements/)
- 生产上线建表：[`sql/20260820/tables.sql`](sql/20260820/tables.sql)
