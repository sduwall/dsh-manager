# 意见反馈 + 版本情况 - 后端需求与接口契约

| 项目 | 内容 |
| --- | --- |
| 文档编号 | REQ-20260901-SETTINGS-BE |
| 版本 | v1.1 |
| 创建日期 | 2026-09-01 |
| 状态 | 已实现（待联调） |
| 关联模块 | `.../controller/feedback/*`、`controller/release/*`、`service/release/*`、`util/MarkdownRenderUtil` |
| 关联 DDL | `V4__create_release_note.sql`、`V5__create_feedback.sql`、`external_docs/sql/20260901/tables.sql` |
| 前端侧文档 | `dsh-manager-frontend/requirements/20260901_settings_feedback_release.md`（信息架构、交互、视觉） |

> 本文为**后端契约与实现约定**（接口、数据模型、集群、Markdown 服务端渲染）。前端交互与视觉见前端侧同名文档；**契约以本文为准，变更须同步两处**。

---

## 1. 背景与目标

管控台当前缺少两个通用能力：

1. **用户声音收集入口**：使用者遇到问题无处反馈，产品侧只能被动等待群聊/工单反馈。
2. **版本信息出口**：客户端版本迭代后，用户不知道"更新了什么"，运营缺少统一的发布说明出口。

后端目标：提供反馈落库与查询能力、版本发布说明的全生命周期维护能力，并保证多端渲染一致与集群下的数据一致。

---

## 2. 范围

### 2.1 本迭代

| 编号 | 能力 | 说明 |
| --- | --- | --- |
| R3 | 反馈落库与查询 | 后端存储 + 提交接口（幂等 + 限流）+ 管理端分页查询接口 |
| R5 | 版本发布维护 | 新增/编辑/发布/下线/删除，Markdown 原文存储 |
| R6 | 多端渲染 | 返回 Markdown 原文 + 结构化分节 + 净化 HTML |

### 2.2 不在本迭代

- 反馈的处理工单流（派单/回复/站内信回执）——本迭代仅落库 + 列表查询
- 反馈附件/图片上传（需对象存储，另立需求）
- 版本更新强推、灰度比例控制、客户端自动升级通道——仅提供"信息展示"数据，不下发升级策略

---

## 3. 反馈接口

### 3.1 校验规则

| 字段 | 规则 |
| --- | --- |
| `rating` | 必填，1~5 整数 |
| `content` | 选填，≤ 500 字（后端硬校验，截断/拒绝以 `40001` 返回） |
| `contact` | 选填，≤ 64 字符 |
| `issueTypes` | 选填，枚举值集合，最多 6 项 |
| `envInfo` | 选填，≤ 1000 字符（由前端采集，服务端再截断兜底） |
| `fingerprint` | 选填，前端生成的幂等键（UUID），用于网络重试去重 |
| `userId` / `userName` / `department` / `tenantId` | 选填，提交方身份。**服务端不推导、不校验，原样落库** |

评分档位（与前端展示文案一致，`rating_label` 落库为快照）：1 很糟糕 / 2 不满意 / 3 一般般 / 4 满意 / 5 超级赞。

问题类型枚举：崩溃闪退 / 卡顿性能 / 功能异常 / 数据错误 / 界面体验 / 其他。

#### 3.1.1 提交方身份字段的来源差异（重要）

反馈列表页的「用户 / 部门」列是否有值，完全取决于**提交方带没带**，服务端不会补：

| 提交来源 | userId | userName | department | tenantId | 说明 |
| --- | --- | --- | --- | --- | --- |
| 客户端埋点（`/api/v1/track`，entry_key=`user_feedback`）| ✅ | ✅ | ✅ | ✅ | `FeedbackTrackConsumer.writeBack()` 从 track 事件顶层取 `userId/userName/tenantId`，从 `entry_detail` 的 props 取 `department` |
| 客户端直传（`/feedback/submit`，`source=CLIENT`）| ✅ | ✅ | ✅ | ✅ | 由客户端登录态填充 |
| **管控台内嵌反馈弹窗**（`source=WEB`）| ❌ | ✅ | ❌ | ❌ | 管控台是**共享 Token 鉴权、无用户档案**：`userName` 优先取登录时保存的用户名，未记录时兜底为 console 操作员 `admin`（单管理员模型下等同，无需重新登录）；`department` / `tenantId` 无来源，列表页显示 `-` 属预期 |

> 管控台的 `userName` 取自 `stores/auth.ts` 登录时保存的用户名（仅存在 localStorage，服务端不维护会话）。
> 该字段**只用于反馈署名区分提交人，不作为任何权限判断依据**；对于「改动前已登录、未重新登录」的旧会话，用户名未落库，此时兜底为 `admin`，功能不降级、无需重新登录即可署名。


### 3.2 提交反馈

`POST /api/v1/client/feedback/submit`

```jsonc
// request
{
  "rating": 4,
  "content": "希望版本情况能支持按版本筛选",
  "contact": "zhangsan@example.com",
  "issueTypes": ["PERF_SLOW"],
  "clientVersion": "0.3.10",
  "source": "WEB",
  "envInfo": "{\"ua\":\"...\",\"screen\":\"2560x1440\",\"url\":\"/settings\"}",
  "fingerprint": "b3f1c0e2-...",
  "userName": "admin"          // 管控台仅带用户名；客户端还会带 userId/department/tenantId
}
// response
{ "code": 0, "message": "success", "data": { "id": 12, "createTime": "2026-09-01 20:10:33" } }
```

- 幂等：`fingerprint` 命中已有记录（30 分钟内）直接返回原记录，不重复落库。
- 限流：同一 Token + IP 维度 60 秒内最多 3 条（超出返回 `42901`）。

### 3.3 反馈列表（管理端）

`POST /api/v1/client/feedback/list`（分页 + rating/status 筛选，按创建时间倒序）

```jsonc
{
  "code": 0, "message": "success",
  "data": {
    "list": [{
      "id": 12, "rating": 4, "ratingLabel": "满意", "content": "...",
      "issueTypes": ["PERF_SLOW"], "contact": "zhangsan@example.com",
      "clientVersion": "0.3.10", "source": "WEB", "status": "PENDING",
      "ip": "10.1.2.3", "createTime": "2026-09-01 20:10:33"
    }],
    "total": 1, "page": 1, "size": 20
  }
}
```

---

## 4. 版本情况接口

### 4.1 内容结构（Markdown 三段式）

后端以 **Markdown** 为唯一存储格式（保真、易编辑、便于客户端复用），约定分节标题（不区分大小写、支持中英文别名）：

```markdown
## 新增功能
- 支持 xxx

## 修复
- 修复 aaa 场景下 bbb 的问题

## 其他变动
- 调整 ccc 默认策略
```

| 分节 key | 展示名 | 别名（解析兼容） |
| --- | --- | --- |
| `FEATURE` | 新增功能 | 新增功能 / 新功能 / 特性 / Features |
| `FIX` | 修复 | 修复 / 问题修复 / Bug 修复 / Fixes |
| `OTHER` | 其他变动 | 其他变动 / 其他 / 变更 / Others |

- 别名外的分节归入 `OTHER`，保证"不丢内容"。
- 无分节标题的纯列表内容，整体归入 `OTHER`。

### 4.2 版本标记规则

| 标记 | 规则 |
| --- | --- |
| `latest`（最新） | 已发布版本中，按「版本号 semver 倒序 → 发布时间倒序」取第一 |
| `newFlag`（NEW） | `publishTime` 在最近 14 天内（可配置 `dsh.release.new-flag-days`） |

> **关键：`latest` 不落库。** 集群下若把"最新"写成布尔字段，多实例并发发布会出现"两个最新"或"没有最新"的中间态。改为**查询时计算**（无状态、天然一致），代价仅是一次排序。详见 §6。

### 4.3 接口清单

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/v1/client/release/list` | 版本列表（分页，默认按版本倒序；只返回 PUBLISHED，管理端可传 `includeDraft=true`，字段 `onlyPublished` 兼容） |
| POST | `/api/v1/client/release/latest` | 最新版本摘要（红点检测，轻量，走缓存） |
| POST | `/api/v1/client/release/detail/{id}` | 版本详情 |
| POST | `/api/v1/client/release/create` | 新增版本（草稿或直发） |
| POST | `/api/v1/client/release/update/{id}` | 编辑版本 |
| POST | `/api/v1/client/release/publish/{id}` | 发布（DRAFT/OFFLINE → PUBLISHED，写 `publish_time`） |
| POST | `/api/v1/client/release/offline/{id}` | 下线（PUBLISHED → OFFLINE） |
| POST | `/api/v1/client/release/delete/{id}` | 逻辑删除 |

列表响应：

```jsonc
{
  "code": 0, "message": "success",
  "data": {
    "list": [{
      "id": 7,
      "version": "0.3.10",
      "title": "插件生态与稳定性更新",
      "releaseDate": "2026-09-01",
      "publishTime": "2026-09-01 18:00:00",
      "status": "PUBLISHED",
      "latest": true,
      "newFlag": true,
      "contentMd": "## 新增功能\n- ...",            // 原文（客户端可自行渲染）
      "sections": [                                  // 服务端分节（各端统一分组展示）
        { "key": "FEATURE", "label": "新增功能", "items": ["支持 xxx", "支持 yyy"] }
      ],
      "contentHtml": "<h3>新增功能</h3><ul><li>支持 xxx</li></ul>" // 服务端渲染 + 净化，兜底/多端一致
    }],
    "total": 7, "page": 1, "size": 20
  }
}
```

- `contentHtml` 由服务端**白名单构造**（先转义输入、再只输出受控标签），非"先渲染再过滤"，天然防 XSS，可安全用于 `v-html` 与客户端 WebView。
- 版本号唯一（DB 唯一索引 `uk_dsh_version`），重复返回 `40901`。
- 已发布版本编辑后保持 PUBLISHED 并刷新 `update_time`，不改写 `publish_time`。

---

## 5. 数据模型

### 5.1 `tbl_release_note`（版本发布说明）

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `id` | BIGINT PK | 主键 |
| `dsh_version` | VARCHAR(32) UNIQUE | 版本号（全局唯一，规避保留字 `version`） |
| `dsh_title` | VARCHAR(128) | 版本标题（规避保留字 `title`） |
| `release_date` | DATE | 发布日期（展示用） |
| `dsh_content_md` | TEXT | 更新内容 Markdown 原文（规避保留字 `content`） |
| `dsh_status` | VARCHAR(16) | DRAFT / PUBLISHED / OFFLINE（规避保留字 `status`） |
| `publish_time` | DATETIME | 发布时间（未发布为 NULL） |
| `is_enabled` | TINYINT(1) | 逻辑删除标记（1=有效，0=已删除） |
| `create_by` / `update_by` | VARCHAR(64) | 操作人（共享 Token 下为配置账号） |
| `create_time` / `update_time` | DATETIME | 时间戳 |

索引：`uk_dsh_version`、`idx_dsh_status_publish (dsh_status, publish_time)`、`idx_dsh_enabled_status`。

### 5.2 `tbl_feedback`（意见反馈）

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `id` | BIGINT PK | 主键 |
| `rating` | TINYINT | 评分 1~5 |
| `rating_label` | VARCHAR(16) | 评分文案（快照，便于列表直接展示） |
| `dsh_content` | VARCHAR(1000) | 建议内容（规避保留字 `content`） |
| `issue_types` | VARCHAR(128) | 问题类型（逗号分隔枚举） |
| `dsh_contact` | VARCHAR(64) | 联系方式（选填，规避保留字 `contact`） |
| `client_version` | VARCHAR(64) | 提交方版本号 |
| `dsh_source` | VARCHAR(16) | WEB / CLIENT（规避保留字 `source`） |
| `env_info` | VARCHAR(1000) | 环境信息（UA/分辨率/页面） |
| `dsh_ip` | VARCHAR(64) | 提交端 IP（Nginx `X-Forwarded-For` 优先，规避保留字 `ip`） |
| `dsh_status` | VARCHAR(16) | PENDING / PROCESSING / DONE（规避保留字 `status`） |
| `fingerprint` | VARCHAR(64) UNIQUE | 幂等键 |
| `create_time` / `update_time` | DATETIME | 时间戳 |

索引：`uk_fingerprint`、`idx_create_time`、`idx_rating`。

> **注意**：`dsh_` 前缀列在 Mapper 中以 `SELECT dsh_xxx AS xxx` 取别名，**别名不可用于 WHERE 子句**，条件必须写真实列名。

---

## 6. 集群设计

| 关注点 | 方案 |
| --- | --- |
| 无状态 | 不引入本地可变状态；`latest` / `newFlag` 全部查询时计算，不做落库标记 |
| 缓存 | 版本列表读多写少 → 缓存。Redis 可用（`redis.enabled=true`，沿用既有 Lettuce 配置）时缓存 `dsh:release:list:*`、`dsh:release:latest`，TTL 10 分钟；Redis 关闭或异常时**降级 DB 直查**（`NoOpReleaseLatestCache`），功能不受影响 |
| 缓存一致性 | 发布/编辑/下线/删除后 **删除缓存 key**（不更新缓存），避免并发写导致的旧值回写；TTL 兜底最终一致 |
| 幂等 | 反馈提交 `fingerprint` 去重（30 分钟窗口，DB 唯一索引 `uk_fingerprint` 兜底）；版本号 `uk_dsh_version` 保证发布幂等（重试返回 `40901`，不会重复发版） |
| 并发发布 | 依赖 DB 唯一索引做最终仲裁，不使用本地锁（本地锁在集群下无效）；如需跨实例串行，复用既有 ShedLock 基础设施 |
| 反馈写入 | 单表 INSERT，无跨实例共享状态；限流计数放 Redis（不可用时降级为放行 + 日志告警），不因限流组件故障阻断提交 |
| 灰度/回滚 | 版本内容"发布"是数据状态变更，回滚 = 将目标版本 `offline` 或改稿后重新 `publish`，无需代码回滚 |

---

## 7. 错误码

| code | 含义 | 场景 |
| --- | --- | --- |
| 0 | success | 成功 |
| 40001 | 参数校验失败 | 评分越界、内容超长、版本号格式非法 |
| 40101 | 鉴权失败 | Token 缺失/无效（既有） |
| 40403 | 版本不存在 | 编辑/发布/删除的目标版本不存在或已删除 |
| 40404 | 反馈不存在 | 反馈记录不存在 |
| 40901 | 版本号已存在 | 重复发布同一版本号 |
| 42901 | 提交过于频繁 | 反馈提交触发限流 |

---

## 8. Markdown 服务端渲染约定

1. **存储**：Markdown 原文，仅支持子集（标题 `##`、无序列表 `-`/`*`、有序列表、加粗 `**`、行内代码 `` ` ``、链接 `[t](url)`）。
2. **服务端**：`MarkdownRenderUtil` 提供 `parseSections(md)`（分节 + 条目）与 `toSafeHtml(md)`（白名单构造 HTML）。
3. **客户端**：可直接用 `contentMd` 自行渲染；若端上无 Markdown 能力，使用 `contentHtml` 直接展示。
4. **安全**：任何路径下，输入中的 `<script>`、`on*` 事件、`javascript:` 协议均不会进入输出（转义在前，标签为程序构造）。

---

## 9. 验收要点

- [x] 反馈提交落库，评分越界/超长返回 40001
- [x] `fingerprint` 重复提交不产生重复数据
- [x] 版本列表按版本倒序，`latest` / `newFlag` 由查询时计算得出
- [x] 版本内容按 FEATURE / FIX / OTHER 三节返回 `sections` 与 `contentHtml`
- [x] 版本号重复提交返回 40901
- [x] 关闭 Redis 后版本/反馈接口仍可用（降级 DB，`NoOpReleaseLatestCache`）
- [x] `mvn test` 通过（137 tests，不含需 DB 的 `ReportFlowIT`）

---

## 10. 实现期修正记录

| # | 问题 | 影响 | 修复 |
| --- | --- | --- | --- |
| 1 | Markdown 行内链接按**第一个** `)` 截断，未处理嵌套括号 | `[点我](javascript:alert(1))` 被提前截断，多余 `)` 残留为正文 | 以**配对括号**（深度计数）截断 URL：`MarkdownRenderUtil#findClosingParen` |
| 2 | `VersionCompareUtil` 版本正则把 `.` 也当预发布分隔符 | `1.0.x` 被判为合法版本号 | 预发布后缀仅允许 `-` 分隔（`1.0.0-beta.1` 仍合法） |
| 3 | `ReleaseNoteMapper.updateRelease` 漏写 `SET version` | 编辑版本时改版本号**静默失效** | SQL 补 `version = #{e.version}`，并新增单测断言 |
| 4 | `ReleaseNoteServiceTest` 中 Mockito `argThat` 匹配器未判空 | 打桩阶段以 null 实参过匹配器，抛 NPE | 匹配器改为 `c != null && ...` |
| 5 | `ReleaseNoteMapper.xml` 排序分支漏 `dsh_` 前缀 | 查询报 `Unknown column 'status' in 'where clause'` | 改为 `AND dsh_status = 'PUBLISHED'` |

---

## 11. 待确认

1. **v0.3.10 样例原文**：当前按三段式结构预置占位内容（`V6__init_release_note_sample.sql`），拿到真实更新说明后替换。
2. **限流阈值**：默认 60 秒 3 条，可按运营反馈调整（配置项 `dsh.feedback.rate-limit`）。
3. **反馈处理流**：是否需要工单化（派单/回复）待产品确认，本迭代不做。
