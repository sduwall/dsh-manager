# 用户反馈双向闭环 — 后端契约与实现约定

| 项目 | 内容 |
| --- | --- |
| 文档编号 | REQ-20261128-FEEDBACK-LOOP |
| 版本 | v1.0 |
| 创建日期 | 2026-11-28 |
| 关联 | `REQ-20260901-SETTINGS-BE`（单向上报反馈）、桌面客户端 Wall Harness Desk |
| DDL | `V25__create_feedback_reply.sql` |

---

## 1. 背景与目标

旧版反馈是「一锤子买卖」：用户/客户端提交后只能等运营在管控端看，提交者看不到任何处理进展；管控端也无回复入口。

本次升级为**双向闭环**：

1. 桌面客户端增加原生的「意见反馈」入口（提交 + 我的反馈 + 聊天记录 + 追评）；
2. 管控端可以回复真实内容，并按时间顺序展示完整对话流；
3. 状态流转收敛为有限状态机，回复/追评自动驱动状态，聊天记录里留 SYSTEM 轨迹；
4. 反馈查询补齐常见筛选维度（提交人 / 客户端 / 回复 / 时间 / 排序）。

---

## 2. 数据模型

### 2.1 新增 `tbl_feedback_reply`（对话流）

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `id` | BIGINT PK | 主键 |
| `feedback_id` | BIGINT NOT NULL | 所属反馈 `tbl_feedback.id` |
| `sender_type` | VARCHAR(16) | `USER` 用户追评 / `ADMIN` 管理员回复 / `SYSTEM` 状态轨迹 |
| `sender_id` | VARCHAR(64) | 发送方 OIDC sub（SYSTEM 为操作人） |
| `sender_name` | VARCHAR(128) | 发送方展示名 |
| `dsh_content` | VARCHAR(1000) | 消息内容（规避保留字 content） |
| `create_time` | DATETIME | 消息时间 |

索引：`KEY idx_feedback_time (feedback_id, create_time, id)`。

> 原始反馈正文仍在 `tbl_feedback.dsh_content`，作为对话的第 0 条消息，历史数据零迁移。

### 2.2 状态机（`FeedbackStatus`）

```
PENDING ──接单──> PROCESSING ──完成──> DONE
   └────────关单─────────────────────>  │
   <────────退回────────────────────────┘
DONE ──用户追评重开──> PROCESSING
```

| 当前 | 允许目标 |
| --- | --- |
| PENDING | PROCESSING / DONE |
| PROCESSING | PENDING / DONE |
| DONE | PROCESSING |

- 非法流转抛 `40001`，且**不写库、不留轨迹**；
- 管理员回复时若当前为 PENDING，自动转 PROCESSING；
- 用户追评时若当前为 DONE，自动重开为 PROCESSING；
- 每次合法状态变更都写一条 `SYSTEM` 消息。

---

## 3. 接口变更

### 3.1 提交反馈（权限放开）

`POST /api/v1/client/feedback/submit`

- **变更**：不再要求 `feedback:manage`，任意已登录用户可提交。桌面客户端由此可直接提交，不必再走埋点链路。
- `source` **由服务端按调用端判定**：管控端 token（`dsh-manager-console`）→ `WEB`，其它（含 `wall-harness-desk`）→ `CLIENT`；请求体 `source` 被覆盖，防伪造。
- `userId` / `userName` 仍由 `IdentityOverride` 从 OIDC token 覆盖。
- 幂等（fingerprint 30 分钟）与全局限流规则不变。

### 3.2 新增：管理员回复

`POST /api/v1/client/feedback/reply/{id}`

```jsonc
// request
{ "content": "已定位，将在下个版本修复" }
// response data
{ "id": 12, "feedbackId": 7, "senderType": "ADMIN", "senderName": "管理员",
  "content": "已定位，将在下个版本修复", "mine": false, "createTime": "2026-11-28 17:20:00" }
```

权限：`feedback:manage`。写 `ADMIN` 消息；PENDING 自动转 PROCESSING（附 SYSTEM 轨迹）。

### 3.3 新增：用户追评

`POST /api/v1/client/feedback/followup/{id}`

- 任意登录用户，但**服务端按 OIDC sub 校验归属**（只看得见自己的反馈）；越权返回 `40404`。
- 写 `USER` 消息；DONE 自动重开 PROCESSING（附 SYSTEM 轨迹）。

### 3.4 详情（带对话流）

`POST /api/v1/client/feedback/detail/{id}`

`FeedbackVO` 新增：

| 字段 | 说明 |
| --- | --- |
| `replyCount` | 回复条数（本反馈的对话流长度） |
| `replies[]` | 对话流消息数组，按 `create_time ASC, id ASC`；每条含 `mine`（当前查看者是否为发送方，前端据此决定气泡左右） |

> 管理员视角 `mine` 恒为 false（管控端靠 `senderType` 区分左右）；客户端用户视角按 sub 精确标记自己的追评。

### 3.5 查询条件扩展（列表 / 统计 / 计数共用同一筛选）

`POST /api/v1/client/feedback/list` 与 `/summary` 的 `FeedbackQueryCondition` 新增：

| 维度 | 字段 |
| --- | --- |
| 提交人 | `userId`（精确）/ `userName`（模糊）/ `department`（模糊）/ `tenantId`（精确） |
| 客户端 | `clientVersion`（精确）/ `ip`（模糊）/ `source` |
| 评分 | `minRating` / `maxRating`（与 `rating` 精确值共存时精确值优先） |
| 状态 | `statuses[]`（多值 OR，与 `status` 并存取并集） |
| 回复 | `hasReply`（true/false）/ `replyUserId` / `replyKeyword` |
| 时间 | `updateStartTime` / `updateEndTime` / `replyStartTime` / `replyEndTime`（原 `startTime`/`endTime` 为提交时间） |
| 排序 | `orderBy`（createTime/updateTime/rating）/ `orderDirection`（asc/desc） |

- `keyword` 扩展为同时匹配：反馈正文 / 联系方式 / 用户名 / **回复内容**。
- 所有模糊匹配由服务端转义 `%` / `_` / `\`，防通配符扫描。
- 排序字段与方向走 XML 白名单 `<choose>`，杜绝 SQL 注入。
- 回复相关用 `EXISTS` 子查询（命中 `idx_feedback_time`），避免 JOIN 造成主表行膨胀。
- 列表回复数用 `countByFeedbackIds` 一次批量聚合，无 N+1。

---

## 4. 桌面客户端接入

- 4 个 Tauri 命令：`feedback_submit` / `feedback_list` / `feedback_detail` / `feedback_followup`；
  三处登记齐全（`build.rs` AppManifest + `capabilities/default.json` + `lib.rs` generate_handler）。
- 请求统一走 `cloud_post`，Bearer 由 Rust 从 SSO 登录态注入；前端不接触令牌。
- UI：`意见反馈` 面板（账号菜单入口）含「提交反馈 / 我的反馈」两 tab；详情按聊天记录展示
  USER（右）/ ADMIN（左）/ SYSTEM（居中轨迹）三态；「已处理」仍可追评并自动重开。

---

## 5. 验收要点

- [x] 管理员可回复、用户可追评；内容和时间完整落库并按时间正序展示
- [x] 状态机拒绝非法流转；回复/追评自动驱动状态并留 SYSTEM 轨迹
- [x] 普通用户可提交（source=CLIENT），伪造 userId/userName/source 均被服务端覆盖
- [x] 用户只能看/追评自己的反馈（隔离条件由 token 注入）
- [x] 常见筛选维度（提交人、客户端、回复、时间、排序）可用；关键词覆盖回复内容
- [x] 后端 `mvn test` 通过；管控端 `vue-tsc` 通过；客户端 `tsc` / `cargo check` / `vite build` 通过

---

## 6. 已知事项

1. **历史埋点数据的归属**：旧版 `user_feedback` 埋点的 `userId` 来自 `effective_user()`，未登录时为「本机用户名@clientId」。这批历史记录在客户端「我的反馈」（按当前 OIDC sub 过滤）中不可见。未做臆测映射，如需迁移由产品明确规则后再处理。
2. **附件/图片**：仍不在本迭代范围（需对象存储）。
3. **站内信 / 推送通知**：用户收到回复后的主动提醒暂未接入，可后续接 Centrifugo 通道。


---

## 7. 追加：管控端反馈会话页（双 Tab）

在原有「反馈列表 / 反馈详情」之外，新增独立页面 `/feedback/conversations`（菜单：用户运营 → 反馈会话，
仅 `feedback:manage` 管理员可见）。一个页面两个 Tab，共用顶部筛选栏与同一份查询条件，切换不丢筛选。

### 7.1 两个视角

| Tab | 视角 | 说明 |
| --- | --- | --- |
| 回复流水 | 消息维度 | 一条对话消息一行，带出所属反馈的评分/状态/提交人/正文摘要；点反馈 ID 跳详情页看完整上下文；支持按消息类型（用户追评/管理员回复/状态轨迹）筛选 |
| 用户会话 | 用户维度 | 左侧按 `user_id` 聚合的用户列表（反馈数/回复数/最近互动时间）；右侧把该用户全部反馈与回复合并成一条聊天时间线，点选消息确定回复目标后可直接回复 |

### 7.2 新增接口（均需 `feedback:manage`）

| 接口 | 入参 | 返回 |
| --- | --- | --- |
| `POST /feedback/reply-flow` | FeedbackQueryCondition（含 senderType） | `PageResult<FeedbackReplyRowVO>` |
| `POST /feedback/users` | FeedbackQueryCondition | `PageResult<FeedbackUserVO>` |
| `POST /feedback/user-timeline?userId=` | userId | `FeedbackTimelineMessageVO[]`（时间正序，上限 200 条反馈） |

### 7.3 关键实现约定

- 回复流水与用户列表共用反馈列表的筛选条件与隔离口径（`ownerSub` 由服务端注入）；
- 用户列表按 `user_id` 分组，`only_full_group_by` 兼容（非分组列用 `MAX()`）；
  回复数与最近互动时间由 `countRepliesByUserIds` 一次批量补齐，避免 N+1；
- 会话时间线两次查询（该用户反馈 + 批量回复）在 Service 合并，反馈原文为 `FEEDBACK` 消息、
  对话流为 `REPLY` 消息，按 `create_time, id` 正序；
- 回复流水 SQL 显式加表别名（JOIN 场景避免 feedback/reply 同名字段歧义）；
- 时间线上限 200 条反馈，防止单个高活跃用户拖垮页面。

### 7.4 验证

- 新增 `FeedbackConversationIT`（真实 MySQL 5.7 + MockMvc）：覆盖三条 SQL 可执行性、
  only_full_group_by、关键词过滤、时间正序、JSON 契约，3 个用例通过，`@Transactional` 回滚不污染数据；
- 前端 `feedbackConversations.spec.ts` 契约测试 7 个用例通过（路由顺序/权限/接口路径/VO 字段对齐）；
- `vue-tsc --noEmit` 通过；`vite build` 通过。

---

## 8. 追加：反馈类型 / 严重程度 / 模块定位 / 截图附件

### 8.1 需求与范围

客户端反馈表单补齐四个维度：反馈类型（常显单选四分类）、严重程度（选填单选四档）、
模块/页面定位（选填输入）、问题截图（选填，最多 3 张、单张≤5MB）。管控端列表/详情/会话页
同步展示，列表与统计支持按新维度筛选。

### 8.2 数据模型

V26 迁移：

- `tbl_feedback` 增列 `dsh_feedback_type`（ISSUE/SUGGESTION/EXPERIENCE/OTHER）、
  `dsh_severity`（MINOR/NORMAL/MAJOR/BLOCKER）、`module_path`；均为 NULL 允许，历史数据不受影响。
- 新表 `tbl_feedback_attachment`（feedback_id/user_id/file_name/storage_path/content_type/file_size/create_time），
  `idx_feedback_id` 支撑详情批量取图，无 N+1。

文件本体落本地磁盘 `./data/feedback-attachments/<yyyyMMdd>/<uuid>.<ext>`（可通过
`dsh.feedback.attachment-dir` 覆盖），DB 只存相对路径，不存 BLOB。
本地 profile 关闭 Flyway，`all_tables.sql` 已同步；V26 已在本地 `mysql5` 容器执行并验证。

### 8.3 接口

| 接口 | 权限 | 说明 |
| --- | --- | --- |
| `POST /feedback/attachment/upload/{feedbackId}` | 登录用户 | multipart 上传图片；归属校验（普通用户只能传自己反馈），单反馈≤3 张、单图≤5MB、仅图片 MIME 白名单 |
| `GET /feedback/attachment/{id}` | 登录用户 | 流式下载；管理员可下全部，普通用户只能下自己反馈的附件 |

提交接口 `FeedbackSubmitRequest` 新增 `feedbackType`/`severity`/`modulePath`；
反馈列表查询条件新增同名字段（类型/严重度精确、模块模糊）。详情 VO 带 `attachments`（含下载 URL）。

### 8.4 三端契约

- **后端**：`FeedbackType`/`FeedbackSeverity` 两个枚举（非法 code 按未选处理，不拒绝提交）；
  VO 同时回传 code 与中文 label；会话时间线 likewise 带新字段与附件；`FeedbackAttachmentService`
  统一处理落盘/校验/归属。
- **客户端**：表单加四分类单选、严重程度单选、模块输入、截图选择（FileReader→base64）；
  新增 Tauri 命令 `feedback_upload_attachment`（multipart）与 `feedback_download_attachment`
  （带 Bearer 下载到本地临时目录，`<img>` 以 file:// 预览，因原生 img 无法附加鉴权头）；
  reqwest 增加 `multipart` feature；提交流程为「先提交拿 id → 再逐张上传」。
- **管控端**：列表加反馈类型/严重程度/模块列与筛选；详情加描述项与截图预览（axios blob + object URL，
  同样因 Bearer 头问题不能直接 img src）；提交弹窗与会话时间线同步带新字段。

### 8.5 验证

- 后端 `mvn test` 全量通过；新增 `FeedbackAttachmentServiceTest`（落盘/MIME/数量/归属/下载 URL，5 例）通过；
  `FeedbackConversationIT.newFieldsSubmitAndFilter` 在真实 MySQL 5.7 上验证新字段提交/详情回显/筛选 SQL 通过。
- 前端 `vue-tsc` 通过；`feedbackConversations.spec.ts` 扩至 12 例（新增 5 例锁三字段与附件前后端对齐）通过；
  全量 vitest 114 通过（唯一失败为既有 `centrifugoMonitor.spec.ts` 硬编码旧路径，与本次无关）。
- 客户端 `tsc`、`cargo check`（含 multipart feature）、全量 node 测试、`vite build` 全通过；
  `feedback-panel.test.mjs` 扩展锁住上传/下载命令三处登记与表单新字段。

### 8.6 已知边界

- 中文文案在 Windows 下 mvn 测试编译会被 GBK 损坏，IT 中断言只验 label 非空，精确文案由枚举单测覆盖。
- 附件存本地磁盘：多实例部署需改用共享存储（或对象存储），否则实例间附件不互通。
- 客户端附件预览下载到系统临时目录 `dsh-feedback-attachments`，不自动清理（文件小、量低）。

---

## 9. 附件存储路径改为 tbl_dict 实时配置

原实现把附件根目录写死在启动配置 `dsh.feedback.attachment-dir`，改路径要改 yml 再重启，多集群还会各写各的。
现改为走通用配置表 `tbl_dict`，运营在管控端「通用配置 → 意见反馈」改完即时生效、各节点自动收敛。

### 9.1 配置项

| 项 | 值 |
| --- | --- |
| code（`tbl_dict.dict_type_code`） | `feedbackAttachmentDir` |
| 块名（`tbl_dict.dict_type_name`） | 意见反馈 |
| 默认值 | `./data/feedback-attachments` |
| 启动兜底 | `dsh.feedback.attachment-dir`（配置表不可用 / 该行缺失时使用） |

### 9.2 生效链路

- 管控端 PATCH `/api/v1/admin/general-config` 保存 → 同事务自增 `tbl_dict_version` + 写 `tbl_dict_his`；
- 提交后本节点立即回源刷新，再经 Redis Pub/Sub 广播版本号唤醒其它节点；未启用 Redis 时由 15s 版本探测兜底；
- `FeedbackAttachmentService` 每次读写都重新解析存储根（`storageRoot()`），因此**改完下一次上传/下载即生效，无需重启**；
- 前端控件元数据由 `GENERAL_SCHEMA` 内置（`valueType: 'text'`），表里不存显示名。

### 9.3 安全与校验

- 保存时后端 `validateFeedbackAttachmentDir` 拦截 `..` 路径穿越片段与连续分隔符；前端 `validate` 同规则提前提示；
- 前端允许留空（语义为「回退启动配置」），后端同样放行空值；
- DB 只存**相对路径**（`yyyyMMdd/<uuid>.png`），与根目录解耦，切换根目录不需改历史数据。

### 9.4 已知边界（切换目录的语义）

切换根目录只影响**之后**的上传；已上传附件的相对路径按「当前根目录 + 相对路径」解析，
因此**切换目录前需先把旧目录文件迁移到新根目录**，否则旧附件无法定位。
这是刻意设计：避免在配置表里维护「历史根目录列表」这类易腐化状态。

### 9.5 验证

- `FeedbackAttachmentServiceTest` 扩至 7 例（新增「改配置后下次即写新目录」「配置表缺值回退启动配置」）；
- `FeedbackAttachmentDirLiveTest`：端到端锁住「改 tbl_dict → 不重启 → 下一次即写新目录」，并断言 DB 只存相对路径；
- `GeneralSettingServiceAttachmentDirTest`：路径穿越 / 连续分隔符被拒，相对路径、绝对路径、空值放行；
- 前端 `feedbackAttachmentDirSetting.spec.ts` 7 例锁住前端 schema ↔ 后端常量 ↔ 种子 SQL 三方一致；
- `GeneralSettingEnsurePermitTest` 的补种计数断言同步更新为 6 项（放行 + 4 Centrifugo + 附件路径）。

---

## 10. 反馈接口路径硬编码收口（三端统一常量）

此前反馈接口路径以字面量散落在三端多处，任何一端改前缀都会静默失配且编译期无法发现。
现统一收口到常量，并由跨端契约测试锁定三方一致。

### 10.1 三端常量

| 端 | 常量 | 值 | 说明 |
| --- | --- | --- | --- |
| 后端 | `FeedbackApiPaths.BASE` | `/api/v1/client/feedback` | Spring 类级 `@RequestMapping` 前缀 |
| 后端 | `FeedbackApiPaths.*_PATH` | `/submit` 等相对片段 | 方法级注解用，Spring 会拼在 BASE 之后 |
| 后端 | `FeedbackApiPaths.CLIENT_BASE` 及派生 | 完整绝对路径 | 服务端拼附件 URL 用 |
| 管控端前端 | `FEEDBACK_BASE`（api/feedback.ts） | `/v1/client/feedback` | **相对 axios baseURL**，故不含 `/api` |
| 客户端 Rust | `FEEDBACK_API`（cloud.rs） | `/api/v1/client/feedback` | 直连服务端，需完整路径 |

### 10.2 关键坑：Spring 路径不能拼两次

类级 `@RequestMapping(BASE)` 与方法级 `@PostMapping(BASE + "/submit")` 会拼成
`/api/v1/client/feedback/api/v1/client/feedback/submit`，请求落到静态资源处理器
（报 `No static resource api/v1/client/feedback/submit`）。
因此常量类刻意分成两套：方法级用相对片段 `*_PATH`，完整路径用 `CLIENT_BASE` 派生。

### 10.3 前端与服务端 URL 前缀差异

服务端返回的 `attachment.url` 是**含 `/api` 的绝对路径**（给直连的客户端用）；
管控端前端的 axios baseURL 已是 `/api`，直接拼该 url 会变成 `/api/api/...`，
因此前端用附件 id 自行拼 `${FEEDBACK_BASE}/attachment/${id}`。

### 10.4 验证

- 新增前端 `feedbackApiPaths.spec.ts`（9 例）：校验三端根路径一致、前端 = 后端去掉 `/api`、
  三端均无路径字面量、方法级映射用相对片段、后端常量类覆盖全部端点；
- `feedbackConversations.spec.ts` 断言同步更新为常量引用写法（12 例通过）；
- 客户端 `tests/feedback-panel.test.mjs` 增加「路径字面量只允许出现在常量定义处」断言；
- 后端 `mvn test` 全量通过；`SettingsModuleIT` 补 V25/V26 建表脚本后 8 例全过；
- 顺带修复既有失败：`ItOidcTestSupport.ALL_PERMISSIONS` 缺 `RELEASE_RECORD_MANAGE`，
  导致 `SettingsModuleIT` 的 release 用例 40301，已补齐并把 release 请求改用管理员令牌。

### 10.5 已知边界

（已解决，见第 11 节：本地库表结构过期与 `@Sql` 平台编码两个问题均已修复。）

---

## 11. 本地库表结构过期 + `@Sql` 平台编码乱码（已修复）

### 11.1 迁移链断裂：stat_date / client_mac 缺失

`stat_date`（能力分析日聚合生成列）与 `client_mac`（客户端 MAC 展示列）此前**只存在于
`external_docs/sql/` 的手工脚本**（20260907 / 20261116），没有进入 Flyway 迁移链：

| DDL | 原载体 | 影响 |
| --- | --- | --- |
| `stat_date` STORED 生成列 + `idx_stat_date` | `external_docs/sql/20260907/upgrade_20260907.sql` | 用 Flyway 建库的环境四张日志表缺列，趋势接口报 `Unknown column 'l.stat_date'` |
| `client_mac` | `external_docs/sql/20261116/client_device_identity.sql` | 两张客户端快照表缺列 |

而 `all_tables.sql`（全新环境）本就含这两列 —— 造成**增量环境与全新环境结构不一致**。

修复：
- 新增 **V27** `capability_stat_date_generated_column`：四张日志表补 `stat_date` 生成列 + `idx_stat_date`；
- 新增 **V28** `client_usage_client_mac`：两张客户端快照表补 `client_mac`；
- 同步 **V9** 建表脚本直接含 `stat_date`（新建库即正确，V27 只负责存量库修复）；
- 两个迁移均用 `information_schema` 判断 + `PREPARE` 动态执行，**幂等**（MySQL 5.7 不支持 `ADD COLUMN IF NOT EXISTS`）。

### 11.2 `@Sql` 平台编码导致中文乱码（测试基础设施缺陷）

`CapabilityModuleIT` 修完表结构后仍有 1 个用例失败，根因与表结构无关：

**`@Sql` 的 `encoding` 属性默认为空字符串，表示使用「平台编码」**（Windows 中文环境 = GBK，
由 `sun.jnu.encoding` 决定，而非 `Charset.defaultCharset()` 的 UTF-8）。
于是 UTF-8 编码的 SQL 脚本被按 GBK 解码，中文变成乱码写入库：

```
'安全扫描' UTF-8 字节 E5AE89E585A8E689ABE68F8F
  → 按 GBK 解码 → '瀹夊叏鎵鎻' → 再按 utf8mb4 写入库
  → 库里存 E780B9E5A48AE58F8FE98EB5...（乱码字节）
```

表现为「按名称查能力项查不到」「样本数据中文变乱码」，且**只在 Windows 上出现**。

修复：三个用中文 SQL 脚本的 IT 统一加 `config = @SqlConfig(encoding = "UTF-8")`：
- `CapabilityModuleIT`、`ReportFlowIT`、`SettingsModuleIT`

### 11.3 顺带修复的两个既有缺陷

- `SettingsModuleIT` 的 `@Sql` 只建 V4/V5，反馈提交要写 `tbl_feedback_reply`（V25）
  与 V26 新列 → 补 V25/V26 脚本，3 个 50001 用例恢复；
- `ItOidcTestSupport.ALL_PERMISSIONS` 缺 `RELEASE_RECORD_MANAGE` → release 相关用例 40301，
  补齐权限并把 release 请求改用管理员令牌。

### 11.4 验证

- **本地库与 `all_tables.sql` 完全一致**：自动化全量比对 466 列，缺失 0、多余 0；
  表清单 44 张全部对齐（仅本地多一张手工备份表 `tbl_plugin_catalog_bak_20261122`，非脚本范畴）；
- 本地库已执行 V27 / V28，重复执行幂等（列数不变）；
- 后端 `mvn test` 全量通过（单测 379）；
- 后端 `mvn -Pit test` 全量通过：**IT 34 用例 0 失败**（Capability 19 / Feedback 4 / Report 3 / Settings 8），
  `BUILD SUCCESS`。

### 11.5 排查经验

- 判断「是不是编码问题」别只看终端显示，要看**库里 `HEX(col)` 的真实字节**：
  `E780B9E5A48A...` 既不是「安全扫描」也不是「上传测试插件」的 UTF-8，
  而是被 GBK 解码后的乱码再编码的结果 —— 这才是决定性证据；
- `mysql -e` 客户端默认 `character_set_client=latin1`，
  灌 SQL 脚本必须加 `--default-character-set=utf8mb4`，否则手工灌数据也会乱码；
- MySQL `general_log` 能抓到 Spring 发出的**原始 SQL 文本**，是定位「谁把数据改成这样」的最快手段。

---

## 12. 其余既有失败修复（全部清零）

本轮把仓库里长期存在的既有失败全部修掉，两端测试从「有失败」变为「零失败」。

### 12.1 前端 `centrifugoMonitor.spec.ts`（硬编码路径）

测试用 `../../../wall-deepseek-harness-desk/...` 定位桌面端源码，多上溯了一层，
在 `dsh-manager-infos/` 工作区布局下找不到文件（ENOENT）。
改为 `../../wall-deepseek-harness-desk/...`（从 `dsh-manager-frontend` 上溯两级到工作区根），
不再写死绝对路径。8 例恢复通过。

### 12.2 客户端 `capability-context.test.mjs`（跨仓库契约，3 个失败）

| 断言 | 实际 | 结论 |
| --- | --- | --- |
| 面板未传当前 Profile | 上报逻辑已从面板搬进 `store.tsx`（与切 profile / 工作台后的自动上报共用口径），`store.tsx` 里 `capabilityApi.uploadUsed(items, profile)` 确实传了 profile | **断言过时**，改为检查 store 的真实调用点 |
| 管控端前端类型仍声明 clientMac | 后端 `ClientSummaryVO` / `ClientUsageItemVO` **仍返回** `client_mac`（`u.client_mac AS clientMac`，用于旧 dev- 行迁移），前端类型与后端 VO 一致 | **断言写错**：「不展示设备列」是 UI 决策，不该扩大成「类型里也不能声明」。改为断言类型保留 + 前后端契约同步，且面板仍不展示 |
| 详情信息条未展示用户/环境 | `ClientUsagePanel.vue` 详情区直接进能力清单表格，**确实没有**客户端身份/环境信息条 | **真实缺失**，已补 |

**新增详情信息条**：详情区顶部展示「客户端 ID / IP / 环境 / 用户」四项
（用户列与表格一致：用户名优先、完整 ID 走悬浮提示），补 `userLabel()` 辅助函数。

### 12.3 验证

- 客户端 `capability-context.test.mjs`：`CAPABILITY CONTEXT OK ✓`（此前 3 个 PROBLEMS）；
- 管控端 `vitest run`：**20 个文件 / 135 个用例全过**（此前 19 文件 + 1 失败）；
- 客户端全量 node 测试全过（含此前失败的 capability-context）、`tsc` 通过、`vite build` 通过、`cargo check` 通过；
- 后端 `mvn test` 全量通过（单测 379）、`mvn -Pit test` 34 用例 0 失败。

### 12.4 遗留（不影响提交）

`dsh-manager-frontend/` 下有 3 个历史遗留的临时构建目录
（`dist_verify_1795863420`、`dist-verify-attachment`、`dist-verify-v24`），
删除被安全机制拦截（`SHFileOperationW 失败: 0x78`，目录被占用）。
三者均已被 `.gitignore` 覆盖（`dist-verify*/`、`dist_verify*/`），**不会进入提交**，
待进程释放后手工删除即可。
