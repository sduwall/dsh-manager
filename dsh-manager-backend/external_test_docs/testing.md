# 后端测试手册（用户反馈 / 版本轨迹 / 限流配置）

本文档列出三个模块的全部测试场景、手动执行命令与预期结果。所有「预期」均为实跑验证结果：
**单元测试 60/60 通过，集成测试 `SettingsModuleIT` 8/8 通过**（Docker 的 mysql8 + redis7 在跑时）。

---

## 0. 前置条件

1. **必须用 `mvn.cmd`，不要用 `mvn`。** 在 Git Bash（MINGW64）下 `mvn` 的 shell 包装脚本因 `uname` 路径转换会失败。统一使用：
   ```
   C:/my_workspace/wangshuliang/soft/apache-maven-3.9.12/bin/mvn.cmd
   ```
2. 集成测试需要本机 **Docker 的 mysql8(3306) + redis7(6379)** 在运行；单元测试不需要。
3. 鉴权 token：`dsh-manager-token-2026`（IT 中以 `Authorization: Bearer` 携带）。
4. 工作目录：`dsh-manager-backend`（下文命令已含 `cd`）。
5. `-o` 为离线模式（依赖已缓存，更快）；联网时去掉即可。

---

## 1. 用户反馈模块

### 1.1 单元测试 `FeedbackServiceTest`（8 个，预期全过）
```bash
cd C:/my_workspace/wangshuliang/work_trae_projects/dsh-manager/dsh-manager-backend
C:/my_workspace/wangshuliang/soft/apache-maven-3.9.12/bin/mvn.cmd -o test -Dtest=FeedbackServiceTest
```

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

### 1.2 集成测试（位于 `SettingsModuleIT`，见 §4）
反馈相关 IT：`反馈提交_评分映射与持久化`（5 星→`超级赞`）、`反馈幂等_同fingerprint返回原记录`（`duplicated=true`、id 不变）、`反馈缺评分_返回40001`、`反馈列表管理端_返回已提交记录`。

---

## 2. 版本轨迹模块

### 2.1 单元测试 `ReleaseNoteServiceTest`（13 个，预期全过）
```bash
cd C:/my_workspace/wangshuliang/work_trae_projects/dsh-manager/dsh-manager-backend
C:/my_workspace/wangshuliang/soft/apache-maven-3.9.12/bin/mvn.cmd -o test -Dtest=ReleaseNoteServiceTest
```

| 场景 | 预期断言 |
|---|---|
| 列表按版本倒序 | 最新版置顶，`latest=true`、`newFlag=true`；旧版两者 false |
| 草稿不抢最新标记 | 含草稿时草稿置顶但 `latest=false`，已发布版才是 latest |
| Markdown 分节+安全 HTML | 返回 `sections`(FEATURE/FIX/OTHER)，`contentHtml` 含白名单标签 |
| latest 无已发布版本 | 返回 `null` |
| latest 命中缓存 | 不再查库（verify `selectForList` 未被调用） |
| 立即发布 | status=`PUBLISHED`、发布时间非空、写后 `latestCache.evict()` |
| 存草稿 | status=`DRAFT`、发布时间为 null |
| 版本号重复 | 抛 `VERSION_ALREADY_EXISTS`（40901）、不 insert |
| 版本号不做格式校验 | `版本一` 等非常规值原样落库 |
| 修改版本号 | `version=0.3.11` 落库、不改写发布时间、evict 缓存 |
| 已发布再 publish | 幂等：不重复 `updateStatus`、仍 evict 缓存 |
| 下线版本 | status→`OFFLINE`、evict 缓存 |
| 删除不存在 | 抛 `RELEASE_NOT_FOUND`（40403） |

> 配套工具类 `VersionCompareUtilTest`（6 个）、`MarkdownRenderUtilTest`（10 个）同属该模块支撑测试，已随单测跑通。

### 2.2 集成测试（见 §4）
版本轨迹相关 IT：`仅草稿时_latest返回null`、`发布版本_latest与列表标记与分节正确`（三类分节 FEATURE→FIX→OTHER、安全 HTML、latest/newFlag）、`重复版本号_返回40901`、`版本号为空_返回40001`。

---

## 3. 限流配置模块

> ⚠️ 该模块**没有独立集成测试**（仓库内限流 controller 暂无 IT 覆盖），仅有单元测试。

### 3.1 单元测试（共 23 个，预期全过）
```bash
cd C:/my_workspace/wangshuliang/work_trae_projects/dsh-manager/dsh-manager-backend
C:/my_workspace/wangshuliang/soft/apache-maven-3.9.12/bin/mvn.cmd -o test -Dtest=ApiRateLimitInterceptorTest,DbRateCounterTest,DelegatingRateCounterTest,LocalRateCounterTest,RedisRateCounterTest
```

`ApiRateLimitInterceptorTest`（8）——路由/维度/拦截：

| 场景 | 预期 |
|---|---|
| 无规则 | 默认放行 |
| 命中规则计数放行 | `preHandle=true` |
| 命中规则超额 | `preHandle=false` 且 **HTTP 429** |
| 具体路径优先于通配 | 计数键含 `:10:`（具体规则 id） |
| TOKEN 维度 | 计数键含 token 值 |
| GLOBAL 维度 | 计数键含 `:global`（所有请求共享） |
| CLIENT 维度 | 计数键含 clientId + 具体 API 路径（不同 API 独立） |
| API 维度 | 计数键含 `:api:` + 接口路径 |

`DbRateCounterTest`（3）/ `LocalRateCounterTest`（5）/ `RedisRateCounterTest`（3）/ `DelegatingRateCounterTest`（4）：

- **DB 计数**：窗口内第 4 次超限拦截；不同 key 独立；DB 异常**降级放行**。
- **本地计数**：单机限额 `ceil(总量/机器数)`（如 100/3→34 次后拦截）；机器数=1 等价全局；非法机器数按 1；跨窗口(1s)后重新计数。
- **Redis 计数**：Lua 返回 0→放行；返回 >limit→拦截；Redis 异常降级放行。
- **Delegating 路由**：Redis 可用走 Redis；不可用且设置 LOCAL→按 node-count 分摊；设置 DB→走库；设置空→兜底走库。

---

## 4. 集成测试一键跑（反馈 + 版本轨迹，需 Docker）

```bash
cd C:/my_workspace/wangshuliang/work_trae_projects/dsh-manager/dsh-manager-backend
C:/my_workspace/wangshuliang/soft/apache-maven-3.9.12/bin/mvn.cmd -Pit test -Dit.test=SettingsModuleIT
```
预期：`SettingsModuleIT: Tests run: 8, Failures: 0` → **BUILD SUCCESS**。
（该 profile 会顺带执行 `ReportFlowIT`，实测 3/3 也通过，属正常。）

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

---

## 5. 三个模块全量一键验证（推荐）

```bash
cd C:/my_workspace/wangshuliang/work_trae_projects/dsh-manager/dsh-manager-backend
C:/my_workspace/wangshuliang/soft/apache-maven-3.9.12/bin/mvn.cmd -o test -Dtest=FeedbackServiceTest,ReleaseNoteServiceTest,VersionCompareUtilTest,ApiRateLimitInterceptorTest,DbRateCounterTest,DelegatingRateCounterTest,LocalRateCounterTest,RedisRateCounterTest,MarkdownRenderUtilTest
```
预期：`Tests run: 60, Failures: 0, Errors: 0, Skipped: 0` → **BUILD SUCCESS**。

---

## 附注（已知修复点）

- `SettingsModuleIT` 的 `@Sql` 已设为 `executionPhase = BEFORE_TEST_CLASS`。默认 `BEFORE_TEST_METHOD` 会在每个 `@Test` 前清表，导致依赖前序数据的用例（重复版本号 40901、反馈列表）失效。
- IT 中响应体按 `UTF_8` 显式解码（MockHttpServletResponse 默认 ISO-8859-1），生产侧按 RFC8259 默认 UTF-8，无此问题。
- Git Bash 下务必用 `mvn.cmd`（见 §0）。
