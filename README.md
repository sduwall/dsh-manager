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

见 [`docker-compose.yml`](docker-compose.yml)，提供 MySQL 8 + Redis 7（密码均为 `123456`，库 `testdb`）：

```bash
docker compose up -d
```

随后按 [后端 README](dsh-manager-backend/README.md) 初始化数据库并启动后端，按 [前端 README](dsh-manager-frontend/README.md) 启动管控台。
