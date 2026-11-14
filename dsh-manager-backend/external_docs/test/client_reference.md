# dsh-manager 客户端对接文档
> **归档说明**：本文为历史版本设计/测试文档，描述的是已下线的「静态共享 Token + 管控台密码登录」鉴权。
> 自 OIDC 单点登录接入后，凭据一律由环境变量注入（见根目录 README「本地配置与凭据」），
> 文中 token / 口令字面量均已替换为占位符，请勿当作可用凭据。


> 适用版本：dsh-manager-backend（含能力分析 + 埋点 + 反馈）
> 基础依赖：MySQL 5.7.28 + Redis 7 + Spring Boot
> 文档路径：`external_docs/test/client_reference.md`
> 关联文档：`external_docs/test/testing.md`（埋点 curl 场景覆盖 12 类事件）

---

## 0. 一句话总览

> **客户端 SDK 只用一条通道：`POST /api/v1/track`（埋点上报）。**
>
> 全部业务信息通过**事件名（`entry_key`）+ 业务维度（`entry_detail`）子字段**区分，后端的 `FeedbackTrackConsumer` 与 `CapabilityTrackConsumer` 会按 `entry_key` 自动分流，分别写入 `tbl_feedback` / `tbl_plugin_*_log` / `tbl_skill_*_log`，与直传接口落的是同一张表。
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
 user_feedback | plugin_market_install/uninstall/invoke | skillhub_skill_install/uninstall/invoke
 local_plugin_upload/local_skill_upload | plugin_install_detail/skill_install_detail
 client_app_download
 （见 §3.3 共 12 类事件，后端按 entry_key 分流到对应消费者）
       │                      │                      │
       ▼                      ▼                      ▼
 FeedbackTrackConsumer  CapabilityTrackConsumer  CapabilityTrackConsumer
       │                      │                      │
       ▼                      ▼                      ▼
   tbl_feedback    tbl_plugin_install_log  tbl_plugin_invoke_log
                   tbl_skill_install_log   tbl_skill_invoke_log
                   (同时 upsert 到 tbl_*_info，含 cap_desc)
```

---

## 1. 客户端 SDK 必须保证的四件事

| # | 约定 | 说明 |
|---|---|---|
| 1 | **一条事件通道** | 所有业务事件都走 `POST /api/v1/track`，**不要**跨业务调用其它通道（除非要求低延迟直传，见 §6） |
| 2 | **`entry_detail.messageId` 全局唯一** | 每条事件的幂等键 `messageId` 必须写在 `entry_detail` 内（建议 UUID v4）。**缺省时后端会自动补 UUID v4**——但客户端生成更稳妥。重发同 `messageId` 不会被消费，避免重试产生重复 |
| 3 | **`clientId` / `clientIp` 必填** | 机器维度的强标识，缺失时服务端 fail-fast 40001 |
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
| POST | `/api/v1/capability/upload/used` | ✅ Bearer | 客户端在用能力清单快照；`profile` 带当前 dsh 环境（如 `web`），`items[].capVersion` 必填，无版本项被忽略 | ★★（备选） |
| POST | `/api/v1/capability/upload/called` | ✅ Bearer | 客户端正在调用能力清单快照；同上，`profile` 与版本规则一致 | ★★（备选） |
| GET  | `/api/v1/capability/client/usage` | ✅ Bearer | 查询某客户端当前在用/调用快照；可传 `profile` 只看某个 dsh 环境，不传则不过滤；每行返回 `profile` / `userId` / `userName` | ★★★ |
| GET  | `/api/v1/capability/client/list` | ✅ Bearer | 管控端：上报过快照的客户端分页列表（keyword/page/size/可选 `profile`），按 `client_id + profile` 分行并返回用户，keyword 可匹配环境名/用户名 | ★★★ |
| GET  | `/api/v1/capability/profiles` | ✅ Bearer | 「安装环境」下拉原始值：6 张事实表真实出现过的 `profile`（含空串「未指定」），前端自行补首项「全部环境」 | ★★★ |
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
Authorization: Bearer <OIDC_ACCESS_TOKEN>
Content-Type: application/json

{
  "appId": "dsh-client",                          // 必填，用于查配置
  "batch": [                                      // 必填，1~20 条
    {
      "entry_key":  "user_feedback",              // 必填，事件名（见 §3.3，原 event）
      "type":       "track",                      // 选填，固定 "track"
      "clientId":   "MAC-CURL-0001",              // 必填，机器 ID
      "clientIp":   "10.0.0.1",                   // 选填，缺省由服务端从 X-Forwarded-For 兜底
      "tenantId":   "t_001",                      // 选填
      "tenantName": "研发中心租户",               // 选填
      "userId":     "u_1001",                     // 选填
      "userName":   "张三",                       // 选填
      "anonymousId": "anon-abc",                  // 选填，未登录态用
      "timestamp":  "2026-09-03 10:23:45",        // 选填（原 ts），服务端解析失败回退 NOW()
      "context":    { /* UA/os/分辨率等环境信息 */ },
      "entry_detail": {                           // 必填，业务维度（原 properties）
        "messageId": "MSG-uuid-001",             // 建议填，全局唯一（UUID v4），幂等键；缺省时后端自动补 UUID v4
        // ... 各事件专用字段见 §3.3
      }
    }
  ]
}
```

> **契约要点（v2 改名）**：`event` → `entry_key`；`properties` → `entry_detail`；`messageId` 从顶层移除，**必须放进 `entry_detail.messageId`**（缺省时后端补 UUID v4）；`tenant` → `tenantId`；`ts` → `timestamp`。服务端据此做幂等（唯一索引 `uk_msg_id`）。

### 3.2 响应

```json
{ "code": 0, "message": "accepted", "data": { "accepted": 1, "skipped": 0 } }
```

- HTTP 状态码：**202 Accepted**（不是 200，原因见 `TrackController` 的 `@ResponseStatus(ACCEPTED)`）。
- `accepted` = 实际入库数；`skipped` = 因 `uk_msg_id(message_id)` 命中而被 `INSERT IGNORE` 跳过的数（重发保护）。
- 失败：`code=40001`（参数校验，例如必填缺失、批量超额）、`code=40101`（未鉴权）、`HTTP 429`（被接口限流拦截）。

> 走 `/api/v1/track` 通道的事件，**入库后**由 `FeedbackTrackConsumer` / `CapabilityTrackConsumer` 定期消费（默认 30s 一次轮询，可调），按 `entry_key` 名分流到业务表。消费位点存 `tbl_track_consumer_offset`，断点续消费。

### 3.3 十二个事件名（核心契约）

> ⚠️ 这是接入时的**唯一契约**。客户端 SDK 按下表 12 个 `entry_key` 拼接 `entry_detail`，其余自由扩展（会留在 `tbl_track_events` 通用明细，不进业务表）。
>
> 公共约定：**每个 `entry_detail` 都必须含 `messageId`**（全局唯一，幂等键；缺省时后端自动补 UUID v4）。`capKind` **完全由 `entry_key` 前缀推断**（含 `_skill_` → `SKILL`，其余 → `PLUGIN`），**客户端一律不传，即便写在 `entry_detail` 里也会被服务端忽略**（见 `CapabilityTrackConsumer.kindOf`）。

#### 3.3.0 公共字段（所有事件通用）

| 字段（在 `entry_detail` 内） | 必填 | 类型 | 含义（用途 / 落点） |
|---|---|---|---|
| `messageId` | ✅* | string | **全局唯一幂等键**（建议 UUID v4）。服务端落 `tbl_track_events.message_id`，`user_feedback` 还落 `tbl_feedback.fingerprint`（UK）；重发同值会被 `uk_msg_id` 静默跳过。**缺省时后端自动补 UUID v4**。 |
| `capCode` | 部分必填 | string | **能力编码**；首次遇到自动 upsert 到 `tbl_plugin_info`（PLUGIN）或 `tbl_skill_info`（SKILL）。**仅 6 个市场事件必填**：`plugin_market_install/uninstall/invoke`、`skillhub_skill_install/uninstall/invoke`——缺失整条丢弃。其他 5 类事件不要传：`local_*_upload` 用 `capName` 兜底建档，`*_install_detail` / `client_app_download` 不写目录表。 |
| `capKind` | ❌ 不传 | string | **能力类型**（PLUGIN / SKILL），**服务端按 `entry_key` 前缀推断，客户端不传**；即便写在 `entry_detail` 里也会被忽略（`CapabilityTrackConsumer` 不读该字段）。 |
| `capName` | ❌ | string | **能力名称**，注册时写入 `tbl_*_info.cap_name`。`local_*_upload` 中作为目录建档主标识（`capCode` 缺省时由 `capName` 兜底为 `cap_code`）。 |
| `capVersion` | ❌ | string | **版本号**，写入 `tbl_*_info.cap_version` 与业务日志（`tbl_*_install_log.cap_version`、`tbl_*_invoke_log.cap_version`）。`client_app_download` 中用作"按版本号聚合下载量"。 |

> `*messageId` 对 `user_feedback` / `client_app_download` 不强制（后端兜底补 UUID），但建议客户端主动填，便于追溯。
> `capCode` 仅限 6 个市场事件必填，其他 5 类详见各事件章节。

#### 3.3.1 `user_feedback` — 用户反馈（消费方 `FeedbackTrackConsumer`）

| 字段（在 `entry_detail` 内） | 必填 | 类型 | 含义（用途 / 落点） |
|---|---|---|---|
| `messageId` | ✅* | string | 幂等键，落 `tbl_feedback.fingerprint`（UK 列）实现重放幂等。详见 §3.3.0。 |
| `rating` | ✅ | int 1~5 | **用户评分**（1~5 星）。`FeedbackTrackConsumer` 校验合法后写入 `tbl_feedback.dsh_rating`，用于反馈列表展示与"差评率/平均分"聚合。非法值（<1 或 >5）整条丢弃，不阻塞消费者位点。 |
| `content` | ❌ | string ≤500 | **反馈正文**。落 `tbl_feedback.dsh_content`，管理员在反馈列表可读、可搜索（前端搜索框按关键字命中）。 |
| `issueTypes` | ❌ | string[] | **问题类型 code 列表**（如 `PERF_SLOW` / `UI_UX` / `CRASH`）。落 `tbl_feedback.dsh_issue_types`（JSON 数组），用于"按问题类型聚合"看板。非法 code 单项跳过、整条事件不丢弃。 |
| `contact` | ❌ | string ≤64 | **联系方式**（邮箱 / 手机 / 工位号等任意）。落 `tbl_feedback.dsh_contact`，管理员跟进用。 |
| `clientVersion` | ❌ | string ≤64 | **客户端版本号**。落 `tbl_feedback.dsh_client_version`，用于"每版反馈数 / 版本差异对比"聚合。 |
| `envInfo` | ❌ | string ≤1000 | **客户端环境信息**（UA / 分辨率 / OS 等自由文本）。落 `tbl_feedback.dsh_env_info`，复现问题、定位兼容性 bug 用。 |
| `department` | ❌ | string ≤128 | **用户所属部门**（与用户在反馈页填的一致）。落 `tbl_feedback.dsh_department`，用于按部门聚合"反馈量 / 处理 SLA"。 |

**完整示例（一条五星带文字评论）：**
```jsonc
{
  "appId":  "dsh-client",
  "batch": [
    {
      "entry_key": "user_feedback",
      "clientId":  "MAC-CURL-0001",
      "clientIp":  "10.0.0.1",
      "userId":    "u_1001",
      "userName":  "张三",
      "tenantId":  "t_001",
      "timestamp": "2026-09-03 10:23:45",
      "entry_detail": {
        "messageId":     "fb-uuid-001",
        "rating":        4,
        "content":       "切换租户时偶发白屏",
        "issueTypes":    ["UI_UX", "PERF_SLOW"],
        "contact":       "zhangsan@example.com",
        "clientVersion": "1.4.2",
        "envInfo":       "UA=...;resolution=1920x1080",
        "department":    "研发中心"
      }
    }
  ]
}
```

> 后端 `FeedbackTrackConsumer` 把 `entry_detail.messageId` 写入 `tbl_feedback.fingerprint`（复用 `uk_fingerprint` 实现幂等），重放同一条埋点会自动跳过。

#### 3.3.2 `plugin_market_install` / `plugin_market_uninstall` — 插件市场安装 / 卸载（PLUGIN）

| 字段（在 `entry_detail` 内） | 必填 | 类型 | 含义（用途 / 落点） |
|---|---|---|---|
| `messageId` | ✅* | string | 幂等键，`uk_msg_id` 重放时跳过。详见 §3.3.0。 |
| `capCode` | ✅ | string | **插件编码**。`upsertCapabilityInfo` 首次遇到自动注册到 `tbl_plugin_info`（按 `cap_code` UK 判重）；写入 `tbl_plugin_install_log.cap_code`。缺失整条丢弃。 |
| `capName` | ❌ | string | **插件名称**。注册时写入 `tbl_plugin_info.cap_name`；日志表冗余落 `tbl_plugin_install_log.cap_name` 以便报表自描述。 |
| `capVersion` | ❌ | string | **插件版本号**。注册时写入 `tbl_plugin_info.cap_version`；同时落 `tbl_plugin_install_log.cap_version` 用于"按版本聚合"分析。 |
| `installStatus` | 仅 install | int 0/1 | **安装成败**。仅 `plugin_market_install` 必传（消费方 `COALESCE(installStatus, 1)` 兜底为 1）：1=成功 0=失败。落 `tbl_plugin_install_log.install_status`，用于"安装成功率"公式（=`install_status=1 / ins_op=1`，恒 0~100%）。卸载事件无需传（卸载时 `used` 快照直接置 0）。 |

> 安装 / 卸载由 `entry_key` 后缀决定（`_uninstall` → 卸载，置 `used=0`）；`installAction` 字段无需传。`capKind` 缺省为 `PLUGIN`（由 `_skill_` 前缀规则推断），客户端不传。

**完整示例（成功安装 v0.1.5 插件）：**
```jsonc
{
  "appId":  "dsh-client",
  "batch": [
    {
      "entry_key": "plugin_market_install",
      "clientId":  "MAC-CURL-0001",
      "clientIp":  "10.0.0.1",
      "userId":    "u_1001",
      "userName":  "张三",
      "tenantId":  "t_001",
      "timestamp": "2026-09-03 10:23:45",
      "entry_detail": {
        "messageId":     "pm-install-uuid-001",
        "capCode":       "dsh-wall-notifier",
        "capName":       "Wall 通知插件",
        "capVersion":    "0.1.5",
        "installStatus": 1
      }
    }
  ]
}
```

> 后端 `CapabilityTrackConsumer` 先按 `(capCode, capKind)` 调 `upsertCapabilityInfo` 注册目录，再调 `insertInstallLog` 写入 `tbl_plugin_install_log`，并同步维护 `tbl_plugin_client_usage`（成功安装置 `used=1`，卸载置 `used=0`）。

#### 3.3.3 `plugin_market_invoke` — 插件市场调用一次（PLUGIN）

| 字段（在 `entry_detail` 内） | 必填 | 类型 | 含义（用途 / 落点） |
|---|---|---|---|
| `messageId` | ✅* | string | 幂等键，`uk_msg_id` 重放时跳过。详见 §3.3.0。 |
| `capCode` | ✅ | string | **插件编码**。`upsertCapabilityInfo` 注册到 `tbl_plugin_info`（按 `cap_code` UK 判重）；落 `tbl_plugin_invoke_log.cap_code`。缺失整条丢弃。 |
| `capName` | ❌ | string | **插件名称**。注册时落 `tbl_plugin_info.cap_name`；日志表冗余落 `tbl_plugin_invoke_log.cap_name` 用于报表自描述。 |
| `capVersion` | ❌ | string | **插件版本号**。落 `tbl_plugin_invoke_log.cap_version`，用于"按版本聚合调用量"。 |
| `invokeStatus` | ❌ | int 0/1 | **调用成败**。1=成功 0=失败，默认 1。落 `tbl_plugin_invoke_log.invoke_status`，用于"调用成功率"分析。 |
| `durationMs` | ❌ | int | **调用耗时（毫秒）**。落 `tbl_plugin_invoke_log.duration_ms`，用于"耗时分布 / P95"分析。 |
| `responseCode` | ❌ | string | **响应码**（200 / 500 等）。落 `tbl_plugin_invoke_log.response_code`，用于异常归因。 |

**完整示例（成功调用 200，238ms）：**
```jsonc
{
  "appId":  "dsh-client",
  "batch": [
    {
      "entry_key": "plugin_market_invoke",
      "clientId":  "MAC-CURL-0001",
      "clientIp":  "10.0.0.1",
      "userId":    "u_1001",
      "userName":  "张三",
      "tenantId":  "t_001",
      "timestamp": "2026-09-03 10:24:18",
      "entry_detail": {
        "messageId":     "pm-invoke-uuid-001",
        "capCode":       "dsh-wall-notifier",
        "capVersion":    "0.1.5",
        "invokeStatus":  1,
        "durationMs":    238,
        "responseCode":  "200"
      }
    }
  ]
}
```

> 后端调 `insertInvokeLog` 写入 `tbl_plugin_invoke_log`，并同步维护 `tbl_plugin_client_usage`（调用即置 `called=1`）。`capKind` 缺省 `PLUGIN`（由 `entry_key` 前缀推断），客户端不传。

#### 3.3.4 `skillhub_skill_install` / `skillhub_skill_uninstall` — skillhub 技能安装 / 卸载（SKILL）

| 字段（在 `entry_detail` 内） | 必填 | 类型 | 含义（用途 / 落点） |
|---|---|---|---|
| `messageId` | ✅* | string | 幂等键，`uk_msg_id` 重放时跳过。详见 §3.3.0。 |
| `capCode` | ✅ | string | **技能编码**。`upsertCapabilityInfo` 注册到 `tbl_skill_info`（按 `cap_code` UK 判重）；落 `tbl_skill_install_log.cap_code`。缺失整条丢弃。 |
| `capName` | ❌ | string | **技能名称**。注册时落 `tbl_skill_info.cap_name`；日志表冗余落 `tbl_skill_install_log.cap_name`。 |
| `capVersion` | ❌ | string | **技能版本号**。落 `tbl_skill_install_log.cap_version`，用于"按版本聚合"。 |
| `installStatus` | 仅 install | int 0/1 | **安装成败**。仅 `skillhub_skill_install` 必传（`COALESCE(installStatus,1)` 兜底为 1）：1=成功 0=失败。落 `tbl_skill_install_log.install_status`，用于"技能安装成功率"（=`install_status=1 / ins_op=1`）。卸载事件无需传（卸载时 `used` 快照置 0）。 |

**完整示例（技能安装）：**
```jsonc
{
  "appId":  "dsh-client",
  "batch": [
    {
      "entry_key": "skillhub_skill_install",
      "clientId":  "MAC-CURL-0001",
      "clientIp":  "10.0.0.1",
      "userId":    "u_1001",
      "userName":  "张三",
      "tenantId":  "t_001",
      "timestamp": "2026-09-03 10:25:02",
      "entry_detail": {
        "messageId":     "sk-install-uuid-001",
        "capCode":       "skill-excel-report",
        "capName":       "Excel 报表技能",
        "capVersion":    "1.0.0",
        "installStatus": 1
      }
    }
  ]
}
```

> 后端写入 `tbl_skill_install_log`，并同步 `tbl_skill_client_usage`（`used`）。`capKind` 缺省 `SKILL`（由 `_skill_` 前缀推断），客户端不传。

#### 3.3.5 `skillhub_skill_invoke` — skillhub 技能调用一次（SKILL）

| 字段（在 `entry_detail` 内） | 必填 | 类型 | 含义（用途 / 落点） |
|---|---|---|---|
| `messageId` | ✅* | string | 幂等键，`uk_msg_id` 重放时跳过。详见 §3.3.0。 |
| `capCode` | ✅ | string | **技能编码**。`upsertCapabilityInfo` 注册到 `tbl_skill_info`；落 `tbl_skill_invoke_log.cap_code`。缺失整条丢弃。 |
| `capName` | ❌ | string | **技能名称**。落 `tbl_skill_info.cap_name` 与 `tbl_skill_invoke_log.cap_name`。 |
| `capVersion` | ❌ | string | **技能版本号**。落 `tbl_skill_invoke_log.cap_version`，用于"按版本聚合调用量"。 |
| `invokeStatus` | ❌ | int 0/1 | **调用成败**。1=成功 0=失败，默认 1。落 `tbl_skill_invoke_log.invoke_status`。 |
| `durationMs` | ❌ | int | **调用耗时（毫秒）**。落 `tbl_skill_invoke_log.duration_ms`，用于"耗时分布 / P95"。 |
| `responseCode` | ❌ | string | **响应码**（200 / 500 等）。落 `tbl_skill_invoke_log.response_code`，用于异常归因。 |

> 后端写入 `tbl_skill_invoke_log`，并同步 `tbl_skill_client_usage`（`called=1`）。`capKind` 缺省 `SKILL`（由 `_skill_` 前缀推断），客户端不传。

**完整示例（技能调用）：**
```jsonc
{
  "appId":  "dsh-client",
  "batch": [
    {
      "entry_key": "skillhub_skill_invoke",
      "clientId":  "MAC-CURL-0001",
      "clientIp":  "10.0.0.1",
      "userId":    "u_1001",
      "userName":  "张三",
      "tenantId":  "t_001",
      "timestamp": "2026-09-03 10:25:30",
      "entry_detail": {
        "messageId":     "sk-invoke-uuid-001",
        "capCode":       "skill-excel-report",
        "capVersion":    "1.0.0",
        "invokeStatus":  1,
        "durationMs":    512,
        "responseCode":  "200"
      }
    }
  ]
}
```

#### 3.3.6 `local_plugin_upload` / `local_skill_upload` — 本地插件 / 技能上传（**业务使用**：注册能力目录含 cap_desc）

| 字段（在 `entry_detail` 内） | 必填 | 类型 | 含义（用途 / 落点） |
|---|---|---|---|
| `messageId` | ✅* | string | 幂等键，`uk_msg_id` 重放时跳过。详见 §3.3.0。 |
| `capCode` | ✅ | string | **能力编码（注册主键）**。`upsertCapabilityInfoWithDesc` 按 `cap_code` UK 写入 / 更新 `tbl_*_info`，缺失无法注册。 |
| `capName` | ✅ | string | **能力名称**。落 `tbl_*_info.cap_name`，业务能力列表直接展示。 |
| `capVersion` | ✅ | string | **能力版本号**。落 `tbl_*_info.cap_version`。 |
| `capDesc` | ✅ | string ≤500 | **能力描述**。落 `tbl_*_info.cap_description`（业务可查），原始明细同时留在 `tbl_track_events` 供审计。 |

> 本地上传**业务使用**：`upsertCapabilityInfoWithDesc` 把 `capCode` / `capName` / `capVersion` / `capDesc` 写入 `tbl_*_info` 目录表，**业务能力列表可直接读取**。原始明细完整留在 `tbl_track_events` 供审计。**不写** `tbl_*_install_log`（不是"安装"）。`capKind` 缺省 `PLUGIN` / `SKILL`（由 `entry_key` 前缀推断），客户端不传。

**完整示例（本地插件上传）：**
```jsonc
{
  "appId":  "dsh-client",
  "batch": [
    {
      "entry_key": "local_plugin_upload",
      "clientId":  "MAC-CURL-0001",
      "clientIp":  "10.0.0.1",
      "userId":    "u_1001",
      "userName":  "张三",
      "tenantId":  "t_001",
      "timestamp": "2026-09-03 10:26:00",
      "entry_detail": {
        "messageId":  "lp-uuid-001",
        "capCode":    "dsh-local-demo",
        "capName":    "本地 Demo 插件",
        "capVersion": "0.0.1",
        "capDesc":    "测试用的本地 Demo 插件，用于验证上传链路"
      }
    }
  ]
}
```

#### 3.3.7 `plugin_install_detail` / `skill_install_detail` — 插件 / 技能安装详情（**纯埋点**，不进业务表）

| 字段（在 `entry_detail` 内） | 必填 | 类型 | 含义（用途 / 落点） |
|---|---|---|---|
| `messageId` | ✅* | string | 幂等键，`uk_msg_id` 重放时跳过。详见 §3.3.0。 |
| `capCode` | ❌ | string | **能力编码**。仅作审计标识，落 `tbl_track_events.entry_detail`；不参与安装成功率计算（不写 `tbl_*_install_log`）。 |
| `capNames` | ✅ | string[] | **全量插件 / 技能名称清单**。客户端已安装/在用的全部能力名，纯埋点采集，落 `tbl_track_events.entry_detail` 供审计与"装机清单"分析。 |

> 安装详情**纯埋点**：仅写入 `tbl_track_events.entry_detail`（审计），**不写** `tbl_*_install_log`、**不维护** `used` 快照。理由：`tbl_*_install_log` 保持"真实安装事件"语义，避免污染"安装成功率"公式（详见 §6 决策表）。`capKind` 缺省 `PLUGIN` / `SKILL`（由 `entry_key` 前缀推断），客户端不传。

**完整示例（插件安装详情，全量清单）：**
```jsonc
{
  "appId":  "dsh-client",
  "batch": [
    {
      "entry_key": "plugin_install_detail",
      "clientId":  "MAC-CURL-0001",
      "clientIp":  "10.0.0.1",
      "userId":    "u_1001",
      "userName":  "张三",
      "tenantId":  "t_001",
      "timestamp": "2026-09-03 10:27:10",
      "entry_detail": {
        "messageId": "pid-uuid-001",
        "capCode":   "dsh-wall-notifier",
        "capNames":  ["dsh-wall-notifier", "dsh-local-demo", "dsh-mcp-manager"]
      }
    }
  ]
}
```

#### 3.3.8 `client_app_download` — 客户端下载量（纯埋点，实时聚合）

| 字段（在 `entry_detail` 内） | 必填 | 类型 | 含义（用途 / 落点） |
|---|---|---|---|
| `messageId` | ✅* | string | 幂等键，`uk_msg_id` 重放时跳过。详见 §3.3.0。 |
| `capCode` | ✅ | string | **固定 `client`**。标识客户端应用，首次注册到 `tbl_plugin_info` 目录（`cap_code='client'`）。 |
| `capName` | ✅ | string | **客户端应用名**（如 `dsh-client`）。落 `tbl_track_events.entry_detail`，用于"下载来源"标识。 |
| `capVersion` | ✅ | string | **下载版本号**。落 `tbl_track_events.entry_detail`，用于"客户端下载版本分布"实时聚合（`GROUP BY capVersion`）。 |

> 下载量**纯埋点**：仅写入 `tbl_track_events.entry_detail`（审计）。`capVersion` 用于"客户端下载版本分布"实时聚合（`GROUP BY capVersion` from `tbl_track_events`），**不写** `tbl_*_install_log`、不维护 used 快照。`capKind` 缺省 `PLUGIN`（由 `entry_key` 前缀推断），客户端不传。

**完整示例（客户端下载）：**
```jsonc
{
  "appId":  "dsh-client",
  "batch": [
    {
      "entry_key": "client_app_download",
      "clientId":  "MAC-CURL-0001",
      "clientIp":  "10.0.0.1",
      "userId":    "u_1001",
      "userName":  "张三",
      "tenantId":  "t_001",
      "timestamp": "2026-09-03 10:28:00",
      "entry_detail": {
        "messageId":  "dl-uuid-001",
        "capCode":    "client",
        "capName":    "dsh-client",
        "capVersion": "1.4.2"
      }
    }
  ]
}
```

### 3.4 其它事件（不消费分流，留在通用明细表 `tbl_track_events`）

| entry_key 示例 | 用途 |
|---|---|
| `client_start` | 客户端启动耗时 |
| `click_btn` | 重要按钮点击 |
| `page_render` | 页面渲染耗时 |
| `network_error` | 网络异常 |
| `ab_exposure` | A/B 实验曝光 |
| ... | 任何想采集的客户端行为 |

> 这些事件**不**会被自动消费到业务表，只进 `tbl_track_events`；分析师通过 BI 工具（消费下游）按需聚合。完整 curl 场景见 `testing.md` §4.6（TR-01 ~ TR-13）。

### 3.5 客户端 SDK 最小实现（推荐）

> 这是给前端 SDK 维护者的"5 分钟接入版"。注意 `track(entryKey, entryDetail)` 的契约：`messageId` 必须放在 `entryDetail` 内（缺省后端补 UUID v4，但客户端生成更稳妥）。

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
  async track(entryKey: string, entryDetail: Record<string, any>, extraCtx?: Record<string, any>) {
    const c = this.cfg.get(entryKey);
    if (!c?.enabled) return;                       // 关闭
    if (Math.random() > c.rate) return;            // 抽样
    this.queue.push({
      entry_key: entryKey,
      clientId: getClientId(),
      clientIp: getClientIp(),
      userId:   getUserId(),
      userName: getUserName(),
      tenantId: getTenant(),
      timestamp: new Date().toISOString(),
      context: extraCtx,
      entry_detail: { messageId: crypto.randomUUID(), ...entryDetail },  // messageId 必须进 entry_detail
    });
    this.flushSoon();
  }

  /** 业务封装：五星反馈 */
  feedbackSubmit(rating: number, content: string, issueTypes?: string[]) {
    return this.track('user_feedback', { rating, content, issueTypes });
  }

  /** 业务封装：插件市场安装 */
  pluginMarketInstall(cap: { code: string; name?: string; version: string; ok: boolean }) {
    return this.track('plugin_market_install', {
      capCode: cap.code, capName: cap.name, capVersion: cap.version,
      installStatus: cap.ok ? 1 : 0,
    });
  }

  /** 业务封装：插件市场卸载 */
  pluginMarketUninstall(cap: { code: string; name?: string; version: string }) {
    return this.track('plugin_market_uninstall', {
      capCode: cap.code, capName: cap.name, capVersion: cap.version,
      installStatus: 1,
    });
  }

  /** 业务封装：插件市场调用 */
  pluginMarketInvoke(cap: { code: string; version: string; durationMs: number; ok: boolean; resp: string }) {
    return this.track('plugin_market_invoke', {
      capCode: cap.code, capVersion: cap.version,
      invokeStatus: cap.ok ? 1 : 0, durationMs: cap.durationMs, responseCode: cap.resp,
    });
  }

  /** 业务封装：skillhub 技能安装 */
  skillhubInstall(cap: { code: string; name?: string; version: string; ok: boolean }) {
    return this.track('skillhub_skill_install', {
      capCode: cap.code, capName: cap.name, capVersion: cap.version,
      installStatus: cap.ok ? 1 : 0,
    });
  }

  /** 业务封装：skillhub 技能卸载 */
  skillhubUninstall(cap: { code: string; name?: string; version: string }) {
    return this.track('skillhub_skill_uninstall', {
      capCode: cap.code, capName: cap.name, capVersion: cap.version,
    });
  }

  /** 业务封装：skillhub 技能调用 */
  skillhubInvoke(cap: { code: string; version: string; durationMs: number; ok: boolean; resp: string }) {
    return this.track('skillhub_skill_invoke', {
      capCode: cap.code, capVersion: cap.version,
      invokeStatus: cap.ok ? 1 : 0, durationMs: cap.durationMs, responseCode: cap.resp,
    });
  }

  /** 业务封装：本地插件/技能上传（业务使用：写能力目录） */
  localUpload(cap: { code: string; kind: 'PLUGIN' | 'SKILL'; name: string; version: string; desc: string }) {
    return this.track(cap.kind === 'SKILL' ? 'local_skill_upload' : 'local_plugin_upload', {
      capCode: cap.code, capName: cap.name, capVersion: cap.version,
      capDesc: cap.desc,
    });
  }

  /** 业务封装：客户端全量能力清单（纯埋点） */
  clientCapDetail(cap: { kind: 'PLUGIN' | 'SKILL'; code: string; names: string[] }) {
    return this.track(cap.kind === 'SKILL' ? 'skill_install_detail' : 'plugin_install_detail', {
      capCode: cap.code, capNames: cap.names,
    });
  }

  /** 业务封装：客户端下载量（纯埋点） */
  clientDownload(version: string) {
    return this.track('client_app_download', {
      capCode: 'client', capName: 'dsh-client', capVersion: version,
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
  private token() { /* 从登录态拿 */ return '<OIDC_ACCESS_TOKEN>'; }
}

const TC = new TrackClient();
TC.init('dsh-client').then(() => TC.feedbackSubmit(4, '切换租户时偶发白屏', ['UI_UX', 'PERF_SLOW']));
```

---

## 4. 配置拉取 `/api/v1/track/config` — 控制台开关

```bash
GET /api/v1/track/config?appId=dsh-client
Authorization: Bearer <OIDC_ACCESS_TOKEN>
```

```json
{
  "code": 0,
  "data": {
    "appId":    "dsh-client",
    "enabled":  true,
    "events": [
      { "dsh_event": "user_feedback",               "dsh_enabled": 1, "dsh_sample_rate": 1.0 },
      { "dsh_event": "plugin_market_install",       "dsh_enabled": 1, "dsh_sample_rate": 1.0 },
      { "dsh_event": "plugin_market_uninstall",     "dsh_enabled": 1, "dsh_sample_rate": 1.0 },
      { "dsh_event": "plugin_market_invoke",        "dsh_enabled": 1, "dsh_sample_rate": 0.1 },
      { "dsh_event": "skillhub_skill_install",      "dsh_enabled": 1, "dsh_sample_rate": 1.0 },
      { "dsh_event": "skillhub_skill_uninstall",    "dsh_enabled": 1, "dsh_sample_rate": 1.0 },
      { "dsh_event": "skillhub_skill_invoke",       "dsh_enabled": 1, "dsh_sample_rate": 0.1 },
      { "dsh_event": "local_plugin_upload",         "dsh_enabled": 1, "dsh_sample_rate": 1.0 },
      { "dsh_event": "local_skill_upload",          "dsh_enabled": 1, "dsh_sample_rate": 1.0 },
      { "dsh_event": "plugin_install_detail",       "dsh_enabled": 1, "dsh_sample_rate": 1.0 },
      { "dsh_event": "skill_install_detail",        "dsh_enabled": 1, "dsh_sample_rate": 1.0 },
      { "dsh_event": "client_app_download",         "dsh_enabled": 1, "dsh_sample_rate": 1.0 }
    ],
    "updatedAt": "2026-09-03 10:20:00"
  }
}
```

- 后台管理：`tbl_track_config`（参见 `external_docs/sql/20260903/tables.sql` A-3 配置表）
- 后台维护 `/api/v1/admin/track-config/*`，完事调 `/refresh` 强刷各实例本地缓存
- 客户端缓存：5 分钟（`dsh.track.config-cache-ttl`），过期自动重拉
- 服务端消费：`tbl_track_consumer_offset` 持久化位点（按 `consumer_name` 分键），单批 20 行

> **不响应配置的事件**默认按 enabled=1, rate=1.0 处理（容错）——后台漏配不会阻塞上报（如 `client_start` 等自定义事件）。

---

## 5. 直传接口（备选，跳过消费链路、立即落表）

> 什么时候用直传？
> - 当你需要**调用后立刻可见**（不想等 ~30s 消费窗口），用直传。
> - 直传与埋点消费**共享同一张业务表**（`tbl_feedback` / `tbl_plugin_*_log` 等），重发时**靠 messageId/fingerprint 唯一键静默跳过**，互不干扰。

### 5.1 反馈直传 `/api/v1/client/feedback/submit`

```jsonc
POST /api/v1/client/feedback/submit
Authorization: Bearer <OIDC_ACCESS_TOKEN>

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

> 幂等键说明：**仅 `user_feedback` 直传用 `fingerprint`**（落 `tbl_feedback.fingerprint` UK）；能力类直传（install/invoke/used/called）与埋点走**同一个 `messageId`** 字段（落 `uk_msg_id`，`INSERT IGNORE` 去重），字段名一致，不要混淆。

### 5.2 能力事件直传

| 路径 | 入参 DTO | 等价埋点 entry_key |
|---|---|---|
| `POST /api/v1/capability/upload/install` | `CapabilityInstallUpload` | `plugin_market_install` / `skillhub_skill_install`（按 `capKind` 分表） |
| `POST /api/v1/capability/upload/invoke`  | `CapabilityInvokeUpload`  | `plugin_market_invoke` / `skillhub_skill_invoke` |
| `POST /api/v1/capability/upload/used`    | `CapabilityUsageUpload`（含 `items[]`） | （无对应埋点 event，独立快照语义） |
| `POST /api/v1/capability/upload/called`  | `CapabilityUsageUpload`（含 `items[]`） | （无对应埋点 event，独立快照语义） |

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
  "tenantId":      "t_001",                        // 旧字段名 tenant 仍兼容（@JsonAlias）
  "userId":        "u_1001",                       // 桌面端自动注入本机用户名，可在云端设置覆盖
  "userName":      "张三",
  "clientId":      "MAC-CURL-0001",
  "clientIp":      "10.0.0.1",
  "profile":       "web"                           // 安装发生在哪个 dsh Profile；仅记录不参与统计
}
```

**used 直传示例（清单快照）：**
```jsonc
POST /api/v1/capability/upload/used

{
  "clientId":  "MAC-CURL-0001",
  "clientIp":  "10.0.0.1",
  "profile":   "web",             // 当前 dsh 环境 / Profile 名；不传按「未指定」单独成组
  "tenantId":  "t_001",
  "userId":    "u_1001",
  "userName":  "张三",
  "items": [
    { "capCode": "dsh-wall-notifier", "capKind": "PLUGIN", "capVersion": "0.1.5" },
    { "capCode": "skill-excel-report","capKind": "SKILL",  "capVersion": "1.0.0" }
  ]
}
```

> `used` / `called` 走的是「客户端当前在用快照」语义，**没有对应埋点 entry_key**——这两条只能用直传，不能用埋点。

---

## 6. 何时选哪条通道（决策表）

| 场景 | 首选通道 | 备选 |
|---|---|---|
| 用户点 ★ + 输入文字 | `/api/v1/track`（entry_key=`user_feedback`） | `/api/v1/client/feedback/submit`（需立即见效时） |
| 用户装了某个插件 | `/api/v1/track`（entry_key=`plugin_market_install`） | `/api/v1/capability/upload/install`（需立即见效时） |
| 用户卸载了某个插件 | `/api/v1/track`（entry_key=`plugin_market_uninstall`） | `/api/v1/capability/upload/install`（需立即见效时） |
| 用户调用了一次插件 | `/api/v1/track`（entry_key=`plugin_market_invoke`） | `/api/v1/capability/upload/invoke`（需立即见效时） |
| 用户装了某个技能 | `/api/v1/track`（entry_key=`skillhub_skill_install`） | — |
| 用户卸载了某个技能 | `/api/v1/track`（entry_key=`skillhub_skill_uninstall`） | — |
| 用户调用了一次技能 | `/api/v1/track`（entry_key=`skillhub_skill_invoke`） | — |
| 本地上传插件/技能（业务使用） | `/api/v1/track`（entry_key=`local_plugin_upload`/`local_skill_upload`） | — |
| 安装详情（全量清单，纯埋点） | `/api/v1/track`（entry_key=`plugin_install_detail`/`skill_install_detail`） | — |
| 客户端下载量（纯埋点） | `/api/v1/track`（entry_key=`client_app_download`） | — |
| **客户端当前在用**的能力清单快照 | `/api/v1/capability/upload/used`（精确全量归零） | ✅ 埋点 install/uninstall 增量维护（卸载置 0） |
| **客户端正在调用**的能力清单快照 | `/api/v1/capability/upload/called`（精确全量归零） | ✅ 埋点 invoke 增量维护 |
| **查询某客户端当前在用/调用** | `GET /api/v1/capability/client/usage` | 两条通道共用同一快照，统一查询 |
| SDK 自动采集（启动耗时/按钮点击/异常等） | `/api/v1/track`（自定义 entry_key） | 无 |

**环境维度（profile）：**

- `upload/used` / `upload/called` 请求体可带 `profile`（当前 dsh Profile 名，如 `web`）。
  两张快照表唯一键为 `(client_id, profile, cap_code)`，同一台机器切换环境上报互不覆盖。
- 「清单外归零」限定在同一 `client_id + profile` 范围，不会误清另一个环境的在用状态。
- 不传 `profile` 的旧客户端、以及 `properties.profile` 缺失的埋点事件归为「未指定」（空串），
  管控端单独成行；目录表 `tbl_*_info` 仍按 `cap_code` 全局聚合，不按环境拆分。
- `GET /client/list` 按 `client_id + profile` 分行，keyword 可匹配环境名；
  `GET /client/usage` 传 `profile` 则精确查某环境，不传则不过滤（兼容旧调用）；
  返回项同时带 `profile` / `userId` / `userName`，管控端能力清单逐行展示「哪个用户在哪个环境使用该能力」，
  字段缺失（旧客户端 / 旧版服务）时按「未指定」/「—」兜底。
- 升级脚本：`db/V18__client_usage_profile.sql`（verify 自动执行）与
  `external_docs/sql/20261108/client_usage_profile.sql`（手工建库环境执行），均幂等可重跑。

**「安装环境」筛选（统计接口）：**

- `overview` / `top` / `trend/install` / `trend/invoke` / `distribution` / `detail` /
  `detail/by-name` 均支持可选查询参数 `profile`，`client/list` 同样支持。
  **默认「全部环境」= 不传 `profile`，统计口径完全保持现状**（SQL 不附加任何环境条件，与改造前逐字等价）。
- 传 `profile=web` 时：安装次数、安装成功率、调用次数、TOP10、安装/使用趋势、安装分布、
  明细与单条明细全部按该环境的安装/调用日志精确过滤；目录表 `tbl_*_info` 不带 `profile`，
  条件只落在事件日志表别名 `l` / `v` 上，通过公共片段 `profileL` / `profileV` 注入。
  不按 `profile` 做 `GROUP BY`，目录计数 `countDetail` 也不变（分页总数稳定）。
- 传 `profile=`（空串）精确匹配「未指定」环境；`GET /profiles` 返回下拉可选值（含空串）。
- 管控端「能力概览 / 使用明细 / 客户端快照」与桌面端「能力分析」都有该下拉，默认「全部环境」；
  切换后页面会显示当前统计环境。4 张事件日志表目前**没有** `profile` 索引：
  默认路径性能不变，若按环境筛选成为高频查询，建议补 `(profile, install_time)` /
  `(profile, invoke_time)` 复合索引，或把环境列表改为字典表 + 缓存。

**用户信息与「统计口径不变」：**

- 6 张事实表（2 张快照 + 4 张安装/调用日志）原本就有 `tenant_id / user_id / user_name` 列，
  缺的是客户端没带值。桌面端 `cloud_capability_upload` 现在统一注入：
  `userName` 默认取本机登录用户名，`userId` 默认 `用户名@clientId`；
  云端设置里的「用户名称 / 用户 ID」可手动覆盖，便于对接企业账号或多人共用机器。
- 4 张事件日志表同时新增 `profile` 列，记录「安装/调用发生在哪个环境」。
  迁移阶段仅作事实字段留存（不建索引、不加入任何 `GROUP BY`）；后续新增的「安装环境」筛选
  默认「全部环境」时不传参数，成功率、次数、TOP10、趋势、分布、明细等统计口径**完全保持现状**；
  只有显式选择环境时才追加等值 `WHERE` 条件，分组维度始终不变。
- 埋点链路从 `properties.profile` 读取环境，缺失时按空串「未指定」处理；
  用户的 `tenant_id / user_id / user_name` 仍取 `tbl_track_events` 原有字段。

**安装成功率公式（useRatio）说明：**
- 公式：`SUM(install_status=1) / SUM(ins_op=1) * 100%`（分子分母都在 `tbl_*_install_log`，永远 0~100%）
- `install_detail` / `local_*_upload` / `client_app_download` **不写** `tbl_*_install_log`，避免污染成功率分母
- 客户端在用/调用快照（`used` / `called`）独立维护在 `tbl_*_client_usage`，不影响安装成功率

**建议：**
- ✅ 默认**全埋点**（`/api/v1/track`）——SDK 简单、批量聚合降低服务端压力、配置中心能一键开关 + 采样
- ✅ 仅在「需要立即可见」或「客户端清单快照」时切到直传
- ❌ **不要**混用：同一个 `capCode` 的 install 既打埋点又打直传，会被各自的 `messageId`/`fingerprint` 各自幂等，不会重复，但**会增加运维复杂度**

---

## 7. 错误码速查

| code | message | HTTP | 触发 |
|---|---|---|---|
| `0`    | `success` | 200 | 正常 |
| `0`    | `accepted` | **202** | `/api/v1/track` 上报成功 |
| `40001`| `请求体缺失或格式错误` | 200 | 参数校验（必填缺、时间/批量超上限、字段超长、entry_detail 非对象 等） |
| `40101`| `未授权` | 401 | 缺 / 错 token |
| `40301`| `禁止访问` | 200 | 鉴权失败（一般 40101） |
| `1001` | `未找到` | 200 | `/capability/detail/by-name` 未命中 |
| `40403`| `RELEASE_NOT_FOUND` | 200 | 发版轨迹删除/查询不存在 |
| `40901`| `DUPLICATE` | 200 | 发版轨迹重复版本号 |
| — | — | **429** | `ApiRateLimitInterceptor` 拦截；不走统一响应体 |

> **批量上报限制**：单批 ≤20 条（`dsh.track.max-batch-size`），超出 → 40001。客户端 SDK 应做聚合（500ms 节流、20 条/批）。
> **必填校验**：`entry_key` 为空 / `clientId` 为空 → 40001（参数校验失败，整批拒绝）。`entry_detail.messageId` 缺省时**后端自动补 UUID v4**（不报错）。

---

## 8. 接入自检清单

- [ ] 业务事件已封装 SDK 方法：`feedbackSubmit` / `pluginMarketInstall` / `pluginMarketUninstall` / `pluginMarketInvoke` / `skillhubInstall` / `skillhubUninstall` / `skillhubInvoke` / `localUpload` / `clientCapDetail` / `clientDownload`（以及上传/安装详情按需）
- [ ] 所有事件都走 `/api/v1/track`（除 used/called 与低延迟直传需求）
- [ ] 每条事件的 `entry_detail` 内都带 `messageId`（UUID v4）；**重试不重生成**（缺省时后端也会补，但建议客户端生成）
- [ ] 启动时调 `/api/v1/track/config?appId=...` 缓存配置，5 分钟定时刷
- [ ] `clientId` / `clientIp` 必填；登录态 `userId` / `userName` 携带
- [ ] 鉴权 token 从登录态拿，所有请求带头
- [ ] 单批 ≤20 条；节流 500ms / 客户端低活跃期再降速
- [ ] 时间字符串统一 `yyyy-MM-dd HH:mm:ss`（`timestamp` 字段，**不传时区后缀**），服务端不识别时回退 NOW()
- [ ] 与 `testing.md` 的 §4 链路联调：G-01 登录 → FB / RL / LT / CP / TR 全场景过一遍

---

## 9. 链路速查图

```
   ┌─────────────────────────────────────────────┐
   │ 客户端 SDK（feedbackSubmit / pluginMarket* / │
   │   skillhub* / localUpload / clientCapDetail / │
   │   clientDownload / track 自定义事件）         │
   └──────────────────┬──────────────────────────┘
                      │  POST /api/v1/track
                      ▼
            ┌──────────────────────┐
            │ TrackController      │
            │ TrackService.report  │  ← entry_detail.messageId 缺省自动补 UUID v4
            └──────────┬───────────┘
                       │ INSERT IGNORE（uk_msg_id 幂等，message_id 来自 entry_detail.messageId）
                       ▼
              tbl_track_events (原始明细，保留 90 天；列 entry_key / entry_detail)
                       │
        ┌──────────────┼─────────────────────┐
        ▼              ▼                     ▼
 FeedbackTrackConsumer  CapabilityTrackConsumer   （其它事件）
 消费 user_feedback     消费 plugin_market_*      tbl_track_events
                        消费 skillhub_skill_*     (通用明细，供 BI / 数仓)
                        消费 local_*_upload
                        消费 *_install_detail
                        消费 client_app_download
        │              │                     │
        ▼              ▼                     ▼
  tbl_feedback    tbl_plugin_install_log   tbl_track_events
 (5星映射)        tbl_plugin_invoke_log    (通用明细)
                  tbl_skill_install_log
                  tbl_skill_invoke_log
                  + 同步 tbl_{plugin,skill}_info (cap_code 唯一，含 cap_desc)
                  + 同步 tbl_{plugin,skill}_client_usage (used / called 快照)
                  + install_success_rate = SUM(install_status=1)/SUM(ins_op=1)*100%
```