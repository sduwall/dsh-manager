# dsh-manager-backend 测试手册

覆盖四个业务模块：**用户反馈 / 版本轨迹 / 限流配置 / 插件与技能分析**。
测试分两层：

- **单元测试（*Test）**：JUnit5 + Mockito，不依赖外部中间件，由 `surefire` 运行。
- **集成测试（*IT）**：`SpringBootTest` + MockMvc，需本机 MySQL8 + Redis7，由 `failsafe` 通过 `-Pit` profile 运行。

---

## 0. 前置环境

| 项 | 要求 |
| --- | --- |
| Maven | Git Bash 下必须用 `mvn.cmd`（不是 `mvn`，否则 MINGW64 uname 路径转换失败）。路径：`C:/my_workspace/wangshuliang/soft/apache-maven-3.9.12/bin/mvn.cmd` |
| MySQL | Docker `mysql8`，端口 `3306`，库名 `testdb` |
| Redis | Docker `redis7`，端口 `6379` |
| 鉴权 Token | `dsh-manager-token-2026`（Bearer），`AuthFilter` 拦截 `/api/v1/client/**` 与 `/api/v1/capability/**` |
| 种子数据 | IT 由 `@Sql` 在 `BEFORE_TEST_CLASS` 阶段重建表并灌入（幂等，见各 `*IT`） |

> 启动中间件（如未运行）：
> ```bash
> docker run -d --name mysql8 -p 3306:3306 -e MYSQL_ROOT_PASSWORD=root mysql:8
> docker run -d --name redis7 -p 6379:6379 redis:7
> ```

---

## 1. 单元测试用例与命令

合计 **164/164**（详见各 `*Test`；插件技能分析 `CapabilityServiceTest` 4 例）。

| 测试类 | 用例数 | 命令 |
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
| **CapabilityServiceTest** | **4** | `mvn.cmd -o test -Dtest=CapabilityServiceTest` |

**批量跑全部单测：**
```bash
cd dsh-manager-backend
C:/my_workspace/wangshuliang/soft/apache-maven-3.9.12/bin/mvn.cmd -o test
```

**CapabilityServiceTest 四个用例（核心逻辑）：**
1. `overview_环比计算正确` — 当前周期 vs 等长上一周期，环比百分比正确。
2. `installTrend_日环比首点为零且后续正确` — 首点 `installGrowth=0.0`；次点按前一日安装量算日环比；三点序列收敛到 -25。
3. `detailByName_未命中返回null` — type+name 无匹配时返回 `null`（Controller 转 `1001`）。
4. `normalizeType_缺省归PLUGIN` — 非 `SKILL` 一律归一为 `PLUGIN`。

---

## 2. 集成测试用例与命令

| 测试类 | 用例数 | 命令 |
| --- | --- | --- |
| SettingsModuleIT（反馈 + 版本轨迹） | 8 | `mvn.cmd -Pit test -Dit.test=SettingsModuleIT` |
| **CapabilityModuleIT（插件与技能分析）** | **19** | `mvn.cmd -Pit test -Dit.test=CapabilityModuleIT` |

**批量跑全部 IT：**
```bash
cd dsh-manager-backend
C:/my_workspace/wangshuliang/soft/apache-maven-3.9.12/bin/mvn.cmd -Pit test
```

---

## 3. 插件与技能分析模块（CapabilityModuleIT，19 用例）

### 3.1 分析端点总览（前缀 `/api/v1/capability`，全 GET，Bearer 鉴权）

| # | 端点 | 说明 |
| --- | --- | --- |
| 1 | `/overview` | 核心指标卡（4 块 + 四项环比） |
| 2 | `/top?metric=invokeCount\|userCount` | 使用热度 TOP10 |
| 3 | `/trend/install?metric=installGrowth\|installCount` | 安装趋势（柱数量 + 折线增长率） |
| 4 | `/trend/invoke` | 使用趋势（双 Y 轴：调用次数 + 使用用户数） |
| 5 | `/distribution?metric=INSTALL_DIST\|INSTALL_TREND` | 本地安装分布 / 安装趋势切换 |
| 6 | `/detail?page=&size=&sortBy=&sortDir=` | 明细页（分页 + 排序） |
| 7 | `/detail/by-name?type=&name=` | 单条能力项完整明细（含每日趋势） |
| 8 | `/tenants` | 租户下拉选项（首项「全部租户」） |

统一响应体：`{ code:0, message:"ok", data:{...} }`。未命中明细时 `code:1001, message:"未找到"`。

> **数据模型（事件日志 · 分表）**：v9 起不再维护目录快照 + 每日事实预聚合表，改为「客户端每次安装/卸载、每次调用各上报一条事件」，分析接口运行时从事件日志实时聚合。**插件与技能各自独立建表、安装/调用按类型拆成不同表**，避免单表数据量过大、查询低效；所有表名以 `tbl_` 开头。
> - `tbl_plugin_info` / `tbl_skill_info`：插件/技能原信息（`cap_code` 唯一），含 `cap_version` 版本号。
> - `tbl_plugin_install_log` / `tbl_skill_install_log`：安装/卸载事件（含 `cap_version` 上报时版本快照）。
> - `tbl_plugin_invoke_log` / `tbl_skill_invoke_log`：调用事件（含 `cap_version`）。
> - `tbl_plugin_client_usage` / `tbl_skill_client_usage`：客户端在用/调用快照（`uk_client_cap(client_id, cap_code)`）。
> 所有列名以 `cap_` 前缀避开 MySQL 保留字；请求 `type=PLUGIN|SKILL` 由 Mapper 片段 `infoTbl/installTbl/invokeTbl` 直接路由到对应分表（无 `cap_kind` 列）。

### 3.1.1 客户端上传接口（前缀 `/api/v1/capability/upload`，POST + JSON，Bearer 鉴权）【新增】

| # | 端点 | 说明 | 必填 |
| --- | --- | --- | --- |
| 1 | `POST /upload/install` | 上报一次安装/卸载事件（自动注册能力目录） | `capCode`、`clientId`、`clientIp` |
| 2 | `POST /upload/invoke` | 上报一次调用事件（成功/失败、耗时、响应码） | `capCode`、`clientId`、`clientIp` |
| 3 | `POST /upload/used` | 上报「当前客户端在用哪些插件/技能」快照 | `clientId`、`clientIp`、`items[].capCode` |
| 4 | `POST /upload/called` | 上报「当前客户端调用了哪些插件/技能」快照 | `clientId`、`clientIp`、`items[].capCode` |

请求体（install 为例）：
```json
{
  "capCode": "cap-x-upload-01",
  "capKind": "PLUGIN",          // 或 "SKILL"；决定路由到 tbl_plugin_*/tbl_skill_* 分表
  "capName": "上传测试插件",     // 选填，缺省时落库为 capCode 本身
  "capVersion": "2.3.1",       // 选填，写入信息表与事件表作为版本快照；缺省取已有值/默认 1.0.0
  "installAction": 1,           // 1=安装 0=卸载
  "installStatus": 1,           // 1=成功 0=失败
  "installTime": "2026-09-02 10:00:00",
  "tenant": "", "userId": "", "userName": "",
  "clientId": "client-upload-1", // 必填
  "clientIp": "10.20.0.9"        // 必填
}
```
校验：`clientId` / `clientIp` 任一缺失 → `code:1002, message:"clientId 必填" / "clientIp 必填"`（参数校验失败）。
`used` / `called` 请求体：`{ "clientId":"...", "clientIp":"...", "items":[ { "capCode":"...", "capKind":"PLUGIN", "capVersion":"..." } ] }`（每项可带 `capVersion`）。
自动注册：install/invoke/used/called 首次遇到未知 `capCode` 时按 `capKind` 自动 `upsert` 进 `tbl_plugin_info` / `tbl_skill_info`（名称缺省取 `capCode`，版本缺省取已有值/默认 `1.0.0`）。
客户端快照：按 `capKind` 路由到 `tbl_plugin_client_usage` / `tbl_skill_client_usage`，以 `(client_id, cap_code)` 唯一键 upsert，仅置对应 `is_used` / `is_called=1`；清单外记录由 `resetClientUsageFlag`（按 `kind` 分别清空两表）归零，保留另一 flag。

### 3.2 逐场景预期

**① 总览 `overview`**
- 请求：`GET /api/v1/capability/overview?type=PLUGIN`
- 预期：`data.code==0`、`data.type=="PLUGIN"`、`data.count>=12`（种子插件 12 项；上传测试会再注册 1 项，故断言用 `>=12`）、`installCount>0`、`invokeCount>0`、`useRatio∈[0,100]`。

**② TOP10 `top`**
- `metric=invokeCount`：items 10 条，`rank` 从 1 起，`invokeCount` 降序。
- `metric=userCount`：items 10 条，`userCount` 降序。
- 默认缺省 `metric` 归一为 `invokeCount`。

**③ 安装趋势 `trend/install`**
- 默认 `rangeDays=7`：`items.size()==7`，每条含 `date/installCount/installGrowth`（均为数值/数字）。
- **`data.metric` 默认 `installGrowth`**（前端 `capability.ts` 中 `getCapabilityInstallTrend` 默认 `metric:'installGrowth'`）；仅显式传 `metric=installCount` 才切换为 `installCount`。
- 首日 `installGrowth==0.0`（无前日基准）。

**④ 使用趋势 `trend/invoke`**
- `items.size()==7`，每条含 `invokeCount`、`userCount`（双轴）。无顶层 `metric`。

**⑤ 安装分布 `distribution`**
- `metric=INSTALL_DIST`：`buckets.size()==6`，首区间 `label=="0-5 个"`（运行时由 `tbl_*_install_log` 经 `bucket_def` CTE 分 6 区间聚出）。
- `metric=INSTALL_TREND`：按日聚合，`buckets` 每条 `label==MM-dd`。

**⑥ 明细 `detail`**
- `page=1&size=20&type=PLUGIN`：`data.list>=12` 条、`total>=12`、`page==1`、`size==20`（种子插件 12，上传测试可能 +1，故断言用 `>=12`）。
- `sortBy` 仅接受 `invokeCount`/`useRatio`，其他归一 `invokeCount`；`sortDir` 非 `asc` 归一 `desc`。

**⑦ 单条明细 `detail/by-name`**
- 命中：`data.name/type/invokeCount/userCount/useRatio/description/recentActiveTime/daily[]` 齐全。
- 未命中：`code==1001, message=="未找到"`，`data==null`。

**⑧ 租户 `tenants`**
- `data.list[0].id=="" && list[0].name=="全部租户"`，其后含 `t_001`/`t_002` 示例租户。

### 3.2.1 客户端上传接口（新增 6 用例）

| 用例 | 端点 | 预期 |
| --- | --- | --- |
| 上传安装事件_注册并成功 | `POST /upload/install` | `code==0`；随后 `by-name?name=上传测试插件` 命中（`tbl_plugin_info` 自动注册） |
| 上传调用事件_成功 | `POST /upload/invoke` | `code==0`（install/invoke 不传 `capName` 时名称缺省取 `capCode`） |
| 上传在用快照_成功 | `POST /upload/used` | `code==0`，`tbl_plugin_client_usage.is_used=1` |
| 上传调用中快照_成功 | `POST /upload/called` | `code==0`，`tbl_plugin_client_usage.is_called=1` |
| 上传安装事件_SKILL_注册并成功 | `POST /upload/install` | `code==0`；`by-name?type=SKILL&name=上传测试技能` 命中（`tbl_skill_info` 自动注册，验证路由到技能分表） |
| 上传调用事件_SKILL_成功 | `POST /upload/invoke` | `code==0`（技能调用事件写入 `tbl_skill_invoke_log`） |
| 上传_缺clientId_返回1002 | `POST /upload/install` | `code==1002, message=="clientId 必填"` |
| 上传_缺clientIp_返回1002 | `POST /upload/invoke` | `code==1002, message=="clientIp 必填"` |

### 3.3 数据来源与口径

- **目录**：`tbl_plugin_info` / `tbl_skill_info`（各 12 项，共 24；`cap_code` 唯一），含 `cap_version`，由 `V10__init_capability_sample.sql` 分别写入。
- **安装/卸载事件**：`tbl_plugin_install_log` / `tbl_skill_install_log`（含 `cap_version`）；**调用事件**：`tbl_plugin_invoke_log` / `tbl_skill_invoke_log`；由 V10 递归 CTE + 确定性扰动生成近 120 天数据（安装成功率≈95%、调用成功率≈97%），`tenant` 含 `t_001`/`t_002`/全局，`client_id∈client-0..39`，`user_id∈u0..79`。
- **客户端快照**：`tbl_plugin_client_usage` / `tbl_skill_client_usage`（唯一键 `uk_client_cap(client_id, cap_code)`），`is_used`/`is_called` flag。
- **趋势/环比/分布**：运行时由 `tbl_*_install_log`/`tbl_*_invoke_log` 实时聚合，不落库派生表。环比窗口 = 与当前周期等长、紧邻其前的「上一周期」；安装成功率按安装次数加权（`weightedUseRatioRange`）。
- **租户语义**：`tenant=''` 表示全局共享；过滤时 `tenant='' OR tenant=#{tenantId}`。
- **类型口径（分表路由）**：请求 `type=PLUGIN|SKILL` → Mapper 片段 `infoTbl/installTbl/invokeTbl` 选 `tbl_plugin_*`/`tbl_skill_*` 分表；无 `cap_kind` 列。列名统一 `cap_` 前缀避开保留字。

---

## 4. 已知修复点 / 注意事项

1. **Git Bash 必须用 `mvn.cmd`**：裸 `mvn` 在 MINGW64 下会因 `uname` 路径转换失败。
2. **IT 表重建幂等（v9）**：`V9__create_capability.sql` 开头 `DROP TABLE IF EXISTS` 同时清理旧表名（`tbl_capability_*`/`capability_*`）与本次新表名（`tbl_plugin_*`/`tbl_skill_*` 共 8 张），保证重复执行（含 Docker 持久化 DB 残留）也幂等。`@Sql(executionPhase=BEFORE_TEST_CLASS)` 保证整类共用一份表状态。
3. **事件日志模型**：v9 起废弃 `tbl_capability_item/daily_stat/install_dist` 预聚合表，改由客户端上报事件、分析接口实时聚合；旧 8 端点 API 契约（路径/参数/响应）零偏差保留。
4. **安装趋势默认 metric**：后端 `CapabilityService.installTrend` 默认返回 `installGrowth`，与前端 `capability.ts` 默认值严格一致；仅显式传 `installCount` 才切换。
5. **上传接口能力自动注册**：`capName` 选填，缺省时按 `capKind` 落库到 `tbl_plugin_info`/`tbl_skill_info` 的 `cap_name=cap_code`（`upsertCapabilityInfo` 用 `COALESCE(#{capName},#{capCode})`，且 `ON DUPLICATE KEY UPDATE cap_name=COALESCE(VALUES(cap_name),cap_name)` 避免空名覆盖已有名）。`capVersion` 选填，缺省取已有值或默认 `1.0.0`。`clientId`/`clientIp` 必填，缺失返回 `1002`。
6. **Mapper XML DOCTYPE 引号**：`CapabilityMapper.xml` 的 `<!DOCTYPE>` 系统标识必须是 `"http://mybatis.org/dtd/mybatis-3-mapper.dtd"`（双引号完整），漏引号会导致 Xerces `scanExternalID` 解析失败，上下文整体起不来。
7. **AuthFilter 扩展**：`PROTECTED_PREFIXES` 数组含 `/api/v1/capability/` 与 `/api/v1/capability/upload/`，与 `/api/v1/client/` 一同拦截 Bearer 鉴权。
8. **WMIC.exe 拦截**：本机安全策略会拦截 `WMIC.exe`，与构建无关，可忽略（不影响 `BUILD SUCCESS`）。
9. **实启后端做真实 HTTP 冒烟的注意点**：`mvn spring-boot:run -Plocal` 会用 Flyway 建表（V9/V10）。若历史 `flyway_schema_history` 仍记录已删除的 V7/V8，需加 `-Dspring.flyway.ignore-missing-migrations=true` 避免校验失败。另：Git Bash 下用 `curl` 传**长段内联 JSON**（含中文/多字段 `capName`/`capVersion`）常因终端引号/编码被截断，导致字段丢失（落库变成 `capCode`、`cap_version` 取默认）——属 shell 假象；用 `printf` 写入文件后 `curl -d @file.json` 或短 JSON 实测可正常绑定（单测走纯 Java，中文/版本绑定无此问题）。冒烟结束务必停服释放 8080。

---

## 5. 快速验证清单

```bash
cd dsh-manager-backend

# 1) 编译
C:/my_workspace/wangshuliang/soft/apache-maven-3.9.12/bin/mvn.cmd -o -q compile

# 2) 单测（含 capability 4 例）
C:/my_workspace/wangshuliang/soft/apache-maven-3.9.12/bin/mvn.cmd -o test -Dtest=CapabilityServiceTest

# 3) 集成测试（需 MySQL+Redis；含 capability 19 例：11 分析 + 8 上传）
C:/my_workspace/wangshuliang/soft/apache-maven-3.9.12/bin/mvn.cmd -Pit test -Dit.test=CapabilityModuleIT
```
