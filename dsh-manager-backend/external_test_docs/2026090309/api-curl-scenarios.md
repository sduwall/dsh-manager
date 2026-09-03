# 全场景 curl 验证手册（用户反馈 / 发版轨迹 / 限流配置 / 插件与技能）

> 覆盖范围：4 个模块共 **73 个场景**（G 4 + 反馈 16 + 发版 15 + 限流 14 + 插件技能 20 + 通用异常 4），每个场景给出可直接复制执行的 curl 命令、预期 HTTP 状态码、预期响应体与校验点。
> 前置阅读：`external_test_docs/testing.md`（单元测试 / 集成测试手册，本文档是其手工 curl 补充）。

---

## 0. 前置准备

### 0.1 启动后端

```bash
cd C:/my_workspace/wangshuliang/work_trae_projects/dsh-manager/dsh-manager-backend
C:/my_workspace/wangshuliang/soft/apache-maven-3.9.12/bin/mvn.cmd -o spring-boot:run
```

依赖 `docker compose up -d`（MySQL 8 :3306 / Redis 7 :6379，库 `testdb`）。服务端口 **8080**，`context-path: /`。

### 0.2 环境变量（每个终端执行一次）

Git Bash：

```bash
BASE=http://127.0.0.1:8080
TOKEN=dsh-manager-token-2026
P=external_test_docs/curl-payloads          # 含中文的请求体统一走文件，避免 Windows 控制台编码问题
```

PowerShell：

```powershell
$BASE  = "http://127.0.0.1:8080"
$TOKEN = "dsh-manager-token-2026"
$P     = "external_test_docs/curl-payloads"
# 注意：PowerShell 5.1 的 curl 是 Invoke-WebRequest 别名，请先执行 Remove-Item Alias:curl
```

### 0.3 鉴权矩阵（重要，决定要不要带 Token）

| 路径前缀 | 所属模块 | 是否校验 Bearer Token | 说明 |
|---|---|---|---|
| `/api/v1/auth/**` | 登录 | ❌ 不需要 | 唯一无鉴权入口 |
| `/api/v1/client/feedback/**` | 用户反馈 | ✅ 需要 | AuthFilter 保护 |
| `/api/v1/client/release/**` | 发版轨迹 | ✅ 需要 | AuthFilter 保护 |
| `/api/v1/capability/**` | 插件与技能 | ✅ 需要 | AuthFilter 保护 |
| `/api/v1/admin/rate-limit/**` | 限流配置 | ❌ **不需要** | 不在 AuthFilter 白名单之外，直接放行（生产须由网关/内网隔离兜底） |

> AuthFilter 只保护 `/api/v1/client/`、`/api/v1/capability/`、`/api/v1/track` 三个前缀。

### 0.4 统一响应体与错误码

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

> 除 429 之外，所有响应（含业务错误）HTTP 状态均为 200，靠 `code` 判定成败。

### 0.5 文档约定

- 响应体中的 `id`、时间戳、IP 等动态值用 `<...>` 占位；
- 场景之间**有数据依赖**（例如先 create 再 detail），执行时按顺序取返回的 `id` 替换；
- 所有命令均在 `dsh-manager-backend` 目录下执行（`$P` 为相对路径）。

---

## 1. 鉴权与连通性（G-01 ~ G-04）

### G-01 登录获取 token

```bash
curl -s -X POST "$BASE/api/v1/auth/login" \
  -H "Content-Type: application/json" \
  -d '{"username":"admin","password":"Admin2026"}'
```

**预期** HTTP 200

```json
{ "code": 0, "message": "success", "data": { "token": "dsh-manager-token-2026" } }
```

**校验点**：`data.token` 与 `$TOKEN` 一致；该 token 是所有受保护接口的共享凭据。

---

### G-02 登录失败（密码错误）

```bash
curl -s -X POST "$BASE/api/v1/auth/login" \
  -H "Content-Type: application/json" \
  -d '{"username":"admin","password":"wrong-pwd"}'
```

**预期** HTTP 200

```json
{ "code": 40101, "message": "用户名或密码错误", "data": null }
```

---

### G-03 缺失 Authorization 头

```bash
curl -s -X POST "$BASE/api/v1/client/release/list" \
  -H "Content-Type: application/json" -d '{}'
```

**预期** HTTP 200

```json
{ "code": 40101, "message": "缺失请求头 Authorization: Bearer <token>", "data": null }
```

**校验点**：HTTP 仍是 200，不是 401；`message` 精确匹配。

---

### G-04 无效 token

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

## 2. 用户反馈 `/api/v1/client/feedback`（FB-01 ~ FB-16）

全部需要 `-H "Authorization: Bearer $TOKEN"`。

### FB-01 提交反馈（最小字段，仅评分）

```bash
curl -s -X POST "$BASE/api/v1/client/feedback/submit" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d @"$P/fb-submit-min.json"
```

**预期** HTTP 200

```json
{
  "code": 0,
  "message": "success",
  "data": { "id": 101, "duplicated": false, "createTime": "2026-09-03 09:20:15" }
}
```

**校验点**：`duplicated=false`；`source` 缺省为 `WEB`（FB-02 列表可见）。

---

### FB-02 提交反馈（完整字段 + 低分 + 问题类型）

```bash
curl -s -X POST "$BASE/api/v1/client/feedback/submit" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d @"$P/fb-submit-full.json"
```

**预期** HTTP 200

```json
{
  "code": 0,
  "message": "success",
  "data": { "id": 102, "duplicated": false, "createTime": "2026-09-03 09:21:00" }
}
```

**校验点**：随后 FB-11 详情中 `ratingLabel="不满意"`、`issueTypes=["PERF_SLOW","UI_UX"]`、`issueTypeLabels="卡顿性能,界面体验"`、`source="CLIENT"`、`status="PENDING"`、`ip` 为客户端 IP（`X-Forwarded-For` 首段优先）。

---

### FB-03 幂等：同 fingerprint 重复提交（30 分钟窗口内）

```bash
curl -s -X POST "$BASE/api/v1/client/feedback/submit" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d @"$P/fb-submit-dup.json"
```

**预期** HTTP 200

```json
{
  "code": 0,
  "message": "success",
  "data": { "id": 102, "duplicated": true, "createTime": "2026-09-03 09:21:00" }
}
```

**校验点**：`id` **必须等于** FB-02 返回的 102；`duplicated=true`；`createTime` 是首次提交时间（非本次）；DB 未新增记录（`tbl_feedback` 条数不变）。

---

### FB-04 无 fingerprint：每次生成新记录

```bash
for i in 1 2; do
  curl -s -X POST "$BASE/api/v1/client/feedback/submit" \
    -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
    -d "{\"rating\":4,\"source\":\"WEB\"}"; echo;
done
```

**预期** HTTP 200 × 2，两条 `duplicated=false` 且 `id` 不同。

**校验点**：服务端为缺失 fingerprint 的请求生成 UUID，失去去重能力但不报错。

---

### FB-05 参数校验：rating 缺失

```bash
curl -s -X POST "$BASE/api/v1/client/feedback/submit" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"content":"没有评分"}'
```

**预期** HTTP 200

```json
{ "code": 40001, "message": "rating 不能为空", "data": null }
```

---

### FB-06 参数校验：rating 越界（0 / 6）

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

---

### FB-07 参数校验：content 超长（>500）

```bash
curl -s -X POST "$BASE/api/v1/client/feedback/submit" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d "{\"rating\":3,\"content\":\"$(python -c 'print("长"*501)')\"}"
```

**预期** HTTP 200

```json
{ "code": 40001, "message": "content 长度不能超过 500", "data": null }
```

> 无 python 时可用 `"$(printf 'a%.0s' {1..501})"` 生成 501 字符。

---

### FB-08 参数校验：未知问题类型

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

---

### FB-09 参数校验：请求体非法 JSON

```bash
curl -s -X POST "$BASE/api/v1/client/feedback/submit" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"rating":'
```

**预期** HTTP 200

```json
{ "code": 40001, "message": "请求体缺失或格式错误", "data": null }
```

---

### FB-10 列表查询（默认分页，空条件）

```bash
curl -s -X POST "$BASE/api/v1/client/feedback/list" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d '{}'
```

**预期** HTTP 200

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "list": [
      {
        "id": 102, "rating": 2, "ratingLabel": "不满意",
        "content": "客户端启动偶发卡顿…", "issueTypes": ["PERF_SLOW", "UI_UX"],
        "issueTypeLabels": "卡顿性能,界面体验", "contact": "13800000000",
        "clientVersion": "1.4.2", "source": "CLIENT", "envInfo": "Windows 11 / 1920x1080 / UA: dsh-client/1.4.2",
        "ip": "127.0.0.1", "userId": "u_1001", "userName": "张三", "department": "研发中心",
        "tenantId": "t_001", "status": "PENDING", "statusLabel": "待处理",
        "createTime": "2026-09-03 09:21:00", "updateTime": "2026-09-03 09:21:00"
      }
    ],
    "total": 4, "page": 1, "size": 20
  }
}
```

**校验点**：`list` 按 `create_time` 倒序；缺省 `page=1`、`size=20`。

---

### FB-11 列表查询（组合筛选）

```bash
curl -s -X POST "$BASE/api/v1/client/feedback/list" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d @"$P/fb-list-filter.json"
```

**预期** HTTP 200，`data.list` 只含 `rating=2` 且 `status=PENDING` 且 `source=CLIENT` 且内容/联系方式/用户名命中「卡顿」且在时间区间内的记录；`data.page=1`、`data.size=10`。

**校验点**：`keyword` 模糊匹配 `content / contact / userName` 三列；`total` 与 FB-13 概览的 `total` 一致。

---

### FB-12 列表分页参数越界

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

---

### FB-13 统计概览（与列表同条件）

```bash
curl -s -X POST "$BASE/api/v1/client/feedback/summary" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d @"$P/fb-list-filter.json"
```

**预期** HTTP 200

```json
{
  "code": 0, "message": "success",
  "data": { "total": 1, "avgRating": 2.0, "pendingCount": 1, "processingCount": 0, "doneCount": 0, "lowRatingCount": 1 }
}
```

**校验点**：`total` 与 FB-11 的 `data.total` 相等；`avgRating` 保留 1 位小数；`lowRatingCount` 统计评分 ≤ 2；空数据全为 0 且不返回 null。

---

### FB-14 详情（存在 / 不存在）

```bash
curl -s -X POST "$BASE/api/v1/client/feedback/detail/102" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json"

curl -s -X POST "$BASE/api/v1/client/feedback/detail/99999999" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json"
```

**预期** 第一条 HTTP 200，`data` 为 `FeedbackVO`（字段同 FB-10 单条）。
**预期** 第二条 HTTP 200

```json
{ "code": 40404, "message": "反馈不存在: id=99999999", "data": null }
```

---

### FB-15 状态流转 PENDING → PROCESSING → DONE

```bash
curl -s -X POST "$BASE/api/v1/client/feedback/status/102" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d '{"status":"PROCESSING"}'

curl -s -X POST "$BASE/api/v1/client/feedback/status/102" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d '{"status":"DONE"}'
```

**预期** HTTP 200，两次均返回更新后的 `FeedbackVO`：

```json
"status": "PROCESSING", "statusLabel": "处理中", "updateTime": "2026-09-03 09:40:12"
```

```json
"status": "DONE", "statusLabel": "已处理"
```

**校验点**：允许任意状态间双向调整；`updateTime` 被刷新，`createTime` 不变。

---

### FB-16 状态流转异常：空状态 / 非法状态 / 记录不存在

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

## 3. 发版轨迹 `/api/v1/client/release`（RL-01 ~ RL-15）

全部需要 Bearer Token。列表默认只返回 `PUBLISHED`，管理端需显式 `includeDraft=true`。

### RL-01 创建草稿（publishNow=false）

```bash
curl -s -X POST "$BASE/api/v1/client/release/create" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d @"$P/rel-create-draft.json"
```

**预期** HTTP 200

```json
{
  "code": 0, "message": "success",
  "data": {
    "id": 21, "version": "9.9.0-curl-draft", "title": "CURL 验证用草稿版本",
    "releaseDate": "2026-09-03", "publishTime": null,
    "status": "DRAFT", "statusLabel": "草稿",
    "latest": false, "newFlag": false,
    "contentMd": "## 新增功能\n- 支持 **批量导出** 会话明细\n…",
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

**校验点**：`publishTime=null`、`status=DRAFT`、`latest=false`；`sections` 固定返回 3 节（`FEATURE` / `FIX` / `OTHER`，按枚举顺序），标题别名匹配「新功能 / 特性 / features / 修复 / bugfixes / 其他变更」等，未识别标题归入 `OTHER`；`contentHtml` 已做安全净化（脚本/事件属性被剥离）。记录返回的 `id` 供后续场景使用（下文记作 `<DRAFT_ID>`）。

---

### RL-02 创建并立即发布

```bash
curl -s -X POST "$BASE/api/v1/client/release/create" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d @"$P/rel-create-publish.json"
```

**预期** HTTP 200，`data` 中：

```json
"status": "PUBLISHED", "statusLabel": "已发布", "publishTime": "2026-09-03 09:31:00",
"newFlag": true, "latest": true
```

**校验点**：`newFlag=true`（发布时间在 `dsh.release.new-flag-days=14` 天内）；若库中已有更高版本号，`latest` 可能为 `false`——此时改用更大的版本号重试。记 `id` 为 `<PUB_ID>`。

---

### RL-03 版本号重复 → 40901

```bash
curl -s -X POST "$BASE/api/v1/client/release/create" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d @"$P/rel-create-publish.json"
```

**预期** HTTP 200

```json
{ "code": 40901, "message": "版本号已存在: 9.9.1-curl-publish", "data": null }
```

**校验点**：版本号校验为精确匹配（trim 后），不区分大小写无关。

---

### RL-04 参数校验：version / contentMd 为空、releaseDate 格式错误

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

---

### RL-05 列表：默认只返回已发布

```bash
curl -s -X POST "$BASE/api/v1/client/release/list" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d '{}'
```

**预期** HTTP 200

```json
{
  "code": 0, "message": "success",
  "data": { "list": [ /* 仅 status=PUBLISHED */ ], "total": 3, "page": 1, "size": 20 }
}
```

**校验点**：`9.9.0-curl-draft` **不在**列表中；第一条 `latest=true`；排序规则为「版本号 semver 倒序 → 发布时间倒序 → id 倒序」。

---

### RL-06 列表：includeDraft=true 含草稿与下线

```bash
curl -s -X POST "$BASE/api/v1/client/release/list" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"includeDraft":true,"page":1,"size":50}'
```

**预期** HTTP 200，`list` 含 `DRAFT`（9.9.0-curl-draft），且草稿项 `latest=false`。

---

### RL-07 列表：关键词 / 状态 / 时间区间筛选

```bash
curl -s -X POST "$BASE/api/v1/client/release/list" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"keyword":"9.9.1","status":"PUBLISHED","includeDraft":true,"startTime":"2026-09-01","endTime":"2026-09-30 23:59:59","page":1,"size":20}'
```

**预期** HTTP 200，`total=1`，命中 `9.9.1-curl-publish`。

**校验点**：`keyword` 匹配 `version` 与 `title`；时间按 `publish_time` 过滤；时间格式非法时返回 40001（例：`startTime=2026/09/01` → `"startTime 时间格式非法: 2026/09/01"`）；`size=101` → 40001。

---

### RL-08 最新版本（前端红点检测）

```bash
curl -s -X POST "$BASE/api/v1/client/release/latest" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json"
```

**预期** HTTP 200（存在已发布版本）

```json
{ "code": 0, "message": "success", "data": { "id": 22, "version": "9.9.1-curl-publish", "latest": true, "newFlag": true, … } }
```

**预期**（库中无任何已发布版本）

```json
{ "code": 0, "message": "success", "data": null }
```

**校验点**：`data=null` 时前端不显示红点；该接口走 Redis 缓存（TTL 10m），写操作后主动 evict。

---

### RL-09 详情（存在 / 不存在）

```bash
curl -s -X POST "$BASE/api/v1/client/release/detail/<PUB_ID>" -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json"
curl -s -X POST "$BASE/api/v1/client/release/detail/99999999" -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json"
```

**预期** 第一条返回完整 `ReleaseNoteVO`；第二条：

```json
{ "code": 40403, "message": "版本不存在或已删除: id=99999999", "data": null }
```

---

### RL-10 发布草稿（幂等）

```bash
curl -s -X POST "$BASE/api/v1/client/release/publish/<DRAFT_ID>" -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json"
curl -s -X POST "$BASE/api/v1/client/release/publish/<DRAFT_ID>" -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json"
```

**预期** 两次均为 HTTP 200 且 `status=PUBLISHED`，**第二次 `publishTime` 与第一次完全相同**（幂等，不刷新发布时间）。

---

### RL-11 编辑版本（保持发布态 + 草稿转发布）

```bash
curl -s -X POST "$BASE/api/v1/client/release/update/<DRAFT_ID>" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d @"$P/rel-update.json"
```

**预期** HTTP 200

```json
{ "code": 0, "message": "success", "data": { "id": 21, "version": "9.9.0-curl-draft", "title": "CURL 验证用草稿版本（已修订）", "releaseDate": "2026-09-04", "status": "PUBLISHED", "publishTime": "<RL-10 写入的时间>", … } }
```

**校验点**：已发布版本编辑后**仍是 PUBLISHED** 且 `publishTime` 不被改写；对草稿传 `publishNow=true` 会立即发布并写入 `publishTime`。

---

### RL-12 编辑时版本号冲突 / 版本不存在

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

**校验点**：编辑自身（`version` 不变）不会误报冲突——`countByVersion` 带 `excludeId`。

---

### RL-13 下线版本

```bash
curl -s -X POST "$BASE/api/v1/client/release/offline/<DRAFT_ID>" -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json"
```

**预期** HTTP 200，`status=OFFLINE`、`statusLabel="已下线"`，`publishTime` **保留**（便于追溯与重新发布）。

**校验点**：随后 RL-05 默认列表不再包含它；RL-08 `latest` 不再返回它；重新 `publish/<DRAFT_ID>` 可恢复 `PUBLISHED`。

---

### RL-14 逻辑删除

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

**校验点**：删除后版本号被释放——再次 `create` 同版本号应成功（但历史记录仍在库中，仅逻辑删除）。

---

### RL-15 大数据量分页与排序

```bash
curl -s -X POST "$BASE/api/v1/client/release/list" -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" -d '{"includeDraft":true,"page":2,"size":2}'
```

**预期** HTTP 200，`data.page=2`、`data.size=2`、`data.total` 为参与排序的总条数（上限 `dsh.release.max-list-size=500`）；`list` 与第 1 页无重叠且整体按版本倒序。

---

## 4. 限流配置 `/api/v1/admin/rate-limit`（LT-01 ~ LT-14）

> **该前缀不需要 Token**（AuthFilter 不覆盖 `/api/v1/admin/**`）。
> ⚠️ **高危提示**：限流拦截器注册在 `/api/**`，**包含管理端自身**。切勿创建 `pathPattern=/api/**` 的规则，否则会把自己锁在外面（届时只能直连 DB 删除：`DELETE FROM tbl_api_rate_limit WHERE dsh_path_pattern='/api/**';`）。所有验证用例均针对 `/api/v1/client/feedback/submit` 这类具体路径。

### LT-01 读取兜底设置

```bash
curl -s -X POST "$BASE/api/v1/admin/rate-limit/setting/get" -H "Content-Type: application/json"
```

**预期** HTTP 200

```json
{ "code": 0, "message": "success", "data": { "id": 1, "fallback": "DB", "nodeCount": 1, "local": false, "createTime": "…", "updateTime": "…" } }
```

**校验点**：首次建表时由 `dsh.rate-limit.fallback/node-count` 播种；`id` 恒为 1（单行配置）；`local` 是 `isLocal()` 的布尔视图（`fallback=LOCAL` 时为 `true`），属序列化副产物，不影响行为。

---

### LT-02 修改兜底设置（LOCAL + 2 节点）

```bash
curl -s -X POST "$BASE/api/v1/admin/rate-limit/setting/save" \
  -H "Content-Type: application/json" -d '{"fallback":"LOCAL","nodeCount":2}'
```

**预期** HTTP 200

```json
{ "code": 0, "message": "success", "data": { "id": 1, "fallback": "LOCAL", "nodeCount": 2, "local": true, "createTime": "…", "updateTime": "…" } }
```

**校验点**：立即落库并经 Redis 广播刷新各实例（无 Redis 时由 2 分钟轮询兜底）；`LOCAL` 模式下单机限额 = `ceil(limitCount / nodeCount)`。验证后建议改回 `{"fallback":"DB","nodeCount":1}`。

---

### LT-03 兜底设置参数校验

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

---

### LT-04 规则列表（初始为空）

```bash
curl -s -X POST "$BASE/api/v1/admin/rate-limit/list" -H "Content-Type: application/json"
```

**预期** HTTP 200

```json
{ "code": 0, "message": "success", "data": [] }
```

**校验点**：空列表表示全局不限流；列表含停用规则，按 `id` 倒序。

---

### LT-05 创建规则（IP 维度，5 次 / 60 秒）

```bash
curl -s -X POST "$BASE/api/v1/admin/rate-limit/create" \
  -H "Content-Type: application/json" -d @"$P/rl-create-ip.json"
```

**预期** HTTP 200

```json
{
  "code": 0, "message": "success",
  "data": {
    "id": 1, "name": "反馈提交-IP限流", "pathPattern": "/api/v1/client/feedback/submit",
    "scope": "IP", "limitCount": 5, "windowSeconds": 60, "enabled": 1,
    "createBy": "admin", "updateBy": "admin", "createTime": "…", "updateTime": "…"
  }
}
```

**校验点**：创建后**无需重启**即生效（本实例立即重载 + 广播其他实例）。记 `id=<RULE_ID>`。

---

### LT-06 创建规则参数校验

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

---

### LT-07 路径重复 → 40001

```bash
curl -s -X POST "$BASE/api/v1/admin/rate-limit/create" \
  -H "Content-Type: application/json" -d @"$P/rl-create-ip.json"
```

**预期** HTTP 200

```json
{ "code": 40001, "message": "该路径匹配已存在", "data": null }
```

**校验点**：`path_pattern` 上有唯一索引；并发插入由 DB 仲裁。

---

### LT-08 限流生效验证（核心场景）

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

**校验点**：
1. 前 5 次成功、第 6 次 **HTTP 429**（本手册唯一非 200 的 HTTP 状态）；
2. 计数键 = `dsh:ratelimit:{ruleId}:{ip}:{pathPattern}`，**不同 API 独立计数**；
3. 等待 60 秒窗口过期后恢复可用；
4. 未被规则命中的接口（如 `/api/v1/client/release/list`）**不受影响**，同时调用仍返回 0。

---

### LT-09 CLIENT 维度验证（不同 X-Client-Id 独立计数）

先删除 LT-05 创建的 IP 规则（命令见 LT-12，把 `<RULE_ID>` 换成 LT-05 返回的 id），再创建 CLIENT 维度规则：

```bash
curl -s -X POST "$BASE/api/v1/admin/rate-limit/create" \
  -H "Content-Type: application/json" -d @"$P/rl-create-client.json"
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

**校验点**：不带 `X-Client-Id` 时降级按 IP 计数（不会误放行）。

---

### LT-10 停用规则（enabled=false）→ 不再限流

```bash
curl -s -X POST "$BASE/api/v1/admin/rate-limit/update/<RULE_ID>" \
  -H "Content-Type: application/json" -d @"$P/rl-update-disable.json"
```

**预期** HTTP 200，`data.enabled=0`、`name` 已更新为「反馈提交-IP限流（停用）」。

**校验点**：连续调用 10 次 submit **全部 HTTP 200**（停用规则不加载进缓存，等同于不存在）。

---

### LT-11 重新启用 + 手动刷新缓存

```bash
curl -s -X POST "$BASE/api/v1/admin/rate-limit/update/<RULE_ID>" \
  -H "Content-Type: application/json" -d @"$P/rl-create-ip.json"

curl -s -X POST "$BASE/api/v1/admin/rate-limit/refresh" -H "Content-Type: application/json"
```

**预期** 第一条 `data.enabled=1`；第二条：

```json
{ "code": 0, "message": "success", "data": null }
```

**校验点**：`refresh` 用于多实例场景下强制各节点重载（Redis 广播 + 2 分钟定时兜底之外的手动通道）。

---

### LT-12 删除规则 → 恢复不限流

```bash
curl -s -X POST "$BASE/api/v1/admin/rate-limit/delete/<RULE_ID>" -H "Content-Type: application/json"
```

**预期** HTTP 200

```json
{ "code": 0, "message": "success", "data": null }
```

**校验点**：随后连续 10 次 submit 全部 HTTP 200；LT-04 列表回到 `[]`。

---

### LT-13 规则不存在（update / delete）

```bash
curl -s -X POST "$BASE/api/v1/admin/rate-limit/update/99999999" -H "Content-Type: application/json" \
  -d '{"name":"n","pathPattern":"/api/v1/none","scope":"IP","limitCount":1,"windowSeconds":60}'

curl -s -X POST "$BASE/api/v1/admin/rate-limit/delete/99999999" -H "Content-Type: application/json"
```

**预期** 均为 HTTP 200

```json
{ "code": 40001, "message": "规则不存在", "data": null }
```

---

### LT-14 规则优先级：具体路径优先于通配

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

**预期**：3 次全部 **HTTP 200**（命中 10 次的宽松规则）。

**校验点**：匹配按「路径匹配串长度倒序」，长模式优先；清理时删除这两条规则（LT-12 命令）。

---

## 5. 插件与技能 `/api/v1/capability`（CP-01 ~ CP-20）

上传接口在 `/api/v1/capability/upload/**`（POST），分析接口在 `/api/v1/capability/**`（GET）。**全部需要 Bearer Token**。

### CP-01 上报插件安装成功

```bash
curl -s -X POST "$BASE/api/v1/capability/upload/install" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d @"$P/cap-install-plugin.json"
```

**预期** HTTP 200

```json
{ "code": 0, "message": "success", "data": null }
```

**校验点**：`cap_code` 不存在时自动注册进目录表（`tbl_plugin_info`）；CP-13 明细中可查到「Wall 通知插件」。

---

### CP-02 上报技能安装失败（installStatus=0）

```bash
curl -s -X POST "$BASE/api/v1/capability/upload/install" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d @"$P/cap-install-skill-fail.json"
```

**预期** HTTP 200，`code=0`。

**校验点**：写入 `tbl_skill_install_log`，`install_status=0`；后续 CP-11 概览的「安装成功率」会因此下降。

---

### CP-03 上报卸载（installAction=0）

```bash
curl -s -X POST "$BASE/api/v1/capability/upload/install" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d @"$P/cap-install-uninstall.json"
```

**预期** HTTP 200，`code=0`。

**校验点**：`ins_op=0`、`uninstall_time` 落库；卸载不计入安装成功率分子。

---

### CP-04 上传校验：缺少 clientId / clientIp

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

**校验点**：上传接口未加 `@Valid`，缺字段走业务码 1002 而非 40001。

---

### CP-05 上报调用成功

```bash
curl -s -X POST "$BASE/api/v1/capability/upload/invoke" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d @"$P/cap-invoke-ok.json"
```

**预期** HTTP 200，`code=0`。

**校验点**：`duration_ms=238`、`response_code=200` 落库，参与「平均耗时/失败率」统计。

---

### CP-06 上报调用失败（invokeStatus=0 / 500）

```bash
curl -s -X POST "$BASE/api/v1/capability/upload/invoke" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d @"$P/cap-invoke-fail.json"
```

**预期** HTTP 200，`code=0`。

---

### CP-07 上报「在用」快照（used）

```bash
curl -s -X POST "$BASE/api/v1/capability/upload/used" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d @"$P/cap-used.json"
```

**预期** HTTP 200，`code=0`。

**校验点**：`tbl_plugin_client_usage` / `tbl_skill_client_usage` 中该客户端的 `used` 标记按清单 upsert 置 1、**清单外置 0**（插件表与技能表各自独立重置）。

---

### CP-08 上报「调用中」快照（called）

```bash
curl -s -X POST "$BASE/api/v1/capability/upload/called" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d @"$P/cap-called.json"
```

**预期** HTTP 200，`code=0`。

**校验点**：`called` 标记与 `used` 相互独立；本次只含插件，故技能表的 `called` 全部归零。

---

### CP-09 批量造数据（便于趋势图有内容）

```bash
for i in $(seq 1 5); do
  curl -s -o /dev/null -X POST "$BASE/api/v1/capability/upload/invoke" \
    -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
    -d "{\"capCode\":\"dsh-wall-notifier\",\"capKind\":\"PLUGIN\",\"invokeStatus\":1,\"durationMs\":$((100+i*20)),\"responseCode\":\"200\",\"clientId\":\"MAC-CURL-000$i\",\"clientIp\":\"10.0.0.$i\",\"tenant\":\"t_001\",\"userId\":\"u_100$i\"}"
done
```

**预期** 5 次全部 `code=0`（`-o /dev/null` 时可用 `-w "%{http_code}"` 观察）。

---

### CP-10 分析接口鉴权：无 token

```bash
curl -s "$BASE/api/v1/capability/overview"
```

**预期** HTTP 200

```json
{ "code": 40101, "message": "缺失请求头 Authorization: Bearer <token>", "data": null }
```

---

### CP-11 核心指标卡 overview

```bash
curl -s "$BASE/api/v1/capability/overview?type=PLUGIN&rangeDays=7" -H "Authorization: Bearer $TOKEN"
curl -s "$BASE/api/v1/capability/overview?type=SKILL&rangeDays=30" -H "Authorization: Bearer $TOKEN"
curl -s "$BASE/api/v1/capability/overview?type=PLUGIN&startTime=2026-09-01&endTime=2026-09-30&tenantId=t_001" -H "Authorization: Bearer $TOKEN"
```

**预期** HTTP 200

```json
{
  "code": 0, "message": "success",
  "data": {
    "type": "PLUGIN", "count": 3, "installCount": 12, "invokeCount": 7, "useRatio": 83.3,
    "weekRatio": 0.0, "installWeekRatio": 20.0, "invokeWeekRatio": 40.0, "useRatioWeekRatio": -2.4
  }
}
```

**校验点**：`type` 非 `SKILL` 一律归一化为 `PLUGIN`；`rangeDays` 非 7/30/90 时回退 7；上一周期取等长紧邻窗口；上期为 0 时环比为 `0.0`（不是 `Infinity`）。

---

### CP-12 使用热度 TOP10

```bash
curl -s "$BASE/api/v1/capability/top?type=PLUGIN&rangeDays=7&metric=invokeCount" -H "Authorization: Bearer $TOKEN"
curl -s "$BASE/api/v1/capability/top?type=SKILL&metric=userCount" -H "Authorization: Bearer $TOKEN"
curl -s "$BASE/api/v1/capability/top?type=PLUGIN&metric=bogus" -H "Authorization: Bearer $TOKEN"
```

**预期** HTTP 200

```json
{
  "code": 0, "message": "success",
  "data": {
    "metric": "invokeCount",
    "items": [
      { "rank": 1, "name": "Wall 通知插件", "type": "PLUGIN", "invokeCount": 7, "userCount": 5 }
    ]
  }
}
```

**校验点**：最多 10 条，`rank` 从 1 递增；`metric` 非法时回退 `invokeCount` 并**原样回显**；`name` 可用作名称模糊过滤。

---

### CP-13 安装趋势（柱 + 折线增长率）

```bash
curl -s "$BASE/api/v1/capability/trend/install?type=PLUGIN&rangeDays=7" -H "Authorization: Bearer $TOKEN"
curl -s "$BASE/api/v1/capability/trend/install?type=PLUGIN&rangeDays=30&metric=installCount" -H "Authorization: Bearer $TOKEN"
```

**预期** HTTP 200

```json
{
  "code": 0, "message": "success",
  "data": {
    "metric": "installGrowth",
    "items": [
      { "date": "2026-08-28", "installCount": 1, "installGrowth": 0.0, "invokeCount": 0, "userCount": 0 },
      { "date": "2026-08-29", "installCount": 3, "installGrowth": 200.0, "invokeCount": 2, "userCount": 2 }
    ]
  }
}
```

**校验点**：`metric` 缺省为 `installGrowth`；首日增长率固定 `0.0`；上期为 0 时增长率为 `0.0`。

---

### CP-14 使用趋势（双 Y 轴）

```bash
curl -s "$BASE/api/v1/capability/trend/invoke?type=SKILL&rangeDays=7" -H "Authorization: Bearer $TOKEN"
```

**预期** HTTP 200

```json
{
  "code": 0, "message": "success",
  "data": { "items": [ { "date": "2026-08-28", "installCount": 0, "invokeCount": 1, "userCount": 1 } ] }
}
```

**校验点**：该接口不计算增长率——`invokeTrend` 走 `toTrendItems(aggs, false)`，`installGrowth` 恒为 `null`（Jackson 未开启非空过滤，字段仍会输出为 `"installGrowth":null`）；前端次轴使用 `userCount`。

---

### CP-15 本地安装分布（区间 / 趋势两种模式）

```bash
curl -s "$BASE/api/v1/capability/distribution?type=PLUGIN" -H "Authorization: Bearer $TOKEN"
curl -s "$BASE/api/v1/capability/distribution?type=PLUGIN&metric=INSTALL_TREND&rangeDays=7" -H "Authorization: Bearer $TOKEN"
```

**预期**（默认 `INSTALL_DIST`）

```json
{
  "code": 0, "message": "success",
  "data": {
    "metric": "INSTALL_DIST",
    "buckets": [
      { "label": "0-5 个", "userCount": 2, "installCount": 1 },
      { "label": "6-20 个", "userCount": 0, "installCount": 0 },
      { "label": "21-50 个", "userCount": 0, "installCount": 0 },
      { "label": "51-100 个", "userCount": 0, "installCount": 0 },
      { "label": "101-200 个", "userCount": 0, "installCount": 0 },
      { "label": "200+ 个", "userCount": 0, "installCount": 0 }
    ]
  }
}
```

**预期**（`INSTALL_TREND`）：6 个桶换成按日的 `MM-dd` 标签，`metric=INSTALL_TREND`。

**校验点**：区间桶固定 6 档且顺序固定；`INSTALL_DIST` 模式不看 `rangeDays`。

---

### CP-16 明细页（分页 + 排序）

```bash
curl -s "$BASE/api/v1/capability/detail?type=PLUGIN&rangeDays=7&page=1&size=20" -H "Authorization: Bearer $TOKEN"
curl -s "$BASE/api/v1/capability/detail?type=PLUGIN&sortBy=useRatio&sortDir=asc&page=1&size=5" -H "Authorization: Bearer $TOKEN"
curl -s "$BASE/api/v1/capability/detail?type=SKILL&name=报表" -H "Authorization: Bearer $TOKEN"
```

**预期** HTTP 200

```json
{
  "code": 0, "message": "success",
  "data": {
    "list": [ { "name": "Wall 通知插件", "type": "PLUGIN", "invokeCount": 7, "userCount": 5, "useRatio": 83.3 } ],
    "total": 1, "page": 1, "size": 20
  }
}
```

**校验点**：`sortBy` 仅支持 `invokeCount / useRatio`，非法回退 `invokeCount`；`sortDir` 非法回退 `desc`；`page`/`size` 缺省为 1 / 20。

---

### CP-17 明细页参数越界

```bash
curl -s "$BASE/api/v1/capability/detail?size=101" -H "Authorization: Bearer $TOKEN"
curl -s "$BASE/api/v1/capability/detail?page=0" -H "Authorization: Bearer $TOKEN"
```

**预期** 依次为 HTTP 200

```json
{ "code": 40001, "message": "size 必须在 1~100 之间", "data": null }
{ "code": 40001, "message": "page 必须 ≥ 1", "data": null }
```

---

### CP-18 单条明细（by-name）

```bash
curl -s "$BASE/api/v1/capability/detail/by-name?type=PLUGIN&name=Wall 通知插件&rangeDays=7" -H "Authorization: Bearer $TOKEN"
```

**预期** HTTP 200（命中）

```json
{
  "code": 0, "message": "success",
  "data": {
    "name": "Wall 通知插件", "type": "PLUGIN", "invokeCount": 7, "userCount": 5, "useRatio": 83.3,
    "daily": [ { "date": "2026-09-03", "installCount": 0, "invokeCount": 7, "userCount": 5 } ],
    "description": null,
    "recentActiveTime": "2026-09-03 09:10:00"
  }
}
```

**校验点**：`name` 为精确匹配（非模糊）；未命中返回：

```json
{ "code": 1001, "message": "未找到", "data": null }
```

（未命中验证：`curl -s "$BASE/api/v1/capability/detail/by-name?type=PLUGIN&name=不存在的插件" -H "Authorization: Bearer $TOKEN"`）

---

### CP-19 租户下拉

```bash
curl -s "$BASE/api/v1/capability/tenants" -H "Authorization: Bearer $TOKEN"
```

**预期** HTTP 200

```json
{
  "code": 0, "message": "success",
  "data": {
    "list": [
      { "id": "", "name": "全部租户" },
      { "id": "t_001", "name": "示例租户A" },
      { "id": "t_002", "name": "示例租户B" }
    ]
  }
}
```

**校验点**：首项固定为空 id 的「全部租户」。

---

### CP-20 上传接口鉴权 / 类型归一化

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

**预期** 第二条 HTTP 200，`code=0`（空清单 = 把该客户端所有 `used` 标记清零，不报错）。

**校验点**：`capKind` 非 `SKILL` 一律按 `PLUGIN` 处理；`items` 中 `capCode` 为空的条目被跳过。

---

## 6. 通用异常与边界（X-01 ~ X-04）

### X-01 不存在的路径

```bash
curl -s -o /dev/null -w "%{http_code}\n" -X POST "$BASE/api/v1/client/feedback/not-exist" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d '{}'
```

**预期** HTTP 404（Spring 默认错误页，不走统一响应体；traceId 仍写入日志）。

---

### X-02 方法不匹配

```bash
curl -s -o /dev/null -w "%{http_code}\n" "$BASE/api/v1/capability/overview" -H "Authorization: Bearer $TOKEN"
```

用 POST 访问 GET 接口：

```bash
curl -s -o /dev/null -w "%{http_code}\n" -X POST "$BASE/api/v1/capability/overview" -H "Authorization: Bearer $TOKEN"
```

**预期** HTTP 405（GET 接口用 POST 调用）。

---

### X-03 空 body 访问需要 body 的接口

```bash
curl -s -X POST "$BASE/api/v1/client/feedback/submit" -H "Authorization: Bearer $TOKEN"
```

**预期** HTTP 200

```json
{ "code": 40001, "message": "请求体缺失或格式错误", "data": null }
```

---

### X-04 traceId 链路

任意请求后检查响应是否可关联日志：

```bash
curl -s -D - -o /dev/null "$BASE/api/v1/capability/tenants" -H "Authorization: Bearer $TOKEN" | head -1
tail -20 "log.path_IS_UNDEFINED/dsh-manager-backend/dsh-manager-backend-MY_POD_NAME_IS_UNDEFINED.log" | grep -o '\[traceId=[^]]*\]'
```

**预期**：日志中每条访问记录带 `traceId=`，与 AccessLogInterceptor 输出的耗时/状态码一致；鉴权失败、404 也在覆盖范围内。

> 日志目录为 `log.path_IS_UNDEFINED/dsh-manager-backend/`：本机未设置 `log.path` 与 `MY_POD_NAME` 时，logback 直接把占位符字面量当成了目录/文件名。如要规范路径，启动时追加 `-Dlog.path=logs`。

---

## 7. 一键回归（顺序执行，输出简报）

```bash
cd C:/my_workspace/wangshuliang/work_trae_projects/dsh-manager/dsh-manager-backend
BASE=http://127.0.0.1:8080
TOKEN=dsh-manager-token-2026
P=external_test_docs/curl-payloads

hit() { printf '%-46s -> HTTP %s : %s\n' "$1" "$2" "$3"; }

# 登录
r=$(curl -s -w '|%{http_code}' -X POST "$BASE/api/v1/auth/login" -H "Content-Type: application/json" -d '{"username":"admin","password":"Admin2026"}')
hit "G-01 登录" "${r##*|}" "${r%%|*}"

# 反馈提交 + 幂等
r=$(curl -s -w '|%{http_code}' -X POST "$BASE/api/v1/client/feedback/submit" -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d @"$P/fb-submit-full.json")
hit "FB-02 提交完整反馈" "${r##*|}" "${r%%|*}"
r=$(curl -s -w '|%{http_code}' -X POST "$BASE/api/v1/client/feedback/submit" -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d @"$P/fb-submit-dup.json")
hit "FB-03 幂等重复提交(应 duplicated=true)" "${r##*|}" "${r%%|*}"

# 发版轨迹
r=$(curl -s -w '|%{http_code}' -X POST "$BASE/api/v1/client/release/create" -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d @"$P/rel-create-publish.json")
hit "RL-02 创建并发布" "${r##*|}" "${r%%|*}"

# 限流：建规则 → 打 6 次 → 删规则
curl -s -o /dev/null -X POST "$BASE/api/v1/admin/rate-limit/create" -H "Content-Type: application/json" -d @"$P/rl-create-ip.json"
RULE_ID=$(curl -s -X POST "$BASE/api/v1/admin/rate-limit/list" -H "Content-Type: application/json" | grep -o '"id":[0-9]*' | head -1 | cut -d: -f2)
for i in $(seq 1 6); do
  c=$(curl -s -o /dev/null -w '%{http_code}' -X POST "$BASE/api/v1/client/feedback/submit" -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d "{\"rating\":5,\"content\":\"限流验证 $i\"}")
  hit "LT-08 第 $i 次提交(第6次应429)" "$c" ""
done
curl -s -o /dev/null -X POST "$BASE/api/v1/admin/rate-limit/delete/$RULE_ID" -H "Content-Type: application/json"
hit "LT-12 删除规则 ruleId=$RULE_ID" "done" ""

# 插件与技能
curl -s -o /dev/null -X POST "$BASE/api/v1/capability/upload/install" -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d @"$P/cap-install-plugin.json"
curl -s -o /dev/null -X POST "$BASE/api/v1/capability/upload/invoke" -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d @"$P/cap-invoke-ok.json"
r=$(curl -s -w '|%{http_code}' "$BASE/api/v1/capability/overview?type=PLUGIN&rangeDays=7" -H "Authorization: Bearer $TOKEN")
hit "CP-11 overview" "${r##*|}" "${r%%|*}"
r=$(curl -s -w '|%{http_code}' "$BASE/api/v1/capability/top?type=PLUGIN&metric=invokeCount" -H "Authorization: Bearer $TOKEN")
hit "CP-12 top" "${r##*|}" "${r%%|*}"
```

**预期输出形态**

```
G-01 登录                                       -> HTTP 200 : {"code":0,...,"token":"dsh-manager-token-2026"}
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

## 8. 验证后数据清理

```sql
-- 反馈（规避保留字列：dsh_content / dsh_status / dsh_source）
DELETE FROM tbl_feedback WHERE fingerprint LIKE 'fp-curl-%' OR dsh_content LIKE '限流验证%';

-- 发版轨迹（逻辑删除列 is_enabled；版本号列 dsh_version）
UPDATE tbl_release_note SET is_enabled = 0 WHERE dsh_version LIKE '9.9.%curl%';
-- 需要彻底物理删除时：
-- DELETE FROM tbl_release_note WHERE dsh_version LIKE '9.9.%curl%';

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
```

清理后调用 `POST /api/v1/admin/rate-limit/refresh` 与 `POST /api/v1/admin/track-config/refresh` 强制各实例重载缓存。
