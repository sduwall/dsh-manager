# dsh-manager 客户端对接文档

> 适用版本：dsh-manager-backend（含能力分析 + 埋点 + 反馈）
> 基础依赖：MySQL 5.7.28 + Redis 7 + Spring Boot
> 文档路径：`external_test_docs/客户端对接.md`
> 关联文档：`external_test_docs/testing.md`（86 个 curl 场景覆盖三类事件）

---

## 0. 一句话总览

> **客户端 SDK 只用一条通道：`POST /api/v1/track`（埋点上报）。**
>
> 三类业务信息（用户反馈 / 插件技能安装 / 插件技能调用）通过**事件名 + properties 子字段**区分，后端的 `FeedbackTrackConsumer` 与 `CapabilityTrackConsumer` 会按事件名自动分流，分别写入 `tbl_feedback` / `tbl_plugin_*_log` / `tbl_skill_*_log`，与直传接口落的是同一张表。
>
> 直传接口（`/api/v1/capability/upload/install`、`/api/v1/client/feedback/submit` 等）作为「需要实时落表」的低延迟备选通道，存在但**不是接入首选**。

```
                          客户端 SDK
                              │
                              ▼
                 POST /api/v1/track (批量，HTTP 202)
                              │
       ┌──────────────────────┼──────────────────────┐
       ▼                      ▼                      ▼
 feedback_submit     capability_install       capability_invoke
 (客户端五星反馈)    (用户装/卸某插件/技能)   (用户调一次某插件/技能)
       │                      │                      │
       ▼                      ▼                      ▼
 FeedbackTrackConsumer  CapabilityTrackConsumer  CapabilityTrackConsumer
       │                      │                      │
       ▼                      ▼                      ▼
   tbl_feedback    tbl_plugin_install_log  tbl_plugin_invoke_log
                   tbl_skill_install_log   tbl_skill_invoke_log
                   (同时 upsert 到 tbl_*_info)
```

---

## 1. 客户端 SDK 必须保证的四件事

| # | 约定 | 说明 |
|---|---|---|
| 1 | **一条事件通道** | 所有业务事件都走 `POST /api/v1/track`，**不要**跨业务调用其它通道（除非要求低延迟直传，见 §6） |
| 2 | **messageId 全局唯一** | 每条事件必须带 `messageId`（建议 UUID v4）。重发同 `messageId` 不会被消费，避免重试产生重复 |
| 3 | **clientId / clientIp 必填** | 机器维度的强标识，缺失时服务端 fail-fast 40001 |
| 4 | **鉴权** | 所有请求带 `Authorization: Bearer <token>`；缺失 → 40101 |

---

## 2. 接口端点速查

| 方法 | 路径 | 鉴权 | 用途 | 优先级 |
|---|---|---|---|---|
| POST | `/api/v1/track` | ✅ Bearer | **统一埋点上报（首选）**；批量 ≤20 | **★★★★★** |
| GET  | `/api/v1/track/config?appId=xxx` | ✅ Bearer | 拉取事件配置（哪些事件上报、采样率） | ★★★★ |
| POST | `/api/v1/client/feedback/submit` | ✅ Bearer | 反馈直传（跳过消费链路、立即落 `tbl_feedback`） | ★★（备选） |
| POST | `/api/v1/capability/upload/install` | ✅ Bearer | 能力安装直传（立即落 `*_install_log`） | ★★（备选） |
| POST | `/api/v1/capability/upload/invoke` | ✅ Bearer | 能力调用直传 | ★★（备选） |
| POST | `/api/v1/capability/upload/used` | ✅ Bearer | 客户端在用能力清单快照 | ★★（备选） |
| POST | `/api/v1/capability/upload/called` | ✅ Bearer | 客户端正在调用能力清单快照 | ★★（备选） |
| GET  | `/api/v1/capability/client/usage` | ✅ Bearer | 查询某客户端当前在用/调用快照（回答「当前在用哪些」） | ★★★ |
| POST | `/api/v1/admin/track-config/list` | ❌ 内部 | 后台：列埋点配置 | — |
| POST | `/api/v1/admin/track-config/create` | ❌ 内部 | 后台：建埋点配置 | — |
| POST | `/api/v1/admin/track-config/update/{id}` | ❌ 内部 | 后台：改埋点配置 | — |
| POST | `/api/v1/admin/track-config/delete/{id}` | ❌ 内部 | 后台：删埋点配置 | — |
| POST | `/api/v1/admin/track-config/refresh` | ❌ 内部 | 后台：强制各实例重载配置缓存 | — |
| POST | `/api/v1/admin/rate-limit/**` | ❌ 内部 | 后台：限流规则管理 | — |
| GET  | `/api/v1/capability/overview\|top\|trend/*\|distribution\|detail\|tenants` | ✅ Bearer | 管理员视角：能力分析查询 | — |
| POST | `/api/v1/client/release/**` | ✅ Bearer | 发版轨迹（独立模块，与埋点无关） | — |

> 鉴权矩阵详见 `testing.md` §4.0.1。`/api/v1/admin/**` 兜底靠网关/内网隔离。

---

## 3. 核心通道 `/api/v1/track` — 客户端主接入

### 3.1 请求体

```jsonc
POST /api/v1/track
Authorization: Bearer dsh-manager-token-2026
Content-Type: application/json

{
  "appId": "dsh-client",                          // 必填，用于查配置
  "batch": [                                      // 必填，1~20 条
    {
      "messageId": "MSG-uuid-001",                // 必填，全局唯一（建议 UUID v4）
      "event":     "feedback_submit",             // 必填，事件名（见 §3.3）
      "type":      "track",                       // 选填，固定 "track"
      "clientId":  "MAC-CURL-0001",                // 必填，机器 ID
      "clientIp":  "10.0.0.1",                     // 选填，缺省由服务端从 X-Forwarded-For 兜底
      "tenant":    "t_001",                        // 选填
      "userId":    "u_1001",                       // 选填
      "userName":  "张三",                         // 选填
      "properties": {                              // 选填，业务字段（依 event 变）
        // ... 各类事件专用字段见 §3.3
      },
      "ts":        "2026-09-03 10:23:45",          // 可选，服务端解析失败时回退 NOW()
      "context":   { /* UA/os/分辨率等环境信息 */ }
    }
  ]
}
```

### 3.2 响应

```json
{ "code": 0, "message": "accepted", "data": { "accepted": 1, "skipped": 0 } }
```

- HTTP 状态码：**202 Accepted**（不是 200，原因见 `TrackController` 的 `@ResponseStatus(ACCEPTED)`）。
- `accepted` = 实际入库数；`skipped` = 因 `uk_msg_id(message_id)` 命中而被 `INSERT IGNORE` 跳过的数（重发保护）。
- 失败：`code=40001`（参数校验，例如必填缺失、批量超额）、`code=40101`（未鉴权）、`HTTP 429`（被接口限流拦截）。

> 走 `/api/v1/track` 通道的事件，**入库后**由 `FeedbackTrackConsumer` / `CapabilityTrackConsumer` 定期消费（默认 30s 一次轮询，可调），按 `event` 名分流到业务表。消费位点存 `tbl_track_consumer_offset`，断点续消费。

### 3.3 三个事件名（核心契约）

> ⚠️ 这是接入时的**唯一契约**。客户端 SDK 按下表三个事件名拼接 `event` + `properties`，其余自由扩展（会留在 `tbl_track_events` 通用明细）。

#### 3.3.1 `feedback_submit` — 客户端五星反馈

| 字段 (在 `properties` 内) | 必填 | 类型 | 说明 |
|---|---|---|---|
| `rating` | ✅ | int 1~5 | 评分；非法直接丢弃，不阻塞位点推进 |
| `content` | ❌ | string ≤500 | 反馈文字 |
| `issueTypes` | ❌ | string[] | 问题类型 code（`PERF_SLOW` / `UI_UX` / `CRASH` 等），非法 code 跳过 |
| `contact` | ❌ | string ≤64 | 联系方式 |
| `clientVersion` | ❌ | string ≤64 | 客户端版本 |
| `envInfo` | ❌ | string ≤1000 | UA / 分辨率等 |
| `department` | ❌ | string ≤128 | 部门（与后端用户在反馈页填的一致） |
| `anonymousId` | ❌ | string | 替代 userId，未登录态用 |

**完整示例（一条五星带文字评论）：**
```jsonc
{
  "appId":  "dsh-client",
  "batch": [
    {
      "messageId": "fb-uuid-001",
      "event":     "feedback_submit",
      "clientId":  "MAC-CURL-0001",
      "clientIp":  "10.0.0.1",
      "userId":    "u_1001",
      "userName":  "张三",
      "tenant":    "t_001",
      "properties": {
        "rating":        4,
        "content":       "切换租户时偶发白屏",
        "issueTypes":    ["UI_UX", "PERF_SLOW"],
        "contact":       "zhangsan@example.com",
        "clientVersion": "1.4.2",
        "envInfo":       "UA=...;resolution=1920x1080",
        "department":    "研发中心"
      },
      "ts": "2026-09-03 10:23:45"
    }
  ]
}
```

> 后端 `FeedbackTrackConsumer` 把 `messageId` 写入 `tbl_feedback.fingerprint`（复用 `uk_fingerprint` 实现幂等），重放同一条埋点会自动跳过。

#### 3.3.2 `capability_install` — 客户端安装 / 卸载

| 字段 (在 `properties` 内) | 必填 | 类型 | 说明 |
|---|---|---|---|
| `capCode` | ✅ | string | 插件/技能编码；首次遇到会自动注册到 `tbl_*_info` |
| `capKind` | ❌ | string | `PLUGIN` / `SKILL`，缺省 = `PLUGIN` |
| `capName` | ❌ | string | 名称，注册时写入 |
| `capVersion` | ❌ | string | 版本号 |
| `installAction` | ❌ | int 0/1 | 1-安装 0-卸载，默认 1 |
| `installStatus` | ❌ | int 0/1 | 1-成功 0-失败，默认 1 |

**完整示例（成功安装 v0.1.5 插件）：**
```jsonc
{
  "appId":  "dsh-client",
  "batch": [
    {
      "messageId":   "cap-install-uuid-001",
      "event":       "capability_install",
      "clientId":    "MAC-CURL-0001",
      "clientIp":    "10.0.0.1",
      "userId":      "u_1001",
      "userName":    "张三",
      "tenant":      "t_001",
      "properties": {
        "capCode":       "dsh-wall-notifier",
        "capKind":       "PLUGIN",
        "capName":       "Wall 通知插件",
        "capVersion":    "0.1.5",
        "installAction": 1,
        "installStatus": 1
      },
      "ts": "2026-09-03 10:23:45"
    }
  ]
}
```

> 后端 `CapabilityTrackConsumer` 先按 `(capCode, capKind)` 调用 `upsertCapabilityInfo` 注册目录，再调用 `insertInstallLog` 写入 `tbl_plugin_install_log` / `tbl_skill_install_log`（按 `capKind` 路由分表）。

#### 3.3.3 `capability_invoke` — 客户端调用一次

| 字段 (在 `properties` 内) | 必填 | 类型 | 说明 |
|---|---|---|---|
| `capCode` | ✅ | string | 同上 |
| `capKind` | ❌ | string | 同上 |
| `capName` | ❌ | string | 同上 |
| `capVersion` | ❌ | string | 同上 |
| `invokeStatus` | ❌ | int 0/1 | 1-成功 0-失败，默认 1 |
| `durationMs` | ❌ | int | 调用耗时（毫秒） |
| `responseCode` | ❌ | string | 响应码（200 / 500 等） |

**完整示例（成功调用 200，238ms）：**
```jsonc
{
  "appId":  "dsh-client",
  "batch": [
    {
      "messageId":   "cap-invoke-uuid-001",
      "event":       "capability_invoke",
      "clientId":    "MAC-CURL-0001",
      "clientIp":    "10.0.0.1",
      "userId":      "u_1001",
      "userName":    "张三",
      "tenant":      "t_001",
      "properties": {
        "capCode":      "dsh-wall-notifier",
        "capKind":      "PLUGIN",
        "capVersion":   "0.1.5",
        "invokeStatus": 1,
        "durationMs":   238,
        "responseCode": "200"
      },
      "ts": "2026-09-03 10:24:18"
    }
  ]
}
```

### 3.4 其它事件（不消费分流，留在通用明细表 `tbl_track_events`）

| event 示例 | 用途 |
|---|---|
| `client_start` | 客户端启动耗时 |
| `click_btn` | 重要按钮点击 |
| `page_render` | 页面渲染耗时 |
| `network_error` | 网络异常 |
| `ab_exposure` | A/B 实验曝光 |
| ... | 任何想采集的客户端行为 |

> 这些事件**不**会被自动消费到业务表，只进 `tbl_track_events`；分析师通过 BI 工具（消费下游）按需聚合。完整 curl 场景见 `testing.md` §4.6（TR-01 ~ TR-13）。

### 3.5 客户端 SDK 最小实现（推荐）

> 这是给前端 SDK 维护者的"5 分钟接入版"。

```ts
// === 配置：启动时拉一次，启动/启动后每 5 分钟刷一次 ===
class TrackClient {
  private cfg = new Map<string, { enabled: boolean; rate: number }>();

  async init(appId: string) {
    const r = await fetch(`/api/v1/track/config?appId=${encodeURIComponent(appId)}`, {
      headers: { Authorization: `Bearer ${this.token()}` },
    });
    const j = await r.json();
    for (const e of j.data.events) {
      this.cfg.set(e.dsh_event, { enabled: !!e.dsh_enabled, rate: e.dsh_sample_rate });
    }
    setTimeout(() => this.init(appId), 5 * 60 * 1000);
  }

  /** 上报一条事件（自动做配置判定 + 抽样 + 批量聚合） */
  async track(event: string, properties?: Record<string, any>, extraCtx?: Record<string, any>) {
    const c = this.cfg.get(event);
    if (!c?.enabled) return;                       // 关闭
    if (Math.random() > c.rate) return;            // 抽样
    this.queue.push({
      messageId: crypto.randomUUID(),
      event,
      clientId: getClientId(),
      clientIp: getClientIp(),
      userId:   getUserId(),
      userName: getUserName(),
      tenant:   getTenant(),
      properties, context: extraCtx,
      ts: new Date().toISOString(),
    });
    this.flushSoon();
  }

  /** 业务封装：五星反馈 */
  feedbackSubmit(rating: number, content: string, issueTypes?: string[]) {
    return this.track('feedback_submit', { rating, content, issueTypes });
  }

  /** 业务封装：装机 */
  capInstall(cap: { code: string; kind: 'PLUGIN' | 'SKILL'; version: string; ok: boolean }) {
    return this.track('capability_install', {
      capCode: cap.code, capKind: cap.kind, capVersion: cap.version,
      installAction: 1, installStatus: cap.ok ? 1 : 0,
    });
  }

  /** 业务封装：调用 */
  capInvoke(cap: { code: string; kind: 'PLUGIN' | 'SKILL'; version: string; durationMs: number; ok: boolean; resp: string }) {
    return this.track('capability_invoke', {
      capCode: cap.code, capKind: cap.kind, capVersion: cap.version,
      invokeStatus: cap.ok ? 1 : 0,
      durationMs: cap.durationMs, responseCode: cap.resp,
    });
  }

  // === 内部：批量聚合 + flush ===
  private queue: any[] = [];
  private flushSoon = debounce(() => this.flush(), 500);
  private async flush() {
    if (this.queue.length === 0) return;
    const batch = this.queue.splice(0, 20);
    await fetch('/api/v1/track', {
      method: 'POST',
      headers: { Authorization: `Bearer ${this.token()}`, 'Content-Type': 'application/json' },
      body: JSON.stringify({ appId: 'dsh-client', batch }),
    });
  }
  private token() { /* 从登录态拿 */ return 'dsh-manager-token-2026'; }
}

const TC = new TrackClient();
TC.init('dsh-client').then(() => TC.feedbackSubmit(4, '切换租户时偶发白屏', ['UI_UX', 'PERF_SLOW']));
```

---

## 4. 配置拉取 `/api/v1/track/config` — 控制台开关

```bash
GET /api/v1/track/config?appId=dsh-client
Authorization: Bearer dsh-manager-token-2026
```

```json
{
  "code": 0,
  "data": {
    "appId":    "dsh-client",
    "enabled":  true,
    "events": [
      { "dsh_event": "client_start",   "dsh_enabled": 1, "dsh_sample_rate": 1.0 },
      { "dsh_event": "feedback_submit","dsh_enabled": 1, "dsh_sample_rate": 1.0 },
      { "dsh_event": "capability_install","dsh_enabled": 1, "dsh_sample_rate": 1.0 },
      { "dsh_event": "capability_invoke", "dsh_enabled": 1, "dsh_sample_rate": 0.1 }
    ],
    "updatedAt": "2026-09-03 10:20:00"
  }
}
```

- 后台管理：`tbl_track_config`（参见 `sql/20260903/tables.sql` A-3 配置表）
- 后台维护 `/api/v1/admin/track-config/*`，完事调 `/refresh` 强刷各实例本地缓存
- 客户端缓存：5 分钟（`dsh.track.config-cache-ttl`），过期自动重拉
- 服务端消费：`tbl_track_consumer_offset` 持久化位点（按 `consumer_name` 分键），单批 20 行

> **不响应配置的事件**默认按 enabled=1, rate=1.0 处理（容错）——后台漏配不会阻塞上报。

---

## 5. 直传接口（备选，跳过消费链路、立即落表）

> 什么时候用直传？
> - 当你需要**调用后立刻可见**（不想等 ~30s 消费窗口），用直传。
> - 直传与埋点消费**共享同一张业务表**（`tbl_feedback` / `tbl_plugin_*_log` 等），重发时**靠 messageId 唯一键静默跳过**，互不干扰。

### 5.1 反馈直传 `/api/v1/client/feedback/submit`

```jsonc
POST /api/v1/client/feedback/submit
Authorization: Bearer dsh-manager-token-2026

{
  "rating":        4,                              // 必填 1~5
  "content":       "切换租户时偶发白屏",
  "issueTypes":    ["UI_UX","PERF_SLOW"],
  "contact":       "zhangsan@example.com",
  "clientVersion": "1.4.2",
  "source":        "CLIENT",
  "envInfo":       "UA=...",
  "fingerprint":   "fb-uuid-001",                  // 客户端生成幂等键
  "userId":        "u_1001", "userName": "张三",
  "department":    "研发中心", "tenantId": "t_001"
}
```

> 直传接口用 `fingerprint` 字段做幂等（窗口内合并），埋点接口则用 `messageId`。两者字段不同，须注意。

### 5.2 能力事件直传

| 路径 | 入参 DTO | 等价埋点 event |
|---|---|---|
| `POST /api/v1/capability/upload/install` | `CapabilityInstallUpload` | `capability_install` |
| `POST /api/v1/capability/upload/invoke`  | `CapabilityInvokeUpload`  | `capability_invoke`  |
| `POST /api/v1/capability/upload/used`    | `CapabilityUsageUpload`（含 `items[]`） | （无对应埋点 event） |
| `POST /api/v1/capability/upload/called`  | `CapabilityUsageUpload`（含 `items[]`） | （无对应埋点 event） |

**install 直传示例：**
```jsonc
POST /api/v1/capability/upload/install

{
  "messageId":     "cap-install-uuid-001",          // 直传也建议带，幂等键
  "capCode":       "dsh-wall-notifier",
  "capKind":       "PLUGIN",
  "capVersion":    "0.1.5",
  "installAction": 1,
  "installStatus": 1,
  "tenant":        "t_001",
  "userId":        "u_1001",
  "userName":      "张三",
  "clientId":      "MAC-CURL-0001",
  "clientIp":      "10.0.0.1"
}
```

**used 直传示例（清单快照）：**
```jsonc
POST /api/v1/capability/upload/used

{
  "clientId":  "MAC-CURL-0001",
  "clientIp":  "10.0.0.1",
  "tenant":    "t_001",
  "userId":    "u_1001",
  "userName":  "张三",
  "items": [
    { "capCode": "dsh-wall-notifier", "capKind": "PLUGIN", "capVersion": "0.1.5" },
    { "capCode": "skill-excel-report","capKind": "SKILL",  "capVersion": "1.0.0" }
  ]
}
```

> `used` / `called` 走的是「客户端当前在用快照」语义，**没有对应埋点 event 名**——这两条只能用直传，不能用埋点。

---

## 6. 何时选哪条通道（决策表）

| 场景 | 首选通道 | 备选 |
|---|---|---|
| 用户点 ★ + 输入文字 | `/api/v1/track`（event=`feedback_submit`） | `/api/v1/client/feedback/submit`（需立即见效时） |
| 用户装了某个插件 | `/api/v1/track`（event=`capability_install`） | `/api/v1/capability/upload/install`（需立即见效时） |
| 用户调用了一次插件 | `/api/v1/track`（event=`capability_invoke`） | `/api/v1/capability/upload/invoke`（需立即见效时） |
| **客户端当前在用**的能力清单快照 | `/api/v1/capability/upload/used`（精确全量归零） | ✅ 埋点 `capability_install/invoke` 增量维护（卸载置 0） |
| **客户端正在调用**的能力清单快照 | `/api/v1/capability/upload/called`（精确全量归零） | ✅ 埋点 `capability_invoke` 增量维护 |
| **查询某客户端当前在用/调用** | `GET /api/v1/capability/client/usage` | 两条通道共用同一快照，统一查询 |
| SDK 自动采集（启动耗时/按钮点击/异常等） | `/api/v1/track`（自定义 event 名） | 无 |

**建议：**
- ✅ 默认**全埋点**（`/api/v1/track`）——SDK 简单、批量聚合降低服务端压力、配置中心能一键开关 + 采样
- ✅ 仅在「需要立即可见」或「客户端清单快照」时切到直传
- ❌ **不要**混用：同一个 `capCode` 的 install 既打埋点又打直传，会被各自的 `messageId`/`capability.install.fingerprint` 各自幂等，不会重复，但**会增加运维复杂度**

---

## 7. 错误码速查

| code | message | HTTP | 触发 |
|---|---|---|---|
| `0`    | `success` | 200 | 正常 |
| `0`    | `accepted` | **202** | `/api/v1/track` 上报成功 |
| `40001`| `请求体缺失或格式错误` | 200 | 参数校验（必填缺、时间/批量超上限、字段超长 等） |
| `40101`| `未授权` | 401 | 缺 / 错 token |
| `40301`| `禁止访问` | 200 | 鉴权失败（一般 40101） |
| `1001` | `未找到` | 200 | `/capability/detail/by-name` 未命中 |
| `40403`| `RELEASE_NOT_FOUND` | 200 | 发版轨迹删除/查询不存在 |
| `40901`| `DUPLICATE` | 200 | 发版轨迹重复版本号 |
| — | — | **429** | `ApiRateLimitInterceptor` 拦截；不走统一响应体 |

> **批量上报限制**：单批 ≤20 条（`dsh.track.max-batch-size`），超出 → 40001。客户端 SDK 应做聚合（500ms 节流、20 条/批）。

---

## 8. 接入自检清单

- [ ] 三类业务（反馈 / 装机 / 调用）已封装 `feedbackSubmit` / `capInstall` / `capInvoke` 三个方法到 SDK
- [ ] 所有事件都走 `/api/v1/track`（除 used/called 与低延迟直传需求）
- [ ] 启动时调 `/api/v1/track/config?appId=...` 缓存配置，5 分钟定时刷
- [ ] `messageId` 用 UUID v4 生成；**重试不重生成**
- [ ] `clientId` / `clientIp` 必填；登录态 `userId` / `userName` 携带
- [ ] 鉴权 token 从登录态拿，所有请求带头
- [ ] 单批 ≤20 条；节流 500ms / 客户端低活跃期再降速
- [ ] 时间字符串统一 `yyyy-MM-dd HH:mm:ss`，**不传时区后缀**（服务端不识别）
- [ ] 与 `testing.md` 的 §4 链路联调：G-01 登录 → FB / RL / LT / CP / TR 全场景过一遍

---

## 9. 链路速查图

```
   ┌─────────────────────────────────────────────┐
   │ 客户端 SDK（feedbackSubmit / capInstall /   │
   │   capInvoke / track 自定义事件）             │
   └──────────────────┬──────────────────────────┘
                      │  POST /api/v1/track
                      ▼
            ┌──────────────────────┐
            │ TrackController      │
            │ TrackService.report  │
            └──────────┬───────────┘
                       │ INSERT IGNORE（uk_msg_id 幂等）
                       ▼
              tbl_track_events (原始明细，保留 90 天)
                       │
        ┌──────────────┼─────────────────────┐
        ▼              ▼                     ▼
 FeedbackTrackConsumer  CapabilityTrackConsumer   （其它事件）
 消费 feedback_submit    消费 capability_install
                        消费 capability_invoke
        │              │                     │
        ▼              ▼                     ▼
  tbl_feedback    tbl_plugin_install_log   tbl_track_events
 (5星映射)        tbl_plugin_invoke_log    (通用明细，供 BI / 数仓)
                  tbl_skill_install_log
                  tbl_skill_invoke_log
                  + 同步 tbl_{plugin,skill}_info (cap_code 唯一)
```
