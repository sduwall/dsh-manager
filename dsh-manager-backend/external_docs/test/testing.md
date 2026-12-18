# dsh-manager-backend 测试手册
> **归档说明**：本文为历史版本设计/测试文档，描述的是已下线的「静态共享 Token + 管控台密码登录」鉴权。
> 自 OIDC 单点登录接入后，凭据一律由环境变量注入（见根目录 README「本地配置与凭据」），
> 文中 token / 口令字面量均已替换为占位符，请勿当作可用凭据。


覆盖五个业务模块：**用户反馈 / 版本轨迹 / 限流配置 / 插件与技能分析 / 埋点上报**。

测试分三层：

- **单元测试（*Test）**：JUnit5 + Mockito，不依赖外部中间件，由 `surefire` 运行。
- **集成测试（*IT）**：`SpringBootTest` + MockMvc，需本机 MySQL 5.7 + Redis7，由 `failsafe` 通过 `-Pit` profile 运行。
- **手工 curl 验证（本文档 §4）**：服务启动后逐条请求接口，覆盖鉴权 / 参数校验 / 业务成功 / 异常边界。

> 本文档所有命令均以 `dsh-manager-backend` 为工作目录，不依赖任何个人绝对路径。

---

## 0. 前置环境

| 项 | 要求 |
| --- | --- |
| Maven | Git Bash 下用 `mvn.cmd`；Linux 用 `mvn`；PowerShell 用 `mvn`（自动寻到 `mvn.cmd`） |
| MySQL | Docker `mysql5`，端口 `3306`，库名 `testdb`（基础依赖：`docker-compose.yml` 已固定为 `mysql:5.7.28`） |
| Redis | Docker `redis7`，端口 `6379` |
| 鉴权 Token | `<OIDC_ACCESS_TOKEN>`（Bearer），`AuthFilter` 拦截 `/api/v1/client/**`、`/api/v1/capability/**`、`/api/v1/track` |
| 服务端口 | `8080`，`context-path: /` |
| 种子数据 | IT 由 `@Sql` 在 `BEFORE_TEST_CLASS` 阶段重建表并灌入（幂等，见各 `*IT`） |

### 0.1 平台命令对照速查

| 操作 | Windows (Git Bash) | Linux (bash) | Windows (PowerShell) |
| --- | --- | --- | --- |
| Maven 执行 | `mvn.cmd -o ...` | `mvn -o ...` | `mvn -o ...` |
| `docker run` / `docker compose` / `docker exec` | 一致 | 一致 | 一致（PowerShell 7.4+ 已无需 `winpty`） |
| `curl` | 一致 | 一致 | `curl.exe`（注意是 `curl.exe` 不是 `curl` 也不是 `Invoke-WebRequest`） |
| 启动后端 | `cd dsh-manager-backend`<br>`mvn.cmd -o spring-boot:run` | `cd dsh-manager-backend`<br>`mvn -o spring-boot:run` | `cd dsh-manager-backend`<br>`mvn -o spring-boot:run` |
| 数据库脚本 | `docker exec -i mysql5 mysql --default-character-set=utf8mb4 -uroot -p"$DSH_DB_PASSWORD" testdb < external_docs/sql/20260903/tables.sql` | 一致 | 一致 |

> **Git Bash 下必须用 `mvn.cmd`**：`mvn` 在 MINGW64 下可能被 uname 路径转换坑掉；切换到 PowerShell 或 WSL 都可正常 `mvn`。

### 0.2 启动中间件（如未运行）

**Windows (Git Bash) / Linux (bash) / PowerShell — 命令完全一致：**
```bash
docker compose up -d                  # 在项目根（dsh-manager/）跑；含 mysql:5.7.28 + redis:7-alpine
# 或单独启动
docker run -d --name mysql5 -p 3306:3306 -e MYSQL_ROOT_PASSWORD="$DSH_DB_PASSWORD" mysql:5.7.28
docker run -d --name redis7 -p 6379:6379 redis:7-alpine
```

### 0.3 启动后端

**Windows (Git Bash)：**
```bash
cd dsh-manager-backend
mvn.cmd -o spring-boot:run
```

**Linux (bash) / Windows (PowerShell)：**
```bash
cd dsh-manager-backend
mvn -o spring-boot:run
```

> 启停日志会写 `nohup.out` / 控制台；日志级别由 `application-local.yml` 控制（含 `--default-character-set=utf8mb4` 与 `serverTimezone=Asia/Shanghai`，与 5.7.28 兼容）。


---

## 1. 单元测试用例与命令

合计 **164/164** 通过（含插件技能分析 `CapabilityServiceTest` 4 例）。

> **平台说明**：下面表格的「命令」列以 **Windows (Git Bash)** 为准。Linux (bash) / Windows (PowerShell) 跑同一命令时，仅需把 `mvn.cmd` 替换为 `mvn`，其余（`docker exec` / `curl` / `cd`）100% 一致。

| 测试类 | 用例数 | 命令 (Windows · Git Bash) |
| --- | --- | --- |
| FeedbackServiceTest | 8 | `mvn.cmd -o test -Dtest=FeedbackServiceTest` |
| ReleaseNoteServiceTest | 13 | `mvn.cmd -o test -Dtest=ReleaseNoteServiceTest` |
| VersionCompareUtilTest | 6 | `mvn.cmd -o test -Dtest=VersionCompareUtilTest` |
| ApiRateLimitInterceptorTest | 8 | `mvn.cmd -o test -Dtest=ApiRateLimitInterceptorTest` |
| DbRateCounterTest | 3 | `mvn.cmd -o test -Dtest=DbRateCounterTest` |
| DelegatingRateCounterTest | 4 | `mvn.cmd -o test -Dtest=DelegatingRateCounterTest` |
| LocalRateCounterTest | 5 | `mvn.cmd -o test -Dtest=LocalRateCounterTest` |
| RedisRateCounterTest | 3 | `mvn.cmd -o test -Dtest=RedisRateCounterTest` |
| MarkdownRenderUtilTest | 10 | `mvn.cmd -o test -Dtest=MarkdownRenderUtilTest` |
| CapabilityServiceTest | 4 | `mvn.cmd -o test -Dtest=CapabilityServiceTest` |
| FeedbackTrackConsumerTest | 若干 | `mvn.cmd -o test -Dtest=FeedbackTrackConsumerTest`（埋点消费解析，见 §1.4） |

**批量跑全部单测：**

**Windows (Git Bash)：**
```bash
cd dsh-manager-backend
mvn.cmd -o test
```

**Linux (bash) / Windows (PowerShell)：**
```bash
cd dsh-manager-backend
mvn -o test
```

### 1.1 反馈模块 `FeedbackServiceTest`（8 例）

| 场景 | 预期断言 |
|---|---|
| 正常提交落库 | id=7，`ratingLabel=超级赞`，`status=PENDING`，IP 入参透传 |
| 低分记录问题类型 | rating=2→`不满意`，issueTypes 落库为 `PERF_SLOW,CRASH` |
| 幂等窗口内重复 | `duplicated=true`、复用原 id、**不**再 insert |
| 超出幂等窗口 | 隔天再提交 → 新记录，fingerprint 重新生成 |
| 评分越界(0/6) | 抛 `ParamValidateException`（40001） |
| 非法问题类型 | `NOT_EXIST` → 抛 40001 |
| 超长内容 | 800 字 → 截断为 **500** 字落库 |
| 列表时间格式非法 | `2026/09/01` → 抛 40001 |

### 1.2 版本轨迹模块 `ReleaseNoteServiceTest`（13 例）

| 场景 | 预期断言 |
|---|---|
| 列表按版本倒序 | 最新版置顶，`latest=true`、`newFlag=true`；旧版两者 false |
| 草稿不抢最新标记 | 含草稿时草稿置顶但 `latest=false`，已发布版才是 latest |
| Markdown 分节+安全 HTML | 返回 `sections`(FEATURE/FIX/OTHER)，`contentHtml` 含白名单标签 |
| latest 无已发布版本 | 返回 `null` |
| latest 命中缓存 | 不再查库 |
| 立即发布 | status=`PUBLISHED`、发布时间非空、写后 `latestCache.evict()` |
| 存草稿 | status=`DRAFT`、发布时间为 null |
| 版本号重复 | 抛 `VERSION_ALREADY_EXISTS`（40901）、不 insert |
| 版本号不做格式校验 | `版本一` 等非常规值原样落库 |
| 修改版本号 | `version=0.3.11` 落库、不改写发布时间、evict 缓存 |
| 已发布再 publish | 幂等：不重复 `updateStatus`、仍 evict 缓存 |
| 下线版本 | status→`OFFLINE`、evict 缓存 |
| 删除不存在 | 抛 `RELEASE_NOT_FOUND`（40403） |

> 配套工具类 `VersionCompareUtilTest`（6 个）、`MarkdownRenderUtilTest`（10 个）同属该模块支撑测试。

### 1.3 限流配置模块（共 23 例）

**Windows (Git Bash)：**
```bash
mvn.cmd -o test -Dtest=ApiRateLimitInterceptorTest,DbRateCounterTest,DelegatingRateCounterTest,LocalRateCounterTest,RedisRateCounterTest
```

**Linux (bash) / Windows (PowerShell)：**
```bash
mvn -o test -Dtest=ApiRateLimitInterceptorTest,DbRateCounterTest,DelegatingRateCounterTest,LocalRateCounterTest,RedisRateCounterTest
```

`ApiRateLimitInterceptorTest`（8）——路由/维度/拦截：

| 场景 | 预期 |
|---|---|
| 无规则 | 默认放行 |
| 命中规则计数放行 | `preHandle=true` |
| 命中规则超额 | `preHandle=false` 且 **HTTP 429** |
| 具体路径优先于通配 | 计数键含 `:10:`（具体规则 id） |
| TOKEN 维度 | 计数键含 token 值 |
| GLOBAL 维度 | 计数键含 `:global` |
| CLIENT 维度 | 计数键含 clientId + 具体 API 路径 |
| API 维度 | 计数键含 `:api:` + 接口路径 |

`DbRateCounterTest`（3）/ `LocalRateCounterTest`（5）/ `RedisRateCounterTest`（3）/ `DelegatingRateCounterTest`（4）：

- **DB 计数**：窗口内第 4 次超限拦截；不同 key 独立；DB 异常**降级放行**。
- **本地计数**：单机限额 `ceil(总量/机器数)`；机器数=1 等价全局；非法机器数按 1；跨窗口重新计数。
- **Redis 计数**：Lua 返回 0→放行；>limit→拦截；异常降级放行。
- **Delegating 路由**：Redis 可用走 Redis；不可用且 LOCAL→按 node-count 分摊；DB→走库；空→兜底走库。

### 1.4 埋点消费 `FeedbackTrackConsumerTest`

埋点上报链路（`POST /api/v1/track`）**没有集成测试**，仅覆盖消费侧的解析逻辑单测：

| 场景 | 预期 |
|---|---|
| 解析 user_feedback 事件 | `entry_detail` 中的 `rating/content/issueTypes/contact` 正确映射到 `Feedback` 实体 |
| 非法/缺失字段容错 | 缺 `rating`、`content` 超长、`issueTypes` 非法时按规则降级（截断/跳过），不抛异常中断整批 |
| 位点推进 | 成功消费后 `tbl_track_consumer_offset.last_read_id` 推进；异常时保留原位点 |

> 上报接口本身的幂等（`uk_msg_id`）、批量上限（20）、鉴权与字段校验通过 §4.6 的手工 curl 场景覆盖。

---

## 2. 集成测试（需 Docker）

| 测试类 | 用例数 | 命令 (Windows · Git Bash) |
| --- | --- | --- |
| SettingsModuleIT（反馈 + 版本轨迹） | 8 | `mvn.cmd -Pit test -Dit.test=SettingsModuleIT` |
| CapabilityModuleIT（插件与技能分析） | 19 | `mvn.cmd -Pit test -Dit.test=CapabilityModuleIT` |

> **平台说明**：Linux / PowerShell 跑同一命令，仅需把 `mvn.cmd` 替换为 `mvn`。`mvn -Pit` 会先 `package` 阶段跑，再执行 `failsafe:integration-test`，**profile 标识 `-Pit` 必须有**，否则不会跑 IT。

预期：`SettingsModuleIT: Tests run: 8, Failures: 0` → **BUILD SUCCESS**。

`SettingsModuleIT` 8 个场景：

| @Order | 场景 | 预期 |
|---|---|---|
| 1 | 仅草稿时 latest 返回 null | `data` 为 null |
| 2 | 发布版本 latest/列表标记/分节正确 | 三类分节 FEATURE→FIX→OTHER，安全 HTML，latest/newFlag=true |
| 3 | 重复版本号 | code `40901` |
| 4 | 版本号为空 | code `40001` |
| 5 | 反馈提交评分映射与持久化 | 5 星→`超级赞`，记录落库 |
| 6 | 反馈幂等同 fingerprint | `duplicated=true`、id 不变 |
| 8 | 反馈缺评分 | code `40001` |
| 9 | 反馈列表管理端 | total ≥ 1 |

> 该 profile 会顺带执行 `ReportFlowIT`，实测 3/3 也通过，属正常。

### 2.1 插件与技能分析模块（CapabilityModuleIT，19 例）

**分析端点总览**（前缀 `/api/v1/capability`，全 GET，Bearer 鉴权）：

| # | 端点 | 说明 |
| --- | --- | --- |
| 1 | `/overview` | 核心指标卡（4 块 + 四项环比） |
| 2 | `/top?metric=invokeCount\|userCount` | 使用热度 TOP10 |
| 3 | `/trend/install?metric=installGrowth\|installCount` | 安装趋势（柱数量 + 折线增长率） |
| 4 | `/trend/invoke` | 使用趋势（双 Y 轴） |
| 5 | `/distribution?metric=INSTALL_DIST\|INSTALL_TREND` | 本地安装分布 / 安装趋势切换 |
| 6 | `/detail?page=&size=&sortBy=&sortDir=` | 明细页（分页 + 排序） |
| 7 | `/detail/by-name?type=&name=` | 单条能力项完整明细 |
| 8 | `/tenants` | 租户下拉选项（首项「全部租户」） |

**客户端上传接口**（前缀 `/api/v1/capability/upload`，POST + JSON，Bearer 鉴权）：

| # | 端点 | 说明 | 必填 |
| --- | --- | --- | --- |
| 1 | `POST /upload/install` | 上报安装/卸载事件（自动注册能力目录） | `capCode`、`clientId`、`clientIp` |
| 2 | `POST /upload/invoke` | 上报调用事件（成功/失败、耗时、响应码） | `capCode`、`clientId`、`clientIp` |
| 3 | `POST /upload/used` | 上报「在用」快照 | `clientId`、`clientIp`、`items[].capCode` |
| 4 | `POST /upload/called` | 上报「调用中」快照 | `clientId`、`clientIp`、`items[].capCode` |

**数据模型（事件日志 · 分表）**：插件与技能各自独立建表，安装/调用按类型拆表，避免单表过大；所有表名以 `tbl_` 开头，列名以 `cap_` 前缀避开保留字。

- `tbl_plugin_info` / `tbl_skill_info`：原信息（`cap_code` 唯一，含 `cap_version`）。
- `tbl_plugin_install_log` / `tbl_skill_install_log`：安装/卸载事件。
- `tbl_plugin_invoke_log` / `tbl_skill_invoke_log`：调用事件。
- `tbl_plugin_client_usage` / `tbl_skill_client_usage`：客户端快照（`uk_client_cap(client_id, cap_code)`）。

请求 `type=PLUGIN|SKILL` 由 Mapper 片段 `infoTbl/installTbl/invokeTbl` 直接路由到对应分表；上传接口首次遇到未知 `capCode` 时按 `capKind` 自动 upsert 进信息表（`capName` 缺省取 `capCode`，`capVersion` 缺省取已有值/默认 `1.0.0`）。

---

## 3. 三个模块全量一键验证（推荐）

**Windows (Git Bash)：**
```bash
cd dsh-manager-backend
mvn.cmd -o test -Dtest=FeedbackServiceTest,ReleaseNoteServiceTest,VersionCompareUtilTest,ApiRateLimitInterceptorTest,DbRateCounterTest,DelegatingRateCounterTest,LocalRateCounterTest,RedisRateCounterTest,MarkdownRenderUtilTest
```

**Linux (bash) / Windows (PowerShell)：**
```bash
cd dsh-manager-backend
mvn -o test -Dtest=FeedbackServiceTest,ReleaseNoteServiceTest,VersionCompareUtilTest,ApiRateLimitInterceptorTest,DbRateCounterTest,DelegatingRateCounterTest,LocalRateCounterTest,RedisRateCounterTest,MarkdownRenderUtilTest
```

预期：`Tests run: 60, Failures: 0, Errors: 0, Skipped: 0` → **BUILD SUCCESS**。

---

## 4. 手工 curl 验证（全场景）

> 覆盖 5 个模块共 **87 个场景**（G 4 + 反馈 16 + 发版 15 + 限流 14 + 插件技能 21 + 埋点 13 + 通用异常 4）。每个场景给出可直接复制执行的 curl、预期 HTTP 状态码、预期响应体与校验点。
> 所有请求体已内联，不依赖外部 payload 文件。

### 4.0 环境变量（每个终端执行一次）

Git Bash：

```bash
# Windows (Git Bash) / Linux (bash) — 直接复制
BASE=http://127.0.0.1:8080
TOKEN=<OIDC_ACCESS_TOKEN>
```

PowerShell（先 `Remove-Item Alias:curl` 解除 Invoke-WebRequest 别名）：

```powershell
$BASE  = "http://127.0.0.1:8080"
$TOKEN = "<OIDC_ACCESS_TOKEN>"
```

### 4.0.1 鉴权矩阵（决定要不要带 Token）

| 路径前缀 | 所属模块 | 是否校验 Bearer Token |
|---|---|---|
| `/api/v1/auth/**` | 登录 | ❌ 不需要（唯一无鉴权入口） |
| `/api/v1/client/feedback/**` | 用户反馈 | ✅ 需要 |
| `/api/v1/client/release/**` | 发版轨迹 | ✅ 需要 |
| `/api/v1/capability/**` | 插件与技能 | ✅ 需要 |
| `/api/v1/track` 及 `/api/v1/track/**` | 埋点上报/配置拉取 | ✅ 需要 |
| `/api/v1/admin/rate-limit/**` | 限流配置 | ❌ 不需要（生产须由网关/内网隔离兜底） |
| `/api/v1/admin/track-config/**` | 埋点配置管理 | ❌ 不需要（生产须由网关/内网隔离兜底） |

> AuthFilter 只保护 `/api/v1/client/`、`/api/v1/capability/`、`/api/v1/track` 三个前缀（`/api/v1/track` 无尾斜杠，`startsWith` 匹配会同时覆盖 `/api/v1/track` 与 `/api/v1/track/config`）。`/api/v1/admin/**` 不在保护范围。

### 4.0.2 统一响应体与错误码

```json
{ "code": 0, "message": "success", "data": {} }
```

| code | message | HTTP | 触发场景 |
|---|---|---|---|
| 0 | success | 200 | 成功 |
| 1001 | 未找到 | 200 | capability 单条明细未命中 |
| 1002 | clientId 必填 / clientIp 必填 | 200 | capability 上传缺必填 |
| 40001 | 参数校验失败（带具体字段） | 200 | `@Valid` 失败、业务参数非法 |
| 40101 | 鉴权失败 | 200 | Token 缺失/无效、登录失败 |
| 40403 | 版本不存在或已删除: id=x | 200 | release 目标不存在 |
| 40404 | 反馈不存在: id=x | 200 | feedback 目标不存在 |
| 40901 | 版本号已存在: x | 200 | release 版本号重复 |
| 42901 | 请求过于频繁，请稍后再试 | **429** | 命中限流规则 |
| 50001 | 服务内部错误 | 200 | 未捕获异常 |

> 除 429 之外，所有响应（含业务错误）HTTP 状态均为 200，靠 `code` 判定成败。响应体中的 `id`、时间戳、IP 等动态值用 `<...>` 占位；场景间有数据依赖时按顺序取返回的 `id` 替换。

---

### 4.1 鉴权与连通性（G-01 ~ G-04）

#### G-01 登录获取 token

```bash
curl -s -X POST "$BASE/api/v1/auth/login" \
  -H "Content-Type: application/json" \
  -d '{"username":"admin","password":"<DSH_OIDC_BOOTSTRAP_PASSWORD>"}'
```

**预期** HTTP 200

```json
{ "code": 0, "message": "success", "data": { "token": "<OIDC_ACCESS_TOKEN>" } }
```

**校验点**：`data.token` 与 `$TOKEN` 一致；该 token 是所有受保护接口的共享凭据。

#### G-02 登录失败（密码错误）

```bash
curl -s -X POST "$BASE/api/v1/auth/login" \
  -H "Content-Type: application/json" \
  -d '{"username":"admin","password":"wrong-pwd"}'
```

**预期** HTTP 200

```json
{ "code": 40101, "message": "用户名或密码错误", "data": null }
```

#### G-03 缺失 Authorization 头

```bash
curl -s -X POST "$BASE/api/v1/client/release/list" \
  -H "Content-Type: application/json" -d '{}'
```

**预期** HTTP 200

```json
{ "code": 40101, "message": "缺失请求头 Authorization: Bearer <token>", "data": null }
```

**校验点**：HTTP 仍是 200，不是 401；`message` 精确匹配。

#### G-04 无效 token

```bash
curl -s -X POST "$BASE/api/v1/client/release/list" \
  -H "Authorization: Bearer bad-token" \
  -H "Content-Type: application/json" -d '{}'
```

**预期** HTTP 200

```json
{ "code": 40101, "message": "无效的 token", "data": null }
```

---

### 4.2 用户反馈 `/api/v1/client/feedback`（FB-01 ~ FB-16）

全部需要 `-H "Authorization: Bearer $TOKEN"`。

#### FB-01 提交反馈（最小字段，仅评分）

```bash
curl -s -X POST "$BASE/api/v1/client/feedback/submit" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"rating":5,"content":"整体体验不错，希望增加深色主题","source":"WEB","clientVersion":"1.4.2","fingerprint":"fp-curl-min-001","userId":"u_1002","userName":"李四"}'
```

**预期** HTTP 200

```json
{ "code": 0, "message": "success", "data": { "id": 101, "duplicated": false, "createTime": "2026-09-03 09:20:15" } }
```

**校验点**：`duplicated=false`；`source` 缺省为 `WEB`。

#### FB-02 提交反馈（完整字段 + 低分 + 问题类型）

```bash
curl -s -X POST "$BASE/api/v1/client/feedback/submit" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"rating":2,"content":"客户端启动偶发卡顿，切换会话时界面卡死约 2 秒","issueTypes":["PERF_SLOW","UI_UX"],"contact":"13800000000","clientVersion":"1.4.2","source":"CLIENT","envInfo":"Windows 11 / 1920x1080 / UA: dsh-client/1.4.2","fingerprint":"fp-curl-full-001","userId":"u_1001","userName":"张三","department":"研发中心","tenantId":"t_001"}'
```

**预期** HTTP 200

```json
{ "code": 0, "message": "success", "data": { "id": 102, "duplicated": false, "createTime": "2026-09-03 09:21:00" } }
```

**校验点**：随后 FB-11 详情中 `ratingLabel="不满意"`、`issueTypes=["PERF_SLOW","UI_UX"]`、`issueTypeLabels="卡顿性能,界面体验"`、`source="CLIENT"`、`status="PENDING"`、`ip` 为客户端 IP（`X-Forwarded-For` 首段优先）。

#### FB-03 幂等：同 fingerprint 重复提交（30 分钟窗口内）

```bash
curl -s -X POST "$BASE/api/v1/client/feedback/submit" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"rating":2,"content":"重复提交测试：内容不同但 fingerprint 相同","issueTypes":["OTHER"],"contact":"13800000000","clientVersion":"1.4.2","source":"CLIENT","envInfo":"Windows 11 / 1920x1080","fingerprint":"fp-curl-full-001","userId":"u_1001","userName":"张三","department":"研发中心","tenantId":"t_001"}'
```

**预期** HTTP 200

```json
{ "code": 0, "message": "success", "data": { "id": 102, "duplicated": true, "createTime": "2026-09-03 09:21:00" } }
```

**校验点**：`id` **必须等于** FB-02 返回的 102；`duplicated=true`；`createTime` 是首次提交时间；DB 未新增记录。

#### FB-04 无 fingerprint：每次生成新记录

```bash
for i in 1 2; do
  curl -s -X POST "$BASE/api/v1/client/feedback/submit" \
    -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
    -d "{\"rating\":4,\"source\":\"WEB\"}"; echo;
done
```

**预期** HTTP 200 × 2，两条 `duplicated=false` 且 `id` 不同。

**校验点**：服务端为缺失 fingerprint 的请求生成 UUID，失去去重能力但不报错。

#### FB-05 参数校验：rating 缺失

```bash
curl -s -X POST "$BASE/api/v1/client/feedback/submit" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"content":"没有评分"}'
```

**预期** HTTP 200

```json
{ "code": 40001, "message": "rating 不能为空", "data": null }
```

#### FB-06 参数校验：rating 越界（0 / 6）

```bash
curl -s -X POST "$BASE/api/v1/client/feedback/submit" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"rating":6}'
```

**预期** HTTP 200

```json
{ "code": 40001, "message": "rating 评分范围为 1~5", "data": null }
```

**校验点**：`rating=0` 同样返回 40001。

#### FB-07 参数校验：content 超长（>500）

```bash
curl -s -X POST "$BASE/api/v1/client/feedback/submit" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d "{\"rating\":3,\"content\":\"$(printf '长%.0s' $(seq 1 501))\"}"
```

**预期** HTTP 200

```json
{ "code": 40001, "message": "content 长度不能超过 500", "data": null }
```

#### FB-08 参数校验：未知问题类型

```bash
curl -s -X POST "$BASE/api/v1/client/feedback/submit" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"rating":2,"issueTypes":["NOT_A_TYPE"]}'
```

**预期** HTTP 200

```json
{ "code": 40001, "message": "未知的问题类型: NOT_A_TYPE", "data": null }
```

**校验点**：合法取值为 `CRASH / PERF_SLOW / FUNCTION_ERROR / DATA_ERROR / UI_UX / OTHER`。

#### FB-09 参数校验：请求体非法 JSON

```bash
curl -s -X POST "$BASE/api/v1/client/feedback/submit" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"rating":'
```

**预期** HTTP 200

```json
{ "code": 40001, "message": "请求体缺失或格式错误", "data": null }
```

#### FB-10 列表查询（默认分页，空条件）

```bash
curl -s -X POST "$BASE/api/v1/client/feedback/list" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d '{}'
```

**预期** HTTP 200

```json
{
  "code": 0, "message": "success",
  "data": {
    "list": [
      { "id": 102, "rating": 2, "ratingLabel": "不满意",
        "content": "客户端启动偶发卡顿…", "issueTypes": ["PERF_SLOW", "UI_UX"],
        "issueTypeLabels": "卡顿性能,界面体验", "contact": "13800000000",
        "clientVersion": "1.4.2", "source": "CLIENT", "envInfo": "Windows 11 / 1920x1080 / UA: dsh-client/1.4.2",
        "ip": "127.0.0.1", "userId": "u_1001", "userName": "张三", "department": "研发中心",
        "tenantId": "t_001", "status": "PENDING", "statusLabel": "待处理",
        "createTime": "2026-09-03 09:21:00", "updateTime": "2026-09-03 09:21:00" }
    ],
    "total": 4, "page": 1, "size": 20
  }
}
```

**校验点**：`list` 按 `create_time` 倒序；缺省 `page=1`、`size=20`。

#### FB-11 列表查询（组合筛选）

```bash
curl -s -X POST "$BASE/api/v1/client/feedback/list" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"rating":2,"status":"PENDING","source":"CLIENT","keyword":"卡顿","startTime":"2026-09-01 00:00:00","endTime":"2026-09-30 23:59:59","page":1,"size":10}'
```

**预期** HTTP 200，`data.list` 只含 `rating=2` 且 `status=PENDING` 且 `source=CLIENT` 且内容/联系方式/用户名命中「卡顿」且在时间区间内的记录；`data.page=1`、`data.size=10`。

**校验点**：`keyword` 模糊匹配 `content / contact / userName` 三列。

#### FB-12 列表分页参数越界

```bash
curl -s -X POST "$BASE/api/v1/client/feedback/list" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"page":1,"size":101}'
```

**预期** HTTP 200

```json
{ "code": 40001, "message": "size 必须在 1~100 之间", "data": null }
```

`{"page":0}` 预期：

```json
{ "code": 40001, "message": "page 必须 ≥ 1", "data": null }
```

#### FB-13 统计概览（与列表同条件）

```bash
curl -s -X POST "$BASE/api/v1/client/feedback/summary" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"rating":2,"status":"PENDING","source":"CLIENT","keyword":"卡顿","startTime":"2026-09-01 00:00:00","endTime":"2026-09-30 23:59:59"}'
```

**预期** HTTP 200

```json
{ "code": 0, "message": "success", "data": { "total": 1, "avgRating": 2.0, "pendingCount": 1, "processingCount": 0, "doneCount": 0, "lowRatingCount": 1 } }
```

**校验点**：`avgRating` 保留 1 位小数；`lowRatingCount` 统计评分 ≤ 2；空数据全为 0 且不返回 null。

#### FB-14 详情（存在 / 不存在）

```bash
curl -s -X POST "$BASE/api/v1/client/feedback/detail/102" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json"

curl -s -X POST "$BASE/api/v1/client/feedback/detail/99999999" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json"
```

**预期** 第一条 HTTP 200，`data` 为 `FeedbackVO`；第二条 HTTP 200

```json
{ "code": 40404, "message": "反馈不存在: id=99999999", "data": null }
```

#### FB-15 状态流转 PENDING → PROCESSING → DONE

```bash
curl -s -X POST "$BASE/api/v1/client/feedback/status/102" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d '{"status":"PROCESSING"}'

curl -s -X POST "$BASE/api/v1/client/feedback/status/102" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d '{"status":"DONE"}'
```

**预期** 两次均 HTTP 200 返回更新后的 `FeedbackVO`，`statusLabel` 分别为「处理中」「已处理」。

**校验点**：允许任意状态间双向调整；`updateTime` 被刷新，`createTime` 不变。

#### FB-16 状态流转异常：空状态 / 非法状态 / 记录不存在

```bash
curl -s -X POST "$BASE/api/v1/client/feedback/status/102" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d '{"status":""}'

curl -s -X POST "$BASE/api/v1/client/feedback/status/102" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d '{"status":"CLOSED"}'

curl -s -X POST "$BASE/api/v1/client/feedback/status/99999999" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d '{"status":"DONE"}'
```

**预期** 依次为：

```json
{ "code": 40001, "message": "status 处理状态不能为空", "data": null }
{ "code": 40001, "message": "未知的处理状态: CLOSED", "data": null }
{ "code": 40404, "message": "反馈不存在: id=99999999", "data": null }
```

---

### 4.3 发版轨迹 `/api/v1/client/release`（RL-01 ~ RL-15）

全部需要 Bearer Token。列表默认只返回 `PUBLISHED`，管理端需显式 `includeDraft=true`。

#### RL-01 创建草稿（publishNow=false）

```bash
curl -s -X POST "$BASE/api/v1/client/release/create" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"version":"9.9.0-curl-draft","title":"CURL 验证用草稿版本","releaseDate":"2026-09-03","contentMd":"## 新增功能\n- 支持 **批量导出** 会话明细\n- 新增插件与技能分析页\n\n## 修复\n- 修复心跳超时误判导致会话提前置为 TIMEOUT\n","publishNow":false}'
```

**预期** HTTP 200

```json
{
  "code": 0, "message": "success",
  "data": {
    "id": 21, "version": "9.9.0-curl-draft", "title": "CURL 验证用草稿版本",
    "releaseDate": "2026-09-03", "publishTime": null,
    "status": "DRAFT", "statusLabel": "草稿", "latest": false, "newFlag": false,
    "sections": [
      { "key": "FEATURE", "label": "新增功能", "items": ["支持 **批量导出** 会话明细", "新增插件与技能分析页"] },
      { "key": "FIX", "label": "修复", "items": ["修复心跳超时误判导致会话提前置为 TIMEOUT"] },
      { "key": "OTHER", "label": "其他变动", "items": [] }
    ],
    "contentHtml": "<h2>新增功能</h2><ul><li>支持 <strong>批量导出</strong> 会话明细</li>…</ul>",
    "createBy": "admin", "updateBy": "admin",
    "createTime": "2026-09-03 09:30:00", "updateTime": "2026-09-03 09:30:00"
  }
}
```

**校验点**：`publishTime=null`、`status=DRAFT`、`latest=false`；`sections` 固定 3 节；`contentHtml` 已安全净化。记录 `id` 为 `<DRAFT_ID>`。

#### RL-02 创建并立即发布

```bash
curl -s -X POST "$BASE/api/v1/client/release/create" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"version":"9.9.1-curl-publish","title":"CURL 验证用发布版本","releaseDate":"2026-09-03","contentMd":"## 新增功能\n- 限流配置可视化维护（规则增删改 + 兜底设置）\n\n## 修复\n- 修复版本列表排序在版本号含后缀时异常\n","publishNow":true}'
```

**预期** HTTP 200，`data` 中：

```json
"status": "PUBLISHED", "statusLabel": "已发布", "publishTime": "2026-09-03 09:31:00",
"newFlag": true, "latest": true
```

**校验点**：`newFlag=true`（发布时间在 14 天内）；记 `id` 为 `<PUB_ID>`。

#### RL-03 版本号重复 → 40901

```bash
curl -s -X POST "$BASE/api/v1/client/release/create" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"version":"9.9.1-curl-publish","title":"CURL 验证用发布版本","releaseDate":"2026-09-03","contentMd":"## 新增功能\n- 限流配置可视化维护\n","publishNow":true}'
```

**预期** HTTP 200

```json
{ "code": 40901, "message": "版本号已存在: 9.9.1-curl-publish", "data": null }
```

#### RL-04 参数校验：version / contentMd 为空、releaseDate 格式错误

```bash
curl -s -X POST "$BASE/api/v1/client/release/create" -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" -d '{"version":"","contentMd":"x"}'

curl -s -X POST "$BASE/api/v1/client/release/create" -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" -d '{"version":"1.0.0","contentMd":""}'

curl -s -X POST "$BASE/api/v1/client/release/create" -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" -d '{"version":"1.0.0-curl","contentMd":"x","releaseDate":"2026/09/03"}'
```

**预期** 依次为：

```json
{ "code": 40001, "message": "version 不能为空", "data": null }
{ "code": 40001, "message": "contentMd 不能为空", "data": null }
{ "code": 40001, "message": "releaseDate 格式应为 yyyy-MM-dd", "data": null }
```

#### RL-05 列表：默认只返回已发布

```bash
curl -s -X POST "$BASE/api/v1/client/release/list" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d '{}'
```

**预期** HTTP 200，`data.list` 仅 `status=PUBLISHED`；`9.9.0-curl-draft` **不在**列表中；第一条 `latest=true`。

#### RL-06 列表：includeDraft=true 含草稿与下线

```bash
curl -s -X POST "$BASE/api/v1/client/release/list" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"includeDraft":true,"page":1,"size":50}'
```

**预期** HTTP 200，`list` 含 `DRAFT`（9.9.0-curl-draft），且草稿项 `latest=false`。

#### RL-07 列表：关键词 / 状态 / 时间区间筛选

```bash
curl -s -X POST "$BASE/api/v1/client/release/list" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"keyword":"9.9.1","status":"PUBLISHED","includeDraft":true,"startTime":"2026-09-01","endTime":"2026-09-30 23:59:59","page":1,"size":20}'
```

**预期** HTTP 200，`total=1`，命中 `9.9.1-curl-publish`。

**校验点**：`keyword` 匹配 `version` 与 `title`；时间按 `publish_time` 过滤；时间格式非法时返回 40001；`size=101` → 40001。

#### RL-08 最新版本（前端红点检测）

```bash
curl -s -X POST "$BASE/api/v1/client/release/latest" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json"
```

**预期**（存在已发布版本）HTTP 200

```json
{ "code": 0, "message": "success", "data": { "id": 22, "version": "9.9.1-curl-publish", "latest": true, "newFlag": true } }
```

**预期**（库中无任何已发布版本）`"data": null`。

**校验点**：该接口走 Redis 缓存（TTL 10m），写操作后主动 evict。

#### RL-09 详情（存在 / 不存在）

```bash
curl -s -X POST "$BASE/api/v1/client/release/detail/<PUB_ID>" -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json"
curl -s -X POST "$BASE/api/v1/client/release/detail/99999999" -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json"
```

**预期** 第一条返回完整 `ReleaseNoteVO`；第二条：

```json
{ "code": 40403, "message": "版本不存在或已删除: id=99999999", "data": null }
```

#### RL-10 发布草稿（幂等）

```bash
curl -s -X POST "$BASE/api/v1/client/release/publish/<DRAFT_ID>" -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json"
curl -s -X POST "$BASE/api/v1/client/release/publish/<DRAFT_ID>" -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json"
```

**预期** 两次均 HTTP 200 且 `status=PUBLISHED`，**第二次 `publishTime` 与第一次完全相同**（幂等）。

#### RL-11 编辑版本（保持发布态 + 草稿转发布）

```bash
curl -s -X POST "$BASE/api/v1/client/release/update/<DRAFT_ID>" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"version":"9.9.0-curl-draft","title":"CURL 验证用草稿版本（已修订）","releaseDate":"2026-09-04","contentMd":"## 新增功能\n- 支持 **批量导出** 会话明细（修订：支持按时间范围导出）\n\n## 其他变动\n- 优化版本列表加载性能\n","publishNow":true}'
```

**预期** HTTP 200，`data.title` 已更新、`status=PUBLISHED`、`publishTime` 为 RL-10 写入的时间（已发布版本编辑后仍 PUBLISHED 且不刷新发布时间）。

#### RL-12 编辑时版本号冲突 / 版本不存在

```bash
curl -s -X POST "$BASE/api/v1/client/release/update/<DRAFT_ID>" -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" -d '{"version":"9.9.1-curl-publish","contentMd":"x"}'

curl -s -X POST "$BASE/api/v1/client/release/update/99999999" -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" -d '{"version":"x.y.z","contentMd":"x"}'
```

**预期**

```json
{ "code": 40901, "message": "版本号已存在: 9.9.1-curl-publish", "data": null }
{ "code": 40403, "message": "版本不存在或已删除: id=99999999", "data": null }
```

**校验点**：编辑自身（`version` 不变）不会误报冲突。

#### RL-13 下线版本

```bash
curl -s -X POST "$BASE/api/v1/client/release/offline/<DRAFT_ID>" -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json"
```

**预期** HTTP 200，`status=OFFLINE`、`statusLabel="已下线"`，`publishTime` **保留**。

#### RL-14 逻辑删除

```bash
curl -s -X POST "$BASE/api/v1/client/release/delete/<DRAFT_ID>" -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json"
curl -s -X POST "$BASE/api/v1/client/release/detail/<DRAFT_ID>" -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json"
curl -s -X POST "$BASE/api/v1/client/release/delete/<DRAFT_ID>" -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json"
```

**预期** 依次为：

```json
{ "code": 0, "message": "success", "data": null }
{ "code": 40403, "message": "版本不存在或已删除: id=21", "data": null }
{ "code": 40403, "message": "版本不存在或已删除: id=21", "data": null }
```

**校验点**：删除后版本号被释放——再次 `create` 同版本号应成功（历史记录仍在库中，仅逻辑删除）。

#### RL-15 大数据量分页与排序

```bash
curl -s -X POST "$BASE/api/v1/client/release/list" -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" -d '{"includeDraft":true,"page":2,"size":2}'
```

**预期** HTTP 200，`data.page=2`、`data.size=2`；`list` 与第 1 页无重叠且整体按版本倒序。

---

### 4.4 限流配置 `/api/v1/admin/rate-limit`（LT-01 ~ LT-14）

> **该前缀不需要 Token**。⚠️ **高危提示**：切勿创建 `pathPattern=/api/**` 的规则，否则会把自己锁在外面（届时只能直连 DB 删除 `DELETE FROM tbl_api_rate_limit WHERE dsh_path_pattern='/api/**';`）。

#### LT-01 读取兜底设置

```bash
curl -s -X POST "$BASE/api/v1/admin/rate-limit/setting/get" -H "Content-Type: application/json"
```

**预期** HTTP 200

```json
{ "code": 0, "message": "success", "data": { "id": 1, "fallback": "DB", "nodeCount": 1, "local": false, "createTime": "…", "updateTime": "…" } }
```

#### LT-02 修改兜底设置（LOCAL + 2 节点）

```bash
curl -s -X POST "$BASE/api/v1/admin/rate-limit/setting/save" \
  -H "Content-Type: application/json" -d '{"fallback":"LOCAL","nodeCount":2}'
```

**预期** HTTP 200，`data.fallback="LOCAL"`、`nodeCount=2`、`local=true`。

**校验点**：`LOCAL` 模式下单机限额 = `ceil(limitCount / nodeCount)`。验证后建议改回 `{"fallback":"DB","nodeCount":1}`。

#### LT-03 兜底设置参数校验

```bash
curl -s -X POST "$BASE/api/v1/admin/rate-limit/setting/save" -H "Content-Type: application/json" -d '{"fallback":"REDIS","nodeCount":1}'
curl -s -X POST "$BASE/api/v1/admin/rate-limit/setting/save" -H "Content-Type: application/json" -d '{"fallback":"DB","nodeCount":0}'
curl -s -X POST "$BASE/api/v1/admin/rate-limit/setting/save" -H "Content-Type: application/json" -d '{"nodeCount":1}'
```

**预期** 依次为：

```json
{ "code": 40001, "message": "兜底类型非法，应为 DB / LOCAL", "data": null }
{ "code": 40001, "message": "nodeCount 机器个数至少 1", "data": null }
{ "code": 40001, "message": "fallback 兜底类型不能为空", "data": null }
```

#### LT-04 规则列表（初始为空）

```bash
curl -s -X POST "$BASE/api/v1/admin/rate-limit/list" -H "Content-Type: application/json"
```

**预期** HTTP 200，`"data": []`。

#### LT-05 创建规则（IP 维度，5 次 / 60 秒）

```bash
curl -s -X POST "$BASE/api/v1/admin/rate-limit/create" \
  -H "Content-Type: application/json" \
  -d '{"name":"反馈提交-IP限流","pathPattern":"/api/v1/client/feedback/submit","scope":"IP","limitCount":5,"windowSeconds":60,"enabled":true}'
```

**预期** HTTP 200，`data` 含 `id`（记作 `<RULE_ID>`）、`scope="IP"`、`limitCount=5`、`enabled=1`。创建后**无需重启**即生效。

#### LT-06 创建规则参数校验

```bash
curl -s -X POST "$BASE/api/v1/admin/rate-limit/create" -H "Content-Type: application/json" \
  -d '{"name":"x","pathPattern":"/api/v1/client/feedback/submit","scope":"USER","limitCount":5,"windowSeconds":60}'

curl -s -X POST "$BASE/api/v1/admin/rate-limit/create" -H "Content-Type: application/json" \
  -d '{"name":"x","pathPattern":"api/v1/client/feedback/submit","scope":"IP","limitCount":5,"windowSeconds":60}'

curl -s -X POST "$BASE/api/v1/admin/rate-limit/create" -H "Content-Type: application/json" \
  -d '{"name":"x","pathPattern":"/api/v1/x","scope":"IP","limitCount":0,"windowSeconds":60}'

curl -s -X POST "$BASE/api/v1/admin/rate-limit/create" -H "Content-Type: application/json" \
  -d '{"name":"x","pathPattern":"/api/v1/x","scope":"IP","limitCount":5,"windowSeconds":90000}'
```

**预期** 依次为：

```json
{ "code": 40001, "message": "限流维度非法，应为 IP/TOKEN/CLIENT/GLOBAL", "data": null }
{ "code": 40001, "message": "路径匹配必须以 / 开头", "data": null }
{ "code": 40001, "message": "limitCount 限流次数至少 1", "data": null }
{ "code": 40001, "message": "windowSeconds 限流窗口至多 1 天", "data": null }
```

**校验点**：合法 scope 为 `IP / TOKEN / CLIENT / GLOBAL / API`。

#### LT-07 路径重复 → 40001

```bash
curl -s -X POST "$BASE/api/v1/admin/rate-limit/create" \
  -H "Content-Type: application/json" \
  -d '{"name":"反馈提交-IP限流","pathPattern":"/api/v1/client/feedback/submit","scope":"IP","limitCount":5,"windowSeconds":60,"enabled":true}'
```

**预期** HTTP 200

```json
{ "code": 40001, "message": "该路径匹配已存在", "data": null }
```

#### LT-08 限流生效验证（核心场景）

```bash
for i in $(seq 1 6); do
  code=$(curl -s -o /tmp/rl_body_$i.json -w "%{http_code}" -X POST "$BASE/api/v1/client/feedback/submit" \
    -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
    -d "{\"rating\":5,\"content\":\"限流验证 $i\"}")
  echo "第 $i 次 -> HTTP $code : $(cat /tmp/rl_body_$i.json)"
done
```

**预期**

```
第 1 次 -> HTTP 200 : {"code":0,"message":"success","data":{"id":…,"duplicated":false,…}}
第 2 次 -> HTTP 200 : {"code":0,…}
第 3 次 -> HTTP 200 : {"code":0,…}
第 4 次 -> HTTP 200 : {"code":0,…}
第 5 次 -> HTTP 200 : {"code":0,…}
第 6 次 -> HTTP 429 : {"code":42901,"message":"请求过于频繁，请稍后再试","data":null}
```

**校验点**：前 5 次成功、第 6 次 **HTTP 429**（唯一非 200）；计数键 = `dsh:ratelimit:{ruleId}:{ip}:{pathPattern}`，不同 API 独立计数；等待 60 秒窗口过期后恢复。

#### LT-09 CLIENT 维度验证（不同 X-Client-Id 独立计数）

先删除 LT-05 的 IP 规则，再创建 CLIENT 维度规则：

```bash
curl -s -X POST "$BASE/api/v1/admin/rate-limit/create" \
  -H "Content-Type: application/json" \
  -d '{"name":"反馈提交-客户端限流","pathPattern":"/api/v1/client/feedback/submit","scope":"CLIENT","limitCount":2,"windowSeconds":60,"enabled":true}'
```

```bash
for cid in C1 C2; do
  for i in 1 2 3; do
    code=$(curl -s -o /dev/null -w "%{http_code}" -X POST "$BASE/api/v1/client/feedback/submit" \
      -H "Authorization: Bearer $TOKEN" -H "X-Client-Id: $cid" -H "Content-Type: application/json" \
      -d "{\"rating\":5,\"content\":\"client $cid - $i\"}")
    echo "clientId=$cid 第 $i 次 -> HTTP $code"
  done
done
```

**预期**

```
clientId=C1 第 1 次 -> HTTP 200
clientId=C1 第 2 次 -> HTTP 200
clientId=C1 第 3 次 -> HTTP 429      # 限额 2 次/60 秒
clientId=C2 第 1 次 -> HTTP 200      # 新维度，计数独立
clientId=C2 第 2 次 -> HTTP 200
clientId=C2 第 3 次 -> HTTP 429
```

**校验点**：不带 `X-Client-Id` 时降级按 IP 计数。

#### LT-10 停用规则（enabled=false）→ 不再限流

```bash
curl -s -X POST "$BASE/api/v1/admin/rate-limit/update/<RULE_ID>" \
  -H "Content-Type: application/json" \
  -d '{"name":"反馈提交-IP限流（停用）","pathPattern":"/api/v1/client/feedback/submit","scope":"IP","limitCount":5,"windowSeconds":60,"enabled":false}'
```

**预期** HTTP 200，`data.enabled=0`。连续调用 10 次 submit **全部 HTTP 200**。

#### LT-11 重新启用 + 手动刷新缓存

```bash
curl -s -X POST "$BASE/api/v1/admin/rate-limit/update/<RULE_ID>" \
  -H "Content-Type: application/json" \
  -d '{"name":"反馈提交-IP限流","pathPattern":"/api/v1/client/feedback/submit","scope":"IP","limitCount":5,"windowSeconds":60,"enabled":true}'

curl -s -X POST "$BASE/api/v1/admin/rate-limit/refresh" -H "Content-Type: application/json"
```

**预期** 第一条 `data.enabled=1`；第二条 `{ "code": 0, "message": "success", "data": null }`。

#### LT-12 删除规则 → 恢复不限流

```bash
curl -s -X POST "$BASE/api/v1/admin/rate-limit/delete/<RULE_ID>" -H "Content-Type: application/json"
```

**预期** HTTP 200，`{ "code": 0, "message": "success", "data": null }`。随后连续 10 次 submit 全部 HTTP 200。

#### LT-13 规则不存在（update / delete）

```bash
curl -s -X POST "$BASE/api/v1/admin/rate-limit/update/99999999" -H "Content-Type: application/json" \
  -d '{"name":"n","pathPattern":"/api/v1/none","scope":"IP","limitCount":1,"windowSeconds":60}'

curl -s -X POST "$BASE/api/v1/admin/rate-limit/delete/99999999" -H "Content-Type: application/json"
```

**预期** 均为 HTTP 200

```json
{ "code": 40001, "message": "规则不存在", "data": null }
```

#### LT-14 规则优先级：具体路径优先于通配

```bash
# 1) 通配规则：/api/v1/client/**  1 次/60 秒
curl -s -X POST "$BASE/api/v1/admin/rate-limit/create" -H "Content-Type: application/json" \
  -d '{"name":"客户端接口-全局兜底","pathPattern":"/api/v1/client/**","scope":"IP","limitCount":1,"windowSeconds":60,"enabled":true}'

# 2) 具体规则：/api/v1/client/release/list  10 次/60 秒
curl -s -X POST "$BASE/api/v1/admin/rate-limit/create" -H "Content-Type: application/json" \
  -d '{"name":"版本列表-放宽","pathPattern":"/api/v1/client/release/list","scope":"IP","limitCount":10,"windowSeconds":60,"enabled":true}'
```

```bash
for i in 1 2 3; do
  echo -n "release/list 第 $i 次 -> HTTP "
  curl -s -o /dev/null -w "%{http_code}\n" -X POST "$BASE/api/v1/client/release/list" \
    -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d '{}'
done
```

**预期**：3 次全部 **HTTP 200**（命中 10 次的宽松规则）。**校验点**：匹配按「路径匹配串长度倒序」，长模式优先。

---

### 4.5 插件与技能 `/api/v1/capability`（CP-01 ~ CP-20）

上传接口在 `/api/v1/capability/upload/**`（POST），分析接口在 `/api/v1/capability/**`（GET）。**全部需要 Bearer Token**。

#### CP-01 上报插件安装成功

```bash
curl -s -X POST "$BASE/api/v1/capability/upload/install" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"capCode":"dsh-wall-notifier","capName":"Wall 通知插件","capKind":"PLUGIN","capVersion":"0.1.5","installAction":1,"installStatus":1,"installTime":"2026-09-03 09:00:00","tenantId":"t_001","userId":"u_1001","userName":"张三","clientId":"MAC-CURL-0001","clientIp":"10.0.0.1"}'
```

**预期** HTTP 200，`{ "code": 0, "message": "success", "data": null }`。

**校验点**：`cap_code` 不存在时自动注册进目录表（`tbl_plugin_info`）。

#### CP-02 上报技能安装失败（installStatus=0）

```bash
curl -s -X POST "$BASE/api/v1/capability/upload/install" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"capCode":"skill-excel-report","capName":"Excel 报表技能","capKind":"SKILL","capVersion":"1.2.0","installAction":1,"installStatus":0,"installTime":"2026-09-03 09:05:00","tenantId":"t_001","userId":"u_1001","userName":"张三","clientId":"MAC-CURL-0001","clientIp":"10.0.0.1"}'
```

**预期** HTTP 200，`code=0`。**校验点**：`tbl_skill_install_log.install_status=0`。

#### CP-03 上报卸载（installAction=0）

```bash
curl -s -X POST "$BASE/api/v1/capability/upload/install" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"capCode":"skill-excel-report","capName":"Excel 报表技能","capKind":"SKILL","capVersion":"1.2.0","installAction":0,"installStatus":1,"installTime":"2026-09-03 09:05:00","uninstallTime":"2026-09-03 09:30:00","tenantId":"t_001","userId":"u_1001","userName":"张三","clientId":"MAC-CURL-0001","clientIp":"10.0.0.1"}'
```

**预期** HTTP 200，`code=0`。**校验点**：`ins_op=0`、`uninstall_time` 落库。

#### CP-04 上传校验：缺少 clientId / clientIp

```bash
curl -s -X POST "$BASE/api/v1/capability/upload/install" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"capCode":"x-plugin","capKind":"PLUGIN","clientIp":"10.0.0.1"}'

curl -s -X POST "$BASE/api/v1/capability/upload/install" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"capCode":"x-plugin","capKind":"PLUGIN","clientId":"MAC-CURL-0001"}'
```

**预期** 依次为 HTTP 200

```json
{ "code": 1002, "message": "clientId 必填", "data": null }
{ "code": 1002, "message": "clientIp 必填", "data": null }
```

#### CP-05 上报调用成功

```bash
curl -s -X POST "$BASE/api/v1/capability/upload/invoke" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"capCode":"dsh-wall-notifier","capName":"Wall 通知插件","capKind":"PLUGIN","capVersion":"0.1.5","invokeStatus":1,"durationMs":238,"responseCode":"200","invokeTime":"2026-09-03 09:10:00","tenantId":"t_001","userId":"u_1001","userName":"张三","clientId":"MAC-CURL-0001","clientIp":"10.0.0.1"}'
```

**预期** HTTP 200，`code=0`。**校验点**：`duration_ms=238`、`response_code=200` 落库。

#### CP-06 上报调用失败（invokeStatus=0 / 500）

```bash
curl -s -X POST "$BASE/api/v1/capability/upload/invoke" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"capCode":"dsh-wall-notifier","capName":"Wall 通知插件","capKind":"PLUGIN","capVersion":"0.1.5","invokeStatus":0,"durationMs":5000,"responseCode":"500","invokeTime":"2026-09-03 09:15:00","tenantId":"t_001","userId":"u_1001","userName":"张三","clientId":"MAC-CURL-0001","clientIp":"10.0.0.1"}'
```

**预期** HTTP 200，`code=0`。

#### CP-07 上报「在用」快照（used）

```bash
curl -s -X POST "$BASE/api/v1/capability/upload/used" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"clientId":"MAC-CURL-0001","clientIp":"10.0.0.1","tenantId":"t_001","userId":"u_1001","userName":"张三","items":[{"capCode":"dsh-wall-notifier","capKind":"PLUGIN","capVersion":"0.1.5"},{"capCode":"skill-excel-report","capKind":"SKILL","capVersion":"1.2.0"}]}'
```

**预期** HTTP 200，`code=0`。**校验点**：该客户端的 `used` 标记按清单 upsert 置 1、**清单外置 0**。

#### CP-08 上报「调用中」快照（called）

```bash
curl -s -X POST "$BASE/api/v1/capability/upload/called" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"clientId":"MAC-CURL-0001","clientIp":"10.0.0.1","tenantId":"t_001","userId":"u_1001","userName":"张三","items":[{"capCode":"dsh-wall-notifier","capKind":"PLUGIN","capVersion":"0.1.5"}]}'
```

**预期** HTTP 200，`code=0`。**校验点**：`called` 与 `used` 相互独立；本次只含插件，技能表 `called` 全部归零。

#### CP-09 批量造数据（便于趋势图有内容）

```bash
for i in $(seq 1 5); do
  curl -s -o /dev/null -X POST "$BASE/api/v1/capability/upload/invoke" \
    -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
    -d "{\"capCode\":\"dsh-wall-notifier\",\"capKind\":\"PLUGIN\",\"invokeStatus\":1,\"durationMs\":$((100+i*20)),\"responseCode\":\"200\",\"clientId\":\"MAC-CURL-000$i\",\"clientIp\":\"10.0.0.$i\",\"tenantId\":\"t_001\",\"userId\":\"u_100$i\"}"
done
```

**预期** 5 次全部 `code=0`。

#### CP-10 分析接口鉴权：无 token

```bash
curl -s "$BASE/api/v1/capability/overview"
```

**预期** HTTP 200

```json
{ "code": 40101, "message": "缺失请求头 Authorization: Bearer <token>", "data": null }
```

#### CP-11 核心指标卡 overview

```bash
curl -s "$BASE/api/v1/capability/overview?type=PLUGIN&rangeDays=7" -H "Authorization: Bearer $TOKEN"
curl -s "$BASE/api/v1/capability/overview?type=SKILL&rangeDays=30" -H "Authorization: Bearer $TOKEN"
curl -s "$BASE/api/v1/capability/overview?type=PLUGIN&startTime=2026-09-01&endTime=2026-09-30&tenantId=t_001" -H "Authorization: Bearer $TOKEN"
```

**预期** HTTP 200

```json
{ "code": 0, "message": "success", "data": { "type": "PLUGIN", "count": 3, "installCount": 12, "invokeCount": 7, "useRatio": 83.3, "weekRatio": 0.0, "installWeekRatio": 20.0, "invokeWeekRatio": 40.0, "useRatioWeekRatio": -2.4 } }
```

**校验点**：`type` 非 `SKILL` 归一化为 `PLUGIN`；`rangeDays` 非 7/30/90 回退 7；上期为 0 时环比为 `0.0`。

#### CP-12 使用热度 TOP10

```bash
curl -s "$BASE/api/v1/capability/top?type=PLUGIN&rangeDays=7&metric=invokeCount" -H "Authorization: Bearer $TOKEN"
curl -s "$BASE/api/v1/capability/top?type=SKILL&metric=userCount" -H "Authorization: Bearer $TOKEN"
curl -s "$BASE/api/v1/capability/top?type=PLUGIN&metric=bogus" -H "Authorization: Bearer $TOKEN"
```

**预期** HTTP 200

```json
{ "code": 0, "message": "success", "data": { "metric": "invokeCount", "items": [ { "rank": 1, "name": "Wall 通知插件", "type": "PLUGIN", "invokeCount": 7, "userCount": 5 } ] } }
```

**校验点**：最多 10 条；`metric` 非法回退 `invokeCount` 并原样回显。

#### CP-13 安装趋势（柱 + 折线增长率）

```bash
curl -s "$BASE/api/v1/capability/trend/install?type=PLUGIN&rangeDays=7" -H "Authorization: Bearer $TOKEN"
```

**预期** HTTP 200，`data.metric="installGrowth"`，`items` 含 `installGrowth` 字段；首日增长率固定 `0.0`。

#### CP-14 使用趋势（双 Y 轴）

```bash
curl -s "$BASE/api/v1/capability/trend/invoke?type=SKILL&rangeDays=7" -H "Authorization: Bearer $TOKEN"
```

**预期** HTTP 200，`data.items` 含 `installCount/invokeCount/userCount`；该接口不计算增长率，`installGrowth` 恒为 `null`。

#### CP-15 本地安装分布（区间 / 趋势两种模式）

```bash
curl -s "$BASE/api/v1/capability/distribution?type=PLUGIN" -H "Authorization: Bearer $TOKEN"
curl -s "$BASE/api/v1/capability/distribution?type=PLUGIN&metric=INSTALL_TREND&rangeDays=7" -H "Authorization: Bearer $TOKEN"
```

**预期**（默认 `INSTALL_DIST`）：`data.metric="INSTALL_DIST"`，`buckets` 固定 6 档（`0-5 个 / 6-20 个 / 21-50 个 / 51-100 个 / 101-200 个 / 200+ 个`）且顺序固定。

**预期**（`INSTALL_TREND`）：6 个桶换成按日的 `MM-dd` 标签，`metric=INSTALL_TREND`。

#### CP-16 明细页（分页 + 排序）

```bash
curl -s "$BASE/api/v1/capability/detail?type=PLUGIN&rangeDays=7&page=1&size=20" -H "Authorization: Bearer $TOKEN"
curl -s "$BASE/api/v1/capability/detail?type=PLUGIN&sortBy=useRatio&sortDir=asc&page=1&size=5" -H "Authorization: Bearer $TOKEN"
curl -s "$BASE/api/v1/capability/detail?type=SKILL&name=报表" -H "Authorization: Bearer $TOKEN"
```

**预期** HTTP 200，`data.list` + `data.total`。**校验点**：`sortBy` 仅支持 `invokeCount / useRatio`，非法回退 `invokeCount`；`sortDir` 非法回退 `desc`。

#### CP-17 明细页参数越界

```bash
curl -s "$BASE/api/v1/capability/detail?size=101" -H "Authorization: Bearer $TOKEN"
curl -s "$BASE/api/v1/capability/detail?page=0" -H "Authorization: Bearer $TOKEN"
```

**预期** 依次为 HTTP 200

```json
{ "code": 40001, "message": "size 必须在 1~100 之间", "data": null }
{ "code": 40001, "message": "page 必须 ≥ 1", "data": null }
```

#### CP-18 单条明细（by-name）

```bash
curl -s "$BASE/api/v1/capability/detail/by-name?type=PLUGIN&name=Wall 通知插件&rangeDays=7" -H "Authorization: Bearer $TOKEN"
```

**预期** HTTP 200（命中），`data` 含 `daily`、`recentActiveTime`。未命中返回：

```json
{ "code": 1001, "message": "未找到", "data": null }
```

#### CP-19 租户下拉

```bash
curl -s "$BASE/api/v1/capability/tenants" -H "Authorization: Bearer $TOKEN"
```

**预期** HTTP 200

```json
{ "code": 0, "message": "success", "data": { "list": [ { "id": "", "name": "全部租户" }, { "id": "t_001", "name": "示例租户A" }, { "id": "t_002", "name": "示例租户B" } ] } }
```

**校验点**：首项固定为空 id 的「全部租户」。

#### CP-20 上传接口鉴权 / 类型归一化

```bash
curl -s -X POST "$BASE/api/v1/capability/upload/install" \
  -H "Content-Type: application/json" \
  -d '{"capCode":"no-auth-plugin","capKind":"PLUGIN","clientId":"MAC-X","clientIp":"10.0.0.9"}'

curl -s -X POST "$BASE/api/v1/capability/upload/used" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"clientId":"MAC-CURL-0001","clientIp":"10.0.0.1","items":[]}'
```

**预期** 第一条 HTTP 200

```json
{ "code": 40101, "message": "缺失请求头 Authorization: Bearer <token>", "data": null }
```

**预期** 第二条 HTTP 200，`code=0`（空清单 = 全部 `used` 清零）。**校验点**：`capKind` 非 `SKILL` 按 `PLUGIN` 处理。

---

### 4.6 埋点上报与配置 `/api/v1/track`（TR-01 ~ TR-13）

> 埋点系统（Segment 协议 · 纯 MySQL）两条链路：
> 1. **上报** `POST /api/v1/track`：SDK 批量上报事件，直写 `tbl_track_events`，**需要 Bearer Token**，成功返回 **HTTP 202**。
> 2. **配置拉取** `GET /api/v1/track/config?appId=xxx`：SDK 低频拉取事件开关/采样率/维度白名单，**需要 Bearer Token**。
> 后台配置管理 `POST /api/v1/admin/track-config/**`（**不需要 Token**，与 rate-limit 同为 admin 前缀）。
>
> 鉴权与错误码同 §4.0（`code=40001` 参数校验 / `40101` 鉴权）。⚠️ 上报接口 `@ResponseStatus(ACCEPTED)`，**成功返回 HTTP 202 而非 200**，其余接口仍为 200。

#### TR-01 上报鉴权：无 token

```bash
curl -s -o /dev/null -w "%{http_code}\n" -X POST "$BASE/api/v1/track" \
  -H "Content-Type: application/json" -d '{"batch":[]}'
```

**预期** HTTP 200

```json
{ "code": 40101, "message": "缺失请求头 Authorization: Bearer <token>", "data": null }
```

#### TR-02 批量上报成功（含插件/技能安装与调用）

```bash
curl -s -X POST "$BASE/api/v1/track" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"batch":[
    {"type":"track","entry_key":"plugin_market_install","appId":"dsh-console","userId":"u-test-01","userName":"验证用户","tenantId":"t-test","clientId":"client-curl-01","clientIp":"127.0.0.1","timestamp":"2026-09-03 09:30:00","context":{"os":"Windows","version":"9.9.0-curl"},"entry_detail":{"messageId":"MSG-PLUGIN-INSTALL-001","capCode":"cap-plugin-01","capKind":"PLUGIN","capName":"安全扫描","capVersion":"2.3.1","installStatus":1}},
    {"type":"track","entry_key":"plugin_market_invoke","appId":"dsh-console","clientId":"client-curl-01","clientIp":"127.0.0.1","timestamp":"2026-09-03 09:31:00","entry_detail":{"messageId":"MSG-PLUGIN-INVOKE-001","capCode":"cap-plugin-01","capKind":"PLUGIN","invokeStatus":1,"durationMs":320,"responseCode":"200"}},
    {"type":"track","entry_key":"skillhub_skill_install","appId":"dsh-console","clientId":"client-curl-01","clientIp":"127.0.0.1","timestamp":"2026-09-03 09:32:00","entry_detail":{"messageId":"MSG-SKILL-INSTALL-001","capCode":"cap-skill-01","capKind":"SKILL","capName":"智能问答","capVersion":"1.0.0","installStatus":1}},
    {"type":"track","entry_key":"skillhub_skill_invoke","appId":"dsh-console","clientId":"client-curl-01","clientIp":"127.0.0.1","timestamp":"2026-09-03 09:33:00","entry_detail":{"messageId":"MSG-SKILL-INVOKE-001","capCode":"cap-skill-01","capKind":"SKILL","invokeStatus":1,"durationMs":150,"responseCode":"200"}},
    {"type":"track","entry_key":"plugin_market_uninstall","clientId":"client-curl-01","clientIp":"127.0.0.1","timestamp":"2026-09-03 09:34:00","entry_detail":{"messageId":"MSG-PLUGIN-UNINSTALL-001","capCode":"cap-plugin-01","capKind":"PLUGIN"}},
    {"type":"track","entry_key":"local_plugin_upload","clientId":"client-curl-01","clientIp":"127.0.0.1","timestamp":"2026-09-03 09:35:00","entry_detail":{"messageId":"MSG-LOCAL-UPLOAD-001","capCode":"cap-local-plugin-01","capKind":"PLUGIN","capName":"本地开发插件","capVersion":"0.1.0","capDesc":"本地测试用插件"}},
    {"type":"track","entry_key":"plugin_install_detail","clientId":"client-curl-01","clientIp":"127.0.0.1","timestamp":"2026-09-03 09:36:00","entry_detail":{"messageId":"MSG-PLUGIN-DETAIL-001","capCode":"cap-plugin-01","capKind":"PLUGIN","capNames":["cap-plugin-01","cap-plugin-02","cap-local-plugin-01"]}},
    {"type":"track","entry_key":"client_app_download","clientId":"client-curl-01","clientIp":"127.0.0.1","timestamp":"2026-09-03 09:37:00","entry_detail":{"messageId":"MSG-CLIENT-DL-001","capCode":"client","capKind":"PLUGIN","capName":"dsh-client","capVersion":"1.4.2"}}
  ]}'
```

**预期** HTTP **202**（注意不是 200）

```json
{ "code": 0, "message": "success", "data": null }
```

**校验点**：4 条全部落库 `tbl_track_events`；`message_id` 唯一索引；`type` 缺省 `track`；`clientIp` 缺省时由服务端从请求头兜底解析。

#### TR-03 上报幂等：重复 messageId 被忽略

```bash
curl -s -X POST "$BASE/api/v1/track" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"batch":[{"type":"track","entry_key":"plugin_market_install","clientId":"client-curl-01","clientIp":"127.0.0.1","entry_detail":{"messageId":"MSG-PLUGIN-INSTALL-001","capCode":"cap-plugin-01","capKind":"PLUGIN","installAction":1,"installStatus":1}}]}'
```

**预期** HTTP 202，`code=0`。

**校验点**：`tbl_track_events` 中 `MSG-PLUGIN-INSTALL-001` 仍为 1 条（`INSERT IGNORE` 靠 `uk_msg_id` 幂等，不产生重复明细）。

#### TR-04 参数校验：batch 为空

```bash
curl -s -X POST "$BASE/api/v1/track" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"batch":[]}'
```

**预期** HTTP 200

```json
{ "code": 40001, "message": "batch 不能为空", "data": null }
```

#### TR-05 参数校验：entry_key / clientId / entry_detail.messageId 缺失

```bash
curl -s -X POST "$BASE/api/v1/track" -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"batch":[{"entry_detail":{"messageId":"m1"},"clientId":"c1"}]}'

curl -s -X POST "$BASE/api/v1/track" -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"batch":[{"entry_key":"plugin_market_invoke","entry_detail":{"messageId":"m1"}}]}'

curl -s -X POST "$BASE/api/v1/track" -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"batch":[{"entry_key":"plugin_market_invoke","clientId":"c1","entry_detail":"not-a-json-object"}]}'
```

**预期** 依次为 HTTP 200

```json
{ "code": 40001, "message": "entryKey 不能为空", "data": null }
{ "code": 40001, "message": "clientId 不能为空", "data": null }
{ "code": 40001, "message": "entry_detail 必须为 JSON 对象", "data": null }
```

> 注：`entry_detail.messageId` 缺省时**后端自动补 UUID v4**（见 TR-14），不再校验失败。

#### TR-06 参数校验：批量超过 20 条

```bash
curl -s -X POST "$BASE/api/v1/track" -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d "{\"batch\":[$(for i in $(seq 1 21); do printf '{"entry_key":"e","clientId":"c1","entry_detail":{"messageId":"MSG-%s"}},' $i; done | sed 's/,$//')]}"
```

**预期** HTTP 200

```json
{ "code": 40001, "message": "单次上报最多 20 条，当前 21 条", "data": null }
```

**校验点**：上限由 `dsh.track.max-batch-size`（默认 20）控制，SDK 须自行切分。

#### TR-07 配置拉取（有配置）

```bash
curl -s "$BASE/api/v1/track/config?appId=dsh-client" -H "Authorization: Bearer $TOKEN"
```

**预期** HTTP 200

```json
{
  "code": 0, "message": "success",
  "data": {
    "appId": "dsh-client",
    "version": 1756857000000,
    "events": [
      { "event": "user_feedback", "eventDesc": "用户反馈提交", "enabled": true, "sampleRate": 1.0000, "allowDimensions": ["rating", "content", "issueTypes", "contact", "clientVersion", "envInfo", "department"] },
      { "event": "plugin_market_install", "eventDesc": "插件市场插件安装", "enabled": true, "sampleRate": 1.0000, "allowDimensions": ["capCode", "capName", "capVersion", "installStatus"] },
      { "event": "plugin_market_uninstall", "eventDesc": "插件市场插件卸载", "enabled": true, "sampleRate": 1.0000, "allowDimensions": ["capCode", "capName", "capVersion"] },
      { "event": "plugin_market_invoke", "eventDesc": "插件市场插件调用", "enabled": true, "sampleRate": 1.0000, "allowDimensions": ["capCode", "capName", "capVersion", "invokeStatus", "durationMs", "responseCode"] },
      { "event": "skillhub_skill_install", "eventDesc": "skillhub技能安装", "enabled": true, "sampleRate": 1.0000, "allowDimensions": ["capCode", "capName", "capVersion", "installStatus"] },
      { "event": "skillhub_skill_uninstall", "eventDesc": "skillhub技能卸载", "enabled": true, "sampleRate": 1.0000, "allowDimensions": ["capCode", "capName", "capVersion"] },
      { "event": "skillhub_skill_invoke", "eventDesc": "skillhub技能调用", "enabled": true, "sampleRate": 1.0000, "allowDimensions": ["capCode", "capName", "capVersion", "invokeStatus", "durationMs", "responseCode"] },
      { "event": "local_plugin_upload", "eventDesc": "本地插件上传", "enabled": true, "sampleRate": 1.0000, "allowDimensions": ["capName", "capVersion", "capDesc"] },
      { "event": "local_skill_upload", "eventDesc": "本地技能上传", "enabled": true, "sampleRate": 1.0000, "allowDimensions": ["capName", "capVersion", "capDesc"] },
      { "event": "plugin_install_detail", "eventDesc": "插件安装详情", "enabled": true, "sampleRate": 1.0000, "allowDimensions": ["capNames"] },
      { "event": "skill_install_detail", "eventDesc": "技能安装详情", "enabled": true, "sampleRate": 1.0000, "allowDimensions": ["capNames"] },
      { "event": "client_app_download", "eventDesc": "客户端下载量", "enabled": true, "sampleRate": 1.0000, "allowDimensions": ["version"] }
    ]
  }
}
```

**校验点**：`version` 为该 appId 下最大 `update_time` 的毫秒值（无配置时为 0）；`events` 按 `id` 升序；命中本地缓存（TTL 5 分钟）不查库。

#### TR-08 配置拉取：appId 缺失 / 无配置

```bash
curl -s "$BASE/api/v1/track/config" -H "Authorization: Bearer $TOKEN"
curl -s "$BASE/api/v1/track/config?appId=no-such-app" -H "Authorization: Bearer $TOKEN"
```

**预期** 依次为 HTTP 200

```json
{ "code": 40001, "message": "appId 不能为空", "data": null }
{ "code": 0, "message": "success", "data": { "appId": "no-such-app", "version": 0, "events": [] } }
```

#### TR-09 后台配置管理：鉴权豁免

```bash
curl -s -X POST "$BASE/api/v1/admin/track-config/list" -H "Content-Type: application/json"
```

**预期** HTTP 200（**不带 Token 也放行**）

```json
{ "code": 0, "message": "success", "data": [ ... ] }
```

**校验点**：`/api/v1/admin/track-config/**` 不在 AuthFilter 保护前缀，与 rate-limit 同属管理端（生产须由网关/内网隔离兜底）。

#### TR-10 后台新增配置

```bash
curl -s -X POST "$BASE/api/v1/admin/track-config/create" \
  -H "Content-Type: application/json" \
  -d '{"appId":"dsh-client","event":"custom_event","eventDesc":"自定义事件","enabled":true,"sampleRate":0.5,"allowDimensions":["a","b"],"remark":"curl 验证"}'
```

**预期** HTTP 200，`data` 含自增 `id`（记作 `<CONFIG_ID>`）、`event="custom_event"`、`sampleRate=0.5`。

**校验点**：新增后 `GET /api/v1/track/config?appId=dsh-client` 的 `events` 应包含 `custom_event`（缓存已 evict）。

#### TR-11 后台配置参数校验 / 重复事件

```bash
curl -s -X POST "$BASE/api/v1/admin/track-config/create" -H "Content-Type: application/json" \
  -d '{"event":"e","sampleRate":0.5}'

curl -s -X POST "$BASE/api/v1/admin/track-config/create" -H "Content-Type: application/json" \
  -d '{"appId":"dsh-client","event":"plugin_market_install","sampleRate":1}'

curl -s -X POST "$BASE/api/v1/admin/track-config/create" -H "Content-Type: application/json" \
  -d '{"appId":"dsh-client","event":"e2","sampleRate":1.5}'
```

**预期** 依次为 HTTP 200

```json
{ "code": 40001, "message": "appId 不能为空", "data": null }
{ "code": 40001, "message": "该应用下事件已存在", "data": null }
{ "code": 40001, "message": "采样率不能大于 1", "data": null }
```

**校验点**：`(app_id, dsh_event)` 唯一键 `uk_app_event` 兜底重复；采样率 `@DecimalMin(0) @DecimalMax(1)`。

#### TR-12 后台编辑 / 删除 / 刷新缓存

```bash
curl -s -X POST "$BASE/api/v1/admin/track-config/update/<CONFIG_ID>" -H "Content-Type: application/json" \
  -d '{"appId":"dsh-client","event":"custom_event","eventDesc":"自定义事件(修订)","enabled":false,"sampleRate":0.8,"allowDimensions":["a","b","c"]}'

curl -s -X POST "$BASE/api/v1/admin/track-config/delete/<CONFIG_ID>" -H "Content-Type: application/json"

curl -s -X POST "$BASE/api/v1/admin/track-config/refresh" -H "Content-Type: application/json"
```

**预期** 依次为 HTTP 200

```json
{ "code": 0, "message": "success", "data": { "id": <CONFIG_ID>, "event": "custom_event", "eventDesc": "自定义事件(修订)", "enabled": 0, "sampleRate": 0.8, ... } }
{ "code": 0, "message": "success", "data": null }
{ "code": 0, "message": "success", "data": null }
```

**校验点**：编辑/删除后对应 appId 拉取缓存被 evict；`refresh` 清空全部缓存。

#### TR-13 后台操作：配置不存在

```bash
curl -s -X POST "$BASE/api/v1/admin/track-config/update/99999999" -H "Content-Type: application/json" \
  -d '{"appId":"dsh-client","event":"e","sampleRate":1}'

curl -s -X POST "$BASE/api/v1/admin/track-config/delete/99999999" -H "Content-Type: application/json"
```

**预期** 均为 HTTP 200

```json
{ "code": 40001, "message": "配置不存在", "data": null }
```

#### TR-14 `entry_detail.messageId` 缺省时后端自动补 UUID v4

```bash
curl -s -X POST "$BASE/api/v1/track" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"batch":[{"type":"track","entry_key":"plugin_market_invoke","clientId":"client-curl-01","clientIp":"127.0.0.1","entry_detail":{"capCode":"cap-plugin-01","capKind":"PLUGIN","invokeStatus":1}}]}'
```

**预期** HTTP **202**（缺省 messageId 不再校验失败）

```json
{ "code": 0, "message": "success", "data": null }
```

**校验点**：入库后 `tbl_track_events.message_id` 为 `MSG-<UUID v4>` 形式（服务端自动写回 `entry_detail.messageId`，且消费端能读到同一 messageId 做幂等）；服务端日志 `[Track] entry_detail.messageId 缺省，后端补 UUID=...` 可见。

---

### 4.7 通用异常与边界（X-01 ~ X-04）

#### X-01 不存在的路径

```bash
curl -s -o /dev/null -w "%{http_code}\n" -X POST "$BASE/api/v1/client/feedback/not-exist" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d '{}'
```

**预期** HTTP 404（Spring 默认错误页，不走统一响应体）。

#### X-02 方法不匹配

```bash
curl -s -o /dev/null -w "%{http_code}\n" -X POST "$BASE/api/v1/capability/overview" -H "Authorization: Bearer $TOKEN"
```

**预期** HTTP 405（GET 接口用 POST 调用）。

#### X-03 空 body 访问需要 body 的接口

```bash
curl -s -X POST "$BASE/api/v1/client/feedback/submit" -H "Authorization: Bearer $TOKEN"
```

**预期** HTTP 200

```json
{ "code": 40001, "message": "请求体缺失或格式错误", "data": null }
```

#### X-04 traceId 链路

```bash
curl -s -D - -o /dev/null "$BASE/api/v1/capability/tenants" -H "Authorization: Bearer $TOKEN" | head -1
tail -20 "log.path_IS_UNDEFINED/dsh-manager-backend/dsh-manager-backend-MY_POD_NAME_IS_UNDEFINED.log" | grep -o '\[traceId=[^]]*\]'
```

**预期**：日志中每条访问记录带 `traceId=`，与 AccessLogInterceptor 输出的耗时/状态码一致。

> 日志目录为 `log.path_IS_UNDEFINED/dsh-manager-backend/`：未设置 `log.path` 与 `MY_POD_NAME` 时，logback 把占位符字面量当成了目录/文件名。规范路径可在启动时追加 `-Dlog.path=logs`。

---

### 4.8 一键回归（顺序执行，输出简报）

```bash
cd dsh-manager-backend
BASE=http://127.0.0.1:8080
TOKEN=<OIDC_ACCESS_TOKEN>

hit() { printf '%-46s -> HTTP %s : %s\n' "$1" "$2" "$3"; }

# 登录
r=$(curl -s -w '|%{http_code}' -X POST "$BASE/api/v1/auth/login" -H "Content-Type: application/json" -d '{"username":"admin","password":"<DSH_OIDC_BOOTSTRAP_PASSWORD>"}')
hit "G-01 登录" "${r##*|}" "${r%%|*}"

# 反馈提交 + 幂等
r=$(curl -s -w '|%{http_code}' -X POST "$BASE/api/v1/client/feedback/submit" -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d '{"rating":2,"content":"客户端启动偶发卡顿","issueTypes":["PERF_SLOW","UI_UX"],"contact":"13800000000","clientVersion":"1.4.2","source":"CLIENT","fingerprint":"fp-curl-full-001","userId":"u_1001","userName":"张三","department":"研发中心","tenantId":"t_001"}')
hit "FB-02 提交完整反馈" "${r##*|}" "${r%%|*}"
r=$(curl -s -w '|%{http_code}' -X POST "$BASE/api/v1/client/feedback/submit" -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d '{"rating":2,"content":"重复","fingerprint":"fp-curl-full-001"}')
hit "FB-03 幂等重复提交(应 duplicated=true)" "${r##*|}" "${r%%|*}"

# 发版轨迹
r=$(curl -s -w '|%{http_code}' -X POST "$BASE/api/v1/client/release/create" -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d '{"version":"9.9.1-curl-publish","title":"CURL 验证用发布版本","contentMd":"## 新增功能\n- 限流配置可视化维护\n","publishNow":true}')
hit "RL-02 创建并发布" "${r##*|}" "${r%%|*}"

# 限流：建规则 → 打 6 次 → 删规则
curl -s -o /dev/null -X POST "$BASE/api/v1/admin/rate-limit/create" -H "Content-Type: application/json" -d '{"name":"反馈提交-IP限流","pathPattern":"/api/v1/client/feedback/submit","scope":"IP","limitCount":5,"windowSeconds":60,"enabled":true}'
RULE_ID=$(curl -s -X POST "$BASE/api/v1/admin/rate-limit/list" -H "Content-Type: application/json" | grep -o '"id":[0-9]*' | head -1 | cut -d: -f2)
for i in $(seq 1 6); do
  c=$(curl -s -o /dev/null -w '%{http_code}' -X POST "$BASE/api/v1/client/feedback/submit" -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d "{\"rating\":5,\"content\":\"限流验证 $i\"}")
  hit "LT-08 第 $i 次提交(第6次应429)" "$c" ""
done
curl -s -o /dev/null -X POST "$BASE/api/v1/admin/rate-limit/delete/$RULE_ID" -H "Content-Type: application/json"
hit "LT-12 删除规则 ruleId=$RULE_ID" "done" ""

# 插件与技能
curl -s -o /dev/null -X POST "$BASE/api/v1/capability/upload/install" -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d '{"capCode":"dsh-wall-notifier","capName":"Wall 通知插件","capKind":"PLUGIN","capVersion":"0.1.5","installAction":1,"installStatus":1,"tenantId":"t_001","userId":"u_1001","userName":"张三","clientId":"MAC-CURL-0001","clientIp":"10.0.0.1"}'
curl -s -o /dev/null -X POST "$BASE/api/v1/capability/upload/invoke" -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d '{"capCode":"dsh-wall-notifier","capKind":"PLUGIN","invokeStatus":1,"durationMs":238,"responseCode":"200","clientId":"MAC-CURL-0001","clientIp":"10.0.0.1","tenantId":"t_001","userId":"u_1001","userName":"张三"}'
r=$(curl -s -w '|%{http_code}' "$BASE/api/v1/capability/overview?type=PLUGIN&rangeDays=7" -H "Authorization: Bearer $TOKEN")
hit "CP-11 overview" "${r##*|}" "${r%%|*}"
r=$(curl -s -w '|%{http_code}' "$BASE/api/v1/capability/top?type=PLUGIN&metric=invokeCount" -H "Authorization: Bearer $TOKEN")
hit "CP-12 top" "${r##*|}" "${r%%|*}"
```

**预期输出形态**

```
G-01 登录                                       -> HTTP 200 : {"code":0,...,"token":"<OIDC_ACCESS_TOKEN>"}
FB-02 提交完整反馈                              -> HTTP 200 : {"code":0,"message":"success","data":{"id":102,...}}
FB-03 幂等重复提交(应 duplicated=true)          -> HTTP 200 : {"code":0,...,"data":{"id":102,"duplicated":true,...}}
RL-02 创建并发布                                -> HTTP 200 : {"code":0,...,"status":"PUBLISHED",...}
LT-08 第 1 次提交(第6次应429)                   -> HTTP 200
…
LT-08 第 6 次提交(第6次应429)                   -> HTTP 429
LT-12 删除规则 ruleId=1                         -> done
CP-11 overview                                  -> HTTP 200 : {"code":0,...,"type":"PLUGIN","count":...}
CP-12 top                                       -> HTTP 200 : {"code":0,...,"metric":"invokeCount",...}
```

> 第二次执行时 `RL-02` 会因版本号已存在返回 40901，属预期（验证重复发布拦截）。

---

## 5. 验证后数据清理

```sql
-- 反馈（规避保留字列：dsh_content / dsh_status / dsh_source）
DELETE FROM tbl_feedback WHERE fingerprint LIKE 'fp-curl-%' OR dsh_content LIKE '限流验证%';

-- 发版轨迹（逻辑删除列 is_enabled；版本号列 dsh_version）
UPDATE tbl_release_note SET is_enabled = 0 WHERE dsh_version LIKE '9.9.%curl%';

-- 限流规则（如脚本中断残留）
DELETE FROM tbl_api_rate_limit WHERE dsh_path_pattern IN ('/api/v1/client/feedback/submit','/api/v1/client/**','/api/v1/client/release/list');
UPDATE tbl_api_rate_limit_setting SET dsh_fallback='DB', dsh_node_count=1 WHERE id=1;

-- 插件与技能测试数据
DELETE FROM tbl_plugin_install_log WHERE client_id LIKE 'MAC-CURL-%';
DELETE FROM tbl_skill_install_log  WHERE client_id LIKE 'MAC-CURL-%';
DELETE FROM tbl_plugin_invoke_log  WHERE client_id LIKE 'MAC-CURL-%';
DELETE FROM tbl_plugin_client_usage WHERE client_id LIKE 'MAC-CURL-%';
DELETE FROM tbl_skill_client_usage  WHERE client_id LIKE 'MAC-CURL-%';
DELETE FROM tbl_plugin_info WHERE cap_code IN ('dsh-wall-notifier','x-plugin');
DELETE FROM tbl_skill_info  WHERE cap_code IN ('skill-excel-report');

-- 埋点测试数据（TR-02 ~ TR-06 写入的原始明细 + TR-10 新建的配置）
DELETE FROM tbl_track_events WHERE client_id LIKE 'client-curl-%' OR message_id LIKE 'MSG-%';
DELETE FROM tbl_track_config WHERE dsh_event = 'custom_event';
```

清理后调用 `POST /api/v1/admin/rate-limit/refresh` 与 `POST /api/v1/admin/track-config/refresh` 强制各实例重载缓存。

---

## 附注（已知修复点）

- `SettingsModuleIT` 的 `@Sql` 已设为 `executionPhase = BEFORE_TEST_CLASS`（默认 `BEFORE_TEST_METHOD` 会在每个 `@Test` 前清表，导致依赖前序数据的用例失效）。
- IT 中响应体按 `UTF_8` 显式解码（MockHttpServletResponse 默认 ISO-8859-1），生产侧按 RFC8259 默认 UTF-8，无此问题。
- Git Bash 下务必用 `mvn.cmd`（见 §0）。
- Windows 控制台日志乱码（`鍔犺浇闄愭祦` 等）是 GBK vs UTF-8 显示问题，不影响功能；可给 JVM 加 `-Dfile.encoding=UTF-8` 消除。
