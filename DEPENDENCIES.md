# 依赖与许可证说明（dsh-manager）

本文件列出 dsh-manager 服务端（`dsh-manager-backend`、`dsh-oidc-sso`）与管控台前端（`dsh-manager-frontend`）的**直接依赖**、版本、用途与许可证。

- 本项目自身代码基于 [MIT](LICENSE) 许可证发布。
- 下表版本取自各模块 `pom.xml` / `package.json`；由 Spring Boot BOM 或 pnpm 解析的**传递依赖精确版本**以锁文件 / `mvn dependency:tree` 为准。
- 传递依赖的完整许可证清单可按文末命令生成，开源发布前建议留存一份报告。

> 许可证缩写：Apache-2.0 = Apache License 2.0；MIT = MIT License；GPL-2.0-FOSS = GNU GPL v2 并附带 Universal FOSS Exception；MulanPSL-2.0 = 木兰宽松许可证第 2 版；EPL-2.0 = Eclipse Public License 2.0。

## 1. 运行时外部服务（Docker 镜像）

这些是独立部署的第三方服务，不是 Java/JS 库；版本见根目录 `docker-compose.yml`。

| 服务 | 版本（当前 compose） | 用途 | 许可证 |
| --- | --- | --- | --- |
| MySQL | 5.7.28 | 主数据存储（会话、用户、权限、配置、埋点等） | GPL-2.0（MySQL Community Edition） |
| Redis | 7-alpine | 可选加速层：会话缓存、在线 ZSet、分布式锁、限流计数；故障自动降级回 DB | BSD-3-Clause（Redis 7 起为 RSALv2/SSPL 双许可，见下方说明） |
| Centrifugo | v6.10.3 | 实时推送（插件/技能下架、配置刷新等） | Apache-2.0 |

> **Redis 许可证提示**：Redis 7.4 起核心代码采用 RSALv2/SSPL 双许可（非 OSI 认证开源），但本项目通过官方 `redis:7-alpine` 镜像使用，且仅作为可选缓存、不修改其源码、不随产品分发 Redis 二进制。若对许可证有严格要求，可替换为 Valkey（BSD-3-Clause）或 Redis 7.2 及更早版本。

可选的 Langfuse（LLM 可观测性）为独立服务，部署与许可证见 `docs/EXTERNAL_SERVICES.zh-CN.md` 与 `../langfuse/LICENSE`。

## 2. 后端：dsh-manager-backend

Java 17、Spring Boot 3.4.5（父 POM 统一管理 Spring Framework 6.2、Tomcat 10.1、Jackson 2.18、Lettuce 6.4、commons-pool2 2.12、Lombok 1.18 等版本）。

| 依赖 | 版本 | 用途 | 许可证 |
| --- | --- | --- | --- |
| spring-boot-starter-web | 3.4.5（BOM） | REST 接口、内嵌 Tomcat、Jackson 序列化 | Apache-2.0 |
| spring-boot-starter-validation | 3.4.5（BOM） | Bean Validation 参数校验 | Apache-2.0 |
| spring-boot-starter-data-redis | 3.4.5（BOM） | Redis 访问（Lettuce 客户端） | Apache-2.0 |
| commons-pool2 | 2.12.x（BOM） | Lettuce 连接池 | Apache-2.0 |
| mybatis-plus-spring-boot3-starter | 3.5.7 | ORM、分页、通用 Mapper | Apache-2.0 |
| mysql-connector-j | 9.1.0（BOM） | MySQL JDBC 驱动 | GPL-2.0-FOSS（见下方合规提示） |
| shedlock-spring / shedlock-provider-redis-spring | 5.13.0 | 定时任务单实例锁（Redis 实现） | Apache-2.0 |
| hutool-all | 5.8.21 | 通用工具集（含 JWT、加密、HTTP 等） | MulanPSL-2.0 |
| commons-lang3 | 3.18.0 | 字符串/语言工具 | Apache-2.0 |
| lombok | 1.18.x（BOM，provided） | 编译期样板代码生成 | MIT |
| spring-boot-configuration-processor | 3.4.5（BOM，optional） | 配置元数据生成 | Apache-2.0 |

测试作用域（不随可执行 jar 分发）：

| 依赖 | 版本 | 用途 | 许可证 |
| --- | --- | --- | --- |
| spring-boot-starter-test | 3.4.5（BOM） | JUnit 5、Mockito、AssertJ、Spring Test 等 | Apache-2.0 / EPL-2.0（JUnit）/ MIT（Mockito） |

### 2.1 安全与鉴权实现说明

本项目**未使用 Spring Security**：OIDC 资源服务验签（RS256/JWKS）、认证过滤器、RBAC 权限点与管控端 client 准入均为自研实现（见 `service/auth/`、`config/SecurityAuthProperties.java`）。JWT/加密能力主要来自 Hutool 与 JDK 原生 API，因此没有额外的第三方 OAuth2/JWT 库。

### 2.2 合规与维护提示

- **MySQL 驱动许可证**：`mysql-connector-j` 为 GPL-2.0 并附带 Universal FOSS Exception。本项目以独立服务方式部署、通过 JDBC 连接数据库，属于典型的"独立程序通过接口连接"场景；若未来将 MySQL 驱动与本项目打包为同一分发物（如内嵌发行版），需按 GPL/FOSS Exception 条款评估分发义务。
- **Hutool（MulanPSL-2.0）**：宽松许可，允许商用、修改与分发，但需保留版权与许可声明；其部分模块可能引入额外依赖，完整传递依赖以报告为准。
- **Spring Boot 版本**：已对齐 3.4.5（仍在维护补丁线）；单测（后端 535、IdP 48）与 `*IT`（36 个）在该版本下通过。`*IT` 集成测试由 CI 的 `mysql:5.7` + `redis:7-alpine` service 临时容器起库后运行；`mysql-connector-j` 9.1.0 连接 MySQL 5.7.28 已在本地 IT/单测全绿验证通过，CI 首次推送再复核一次 service 容器同版本表现。

## 3. 后端：dsh-oidc-sso（OIDC 授权服务器）

独立的 OIDC Provider（授权码 + PKCE、刷新令牌、SSO 会话、用户/角色/权限下发），同样基于 Java 17 与 Spring Boot 3.4.5。

| 依赖 | 版本 | 用途 | 许可证 |
| --- | --- | --- | --- |
| spring-boot-starter-web | 3.4.5（BOM） | 授权端点、令牌端点、用户接口 | Apache-2.0 |
| spring-boot-starter-jdbc | 3.4.5（BOM） | 用户、角色、令牌、会话持久化 | Apache-2.0 |
| spring-boot-starter-data-redis | 3.4.5（BOM） | 可选的会话/令牌缓存与广播 | Apache-2.0 |
| mysql-connector-j | 9.1.0（BOM） | MySQL JDBC 驱动 | GPL-2.0-FOSS |
| spring-boot-configuration-processor | 3.4.5（BOM，optional） | 配置元数据 | Apache-2.0 |
| spring-boot-starter-test | 3.4.5（BOM，test） | 测试 | Apache-2.0 / EPL-2.0 / MIT |

> OIDC 协议（授权码、PKCE、JWK、JWT 签名）为自研实现，未引入 spring-authorization-server 或 nimbus-jose-jwt；签名算法使用 JDK 原生 `java.security`。

## 4. 管控台前端：dsh-manager-frontend

Node.js 22（CI 版本）、pnpm（`packageManager` 已锁定 `pnpm@11.21.0`）。

### 4.1 运行时依赖（dependencies）

| 依赖 | 版本 | 用途 | 许可证 |
| --- | --- | --- | --- |
| vue | ^3.4.27 | 视图框架 | MIT |
| vue-router | ^4.3.2 | 路由 | MIT |
| pinia | ^2.1.7 | 状态管理 | MIT |
| element-plus | ^2.7.5 | UI 组件库 | MIT |
| @element-plus/icons-vue | ^2.3.1 | Element Plus 图标 | MIT |
| echarts | ^5.5.0 | 图表（统计/趋势） | Apache-2.0 |
| axios | ^1.7.2 | HTTP 客户端 | MIT |

### 4.2 开发/构建依赖（devDependencies）

| 依赖 | 版本 | 用途 | 许可证 |
| --- | --- | --- | --- |
| vite | ^5.2.13 | 构建/开发服务器 | MIT |
| @vitejs/plugin-vue | ^5.0.4 | Vue SFC 支持 | MIT |
| typescript | ~5.4.5 | 类型系统 | Apache-2.0 |
| vue-tsc | ^2.0.19 | Vue 类型检查（`pnpm run build` 先执行） | MIT |
| vitest | ^1.6.0 | 单元测试框架 | MIT |
| @vue/test-utils | ^2.4.6 | 组件测试工具 | MIT |
| jsdom | ^24.1.0 | 测试 DOM 环境 | MIT |
| unplugin-auto-import | ^0.17.6 | API 自动导入 | MIT |
| unplugin-vue-components | ^0.27.0 | 组件自动按需注册 | MIT |

> 前端构建产物为静态文件。若对外分发构建产物（如嵌入后端 jar 或离线包），应同时保留上述依赖的许可证文本；可使用 `pnpm licenses list --prod` 或 `license-checker` 生成第三方声明文件。

## 5. 生成完整许可证清单

```bash
# 后端：生成第三方依赖报告（需联网下载 license-maven-plugin）
mvn -pl dsh-manager-backend,dsh-oidc-sso license:aggregate-third-party-report

# 后端：仅查看依赖树（含传递依赖与实际版本）
mvn -pl dsh-manager-backend dependency:tree
mvn -pl dsh-oidc-sso dependency:tree

# 前端：查看生产依赖许可证
cd dsh-manager-frontend
pnpm install --frozen-lockfile
pnpm licenses list --prod
```

## 6. 许可证合规建议

1. 首次公开发布前，为后端生成 `THIRD_PARTY_LICENSES.md`（或 `NOTICE`），汇总直接与传递依赖许可证。
2. 前端分发静态产物时附带第三方声明（Vite 构建可配合 `rollup-plugin-license` 自动生成）。
3. 升级仍在维护的依赖版本（Spring Boot 3.3/3.4 补丁线），并在升级后运行 `mvn test` 与 `mvn -Pit test`。
4. 本项目不包含、也不重新分发 MySQL、Redis、Centrifugo 等第三方服务二进制；这些服务由用户按各自许可证自行安装部署。
