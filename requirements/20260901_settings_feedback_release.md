# 设置模块：意见反馈 + 版本情况 - 需求与接口契约

| 项目 | 内容 |
| --- | --- |
| 文档编号 | REQ-20260901-SETTINGS |
| 版本 | v1.1 |
| 创建日期 | 2026-09-01 |
| 状态 | 已实现（待联调） |
| 关联模块 | `dsh-manager-frontend/src/views/Settings.vue`、`src/components/feedback/*`、`src/utils/markdown.ts` |
| | `dsh-manager-backend/.../controller/feedback/*`、`controller/release/*`、`service/release/*` |
| 关联 DDL | `V4__create_release_note.sql`、`V5__create_feedback.sql`、`sql/20260901/tables.sql` |

> 本文档为**跨端设计总文档**（前端 + 后端 + 客户端渲染约定），先设计后实现。

---

## 1. 背景与目标

管控台当前缺少两个通用能力：

1. **用户声音收集入口**：使用者遇到问题无处反馈，产品侧只能被动等待群聊/工单反馈。
2. **版本信息出口**：客户端版本迭代后，用户不知道"更新了什么"，运营缺少统一的发布说明出口。

目标：在【设置】模块内，以业界通用交互提供「意见反馈」提交能力与「版本情况」发布/展示能力。

---

## 2. 范围

### 2.1 本迭代

| 编号 | 能力 | 说明 |
| --- | --- | --- |
| R1 | 设置菜单与页面 | 侧边栏新增「设置」入口，页面内两大模块卡片 |
| R2 | 意见反馈弹窗 | 5 档五角星评分（情感化文案）+ 建议文本框 + 低分问题归类 + 环境信息 |
| R3 | 反馈落库与查询 | 后端存储 + 提交接口 + 管理端分页查询接口 |
| R4 | 版本情况展示 | 版本时间线、新版本标记（最新/NEW）、三类更新内容（新增功能/修复/其他变动） |
| R5 | 版本发布维护 | 新增/编辑/发布/下线/删除，Markdown 编辑与预览 |
| R6 | 多端渲染 | 后端返回 Markdown 原文 + 结构化分节 + 净化 HTML；前端/客户端渲染格式化内容 |

### 2.2 不在本迭代

- 反馈的处理工单流（派单/回复/站内信回执）——本迭代仅落库 + 列表查询
- 反馈附件/图片上传（需对象存储，另立需求）
- 版本更新强推、灰度比例控制、客户端自动升级通道——仅做"信息展示"，不下发升级策略

---

## 3. 信息架构与菜单

```
设置 /settings
├── 模块一：意见反馈
│   └── 「去反馈」按钮 → FeedbackDialog（Modal）
└── 模块二：版本情况
    ├── 头部：当前最新版本 / 发布状态 / 「发布新版本」按钮
    └── 时间线：版本卡片（倒序）→ 展开查看三类更新内容
```

- 菜单位置：侧边栏最底部「设置」（业界惯例：系统级入口靠后），图标 `Setting`。
- **新版本红点**：侧边栏「设置」菜单项右上角红点，当"后端最新版本 ≠ 本地已读版本"时出现，进入设置页后自动置为已读。
- 红点状态存放于 `localStorage`（`dsh:settings:last-read-version`）。原因：管控台为共享 Token 鉴权、无单点用户身份，服务端不维护"每用户已读"状态；前端为集群部署多节点，只能由浏览器本地承载该视图态（详见 §7.1）。

---

## 4. 需求一：意见反馈

### 4.1 交互流程（业界通用：评分 → 补充 → 提交）

1. 点击「去反馈」打开弹窗（宽度 560px，居中，遮罩不可穿透）。
2. **评分**：5 颗五角星，鼠标 hover 逐颗点亮（含半星不做，业界反馈场景普遍为整星），点击锁定分数；右侧同步显示情感化文案。
3. **评分档位定义**（需求硬性约定）：

| 星级 | 文案 |
| --- | --- |
| 1 星 | 很糟糕 |
| 2 星 | 不满意 |
| 3 星 | 一般般 |
| 4 星 | 满意 |
| 5 星 | 超级赞 |

4. **低分引导**：评分 ≤ 2 星时，展开"问题类型"多选标签（崩溃闪退 / 卡顿性能 / 功能异常 / 数据错误 / 界面体验 / 其他），便于归类，选填。
5. **建议文本框**：`placeholder = 错过您的建议，我们可能失去优化机会！`，`maxlength=500` + 字数统计，选填（评分必填，文本选填，保证最低反馈门槛）。
6. **环境信息**：默认勾选「同时提交当前版本与环境信息（浏览器/分辨率/页面地址）」，提交时随请求带上，降低定位成本。
7. **联系方式**：选填（邮箱/手机号/工号），便于回访。
8. **提交**：按钮 loading + 防重复点击；成功 toast「感谢反馈，我们会认真对待每一条建议」并关闭弹窗；失败保留已填内容不关闭弹窗。

### 4.2 校验规则

| 字段 | 规则 |
| --- | --- |
| `rating` | 必填，1~5 整数 |
| `content` | 选填，≤ 500 字（后端硬校验，截断/拒绝以 `40001` 返回） |
| `contact` | 选填，≤ 64 字符 |
| `issueTypes` | 选填，枚举值集合，最多 6 项 |
| `envInfo` | 选填，≤ 1000 字符（由前端采集，服务端再截断兜底） |
| `fingerprint` | 选填，前端生成的幂等键（UUID，一次弹窗生命周期内固定），用于网络重试去重 |

### 4.3 接口

#### 4.3.1 提交反馈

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
  "fingerprint": "b3f1c0e2-..."
}
// response
{ "code": 0, "message": "success", "data": { "id": 12, "createTime": "2026-09-01 20:10:33" } }
```

- 幂等：`fingerprint` 命中已有记录（30 分钟内）直接返回原记录，不重复落库。
- 限流：同一 Token + IP 维度 60 秒内最多 3 条（超出返回 `42901`，前端提示"提交过于频繁"）。

#### 4.3.2 反馈列表（管理端）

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

## 5. 需求二：版本情况

### 5.1 内容结构（Markdown 三段式）

后端以 **Markdown** 为唯一存储格式（保真、易编辑、便于客户端复用），约定分节标题（不区分大小写、支持中英文别名）：

```markdown
## 新增功能
- 支持 xxx
- 支持 yyy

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

### 5.2 新版本标记规则

| 标记 | 规则 | 用途 |
| --- | --- | --- |
| `latest`（最新） | 已发布版本中，按「版本号 semver 倒序 → 发布时间倒序」取第一 | 版本卡片头部蓝色徽标 |
| `newFlag`（NEW） | `publishTime` 在最近 14 天内（可配置 `dsh.release.new-flag-days`） | 版本卡片红色 NEW 角标 |
| 菜单红点 | `latest.version !== localStorage 已读版本` | 侧边栏「设置」红点 |

> **关键：`latest` 不落库。** 集群下若把"最新"写成布尔字段，多实例并发发布会出现"两个最新"或"没有最新"的中间态。改为**查询时计算**（无状态、天然一致），代价仅是一次排序。详见 §7.2。

### 5.3 接口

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
- 前端**默认自行渲染 Markdown**（满足"前端渲染为格式化内容"），渲染异常时回退 `contentHtml`。

### 5.4 版本发布交互（业界设计）

- 入口：版本情况模块右上角「发布新版本」按钮（管理员操作，与其他管理页一致的 primary 按钮语义）。
- 弹窗（720px）：版本号（`x.y.z` 格式校验）、标题、发布日期（默认今天）、更新内容 Markdown textarea（带"插入三段模板"快捷按钮）、底部「存草稿 / 立即发布」。
- 编辑区右侧实时预览（三类分节卡片，与展示态一致），所见即所得。
- 列表项操作：编辑 / 下线 / 删除（删除二次确认）。已发布版本编辑后保持 PUBLISHED 并刷新 `update_time`，不改写 `publish_time`。
- 版本号唯一（DB 唯一索引 `uk_dsh_version`），重复返回 `40901`。

---

## 6. 页面视觉与样式（参考轻羽交互 + 本项目规范）

- 沿用现有 `page-card` / Element Plus 主色（`#2f6cff`），圆角 8px，卡片间距 16px。
- **星标**：`24px` 五角星，未选中 `#dcdfe6`，选中/悬停 `#FFB400`（暖橙，业界评分通用色），点击有 0.15s 缩放入场；右侧文案与星级同色系渐变（1 星 `#f56c6c` → 5 星 `#67c23a`）。
- **版本时间线**：`el-timeline` 时间轴，节点为版本号胶囊；三类内容用小图标 + 色标签（新增 `#2f6cff` / 修复 `#67c23a` / 其他 `#e6a23c`）；最新一条默认展开，其余折叠为"展开查看更新内容"。
- 空状态：版本为空时展示 `el-empty` + 「发布第一个版本」引导按钮。

---

## 7. 集群设计（前端集群 + 后端集群）

### 7.1 前端集群

| 关注点 | 方案 |
| --- | --- |
| 静态资源 | 由 Vite 产出带 hash 的静态资源，多节点发布无状态差异；版本号随包体（`__APP_VERSION__`） |
| 视图态 | 已读版本号、弹窗草稿等纯视图态存 `localStorage`，不依赖任何单节点内存 |
| 请求 | 全部经 `/api` 前缀由 Nginx 反代到后端集群，前端不持有节点信息 |
| 时间 | 展示用服务端返回的 `yyyy-MM-dd HH:mm:ss`（Asia/Shanghai），前端不自行拼时区 |

### 7.2 后端集群

| 关注点 | 方案 |
| --- | --- |
| 无状态 | 不引入本地可变状态；`latest` / `newFlag` 全部查询时计算，不做落库标记 |
| 缓存 | 版本列表读多写少 → 缓存。Redis 可用（`redis.enabled=true`，沿用既有 Lettuce 配置）时缓存 `dsh:release:list:*`、`dsh:release:latest`，TTL 10 分钟；Redis 关闭或异常时**降级 DB 直查**（与既有 Redis 降级策略一致），功能不受影响 |
| 缓存一致性 | 发布/编辑/下线/删除后 **删除缓存 key**（不更新缓存），避免并发写导致的旧值回写；TTL 兜底最终一致 |
| 幂等 | 反馈提交 `fingerprint` 去重（30 分钟窗口，DB 唯一索引 `uk_fingerprint` 兜底）；版本号 `uk_dsh_version` 保证发布幂等（重试返回 `40901`，不会重复发版） |
| 并发发布 | 依赖 DB 唯一索引做最终仲裁，不使用本地锁（本地锁在集群下无效）；如需跨实例串行，复用既有 ShedLock 基础设施 |
| 反馈写入 | 单表 INSERT，无跨实例共享状态；限流计数放 Redis（不可用时降级为放行 + 日志告警），不因限流组件故障阻断提交 |
| 灰度/回滚 | 版本内容"发布"是数据状态变更，回滚 = 将目标版本 `offline` 或改稿后重新 `publish`，无需代码回滚；已发布的旧版本内容变更不影响客户端已缓存内容 |

---

## 8. 数据模型

### 8.1 `tbl_release_note`（版本发布说明）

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

### 8.2 `tbl_feedback`（意见反馈）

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

---

## 9. 错误码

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

## 10. Markdown 渲染约定（跨端一致）

1. **存储**：Markdown 原文，仅支持子集（标题 `##`、无序列表 `-`/`*`、有序列表、加粗 `**`、行内代码 `` ` ``、链接 `[t](url)`）。
2. **服务端**：`MarkdownRenderUtil` 提供 `parseSections(md)`（分节 + 条目）与 `toSafeHtml(md)`（白名单构造 HTML）。
3. **前端**：`src/utils/markdown.ts` 提供同样的 `parseSections` / `renderMarkdown`（转义优先 + 白名单输出），默认使用前端渲染。
4. **客户端**：可直接用 `contentMd` 自行渲染；若端上无 Markdown 能力，使用 `contentHtml` 直接展示。
5. **安全**：任何路径下，输入中的 `<script>`、`on*` 事件、`javascript:` 协议均不会进入输出（转义在前，标签为程序构造）。

---

## 11. 验收要点

- [x] 侧边栏出现「设置」入口，进入后可见意见反馈与版本情况两个模块
- [x] 反馈弹窗：5 星可选，hover/选中文案与档位定义一致（很糟糕→超级赞）
- [x] 文本框 placeholder 为「错过您的建议，我们可能失去优化机会！」，字数上限 500
- [x] 评分 ≤ 2 星时出现问题类型标签；提交后提示成功且数据落库
- [x] 版本列表按版本倒序，最新版本带「最新」徽标，14 天内发布带 NEW
- [x] 版本内容按 新增功能 / 修复 / 其他变动 三类分组展示，Markdown 渲染为格式化内容（非裸文本）
- [x] 发布新版本后列表刷新、菜单红点出现；进入设置页后红点消失
- [x] 版本号重复提交返回 40901 并提示，不产生重复数据
- [x] 关闭 Redis 后版本/反馈接口仍可用（降级 DB，`NoOpReleaseLatestCache`）
- [x] 前端 `npm run build` 与 `npm run test` 通过（47 tests / build OK）
- [x] 后端 `mvn test` 通过（137 tests，不含需 DB 的 `ReportFlowIT`）

> 验收以自动化测试＋本地联调为准；涉及浏览器交互项（红点显隐、hover 点亮）需人工过一遍。

---

## 12. 实现期修正记录

实现与自测阶段发现并修复的 4 处问题（均已补测试锁定）：

| # | 问题 | 影响 | 修复 |
| --- | --- | --- | --- |
| 1 | Markdown 行内链接按**第一个** `)` 截断，未处理嵌套括号 | `[点我](javascript:alert(1))` 被提前截断，多余 `)` 残留为正文 | 前后端均以**配对括号**（深度计数）截断 URL：`MarkdownRenderUtil#findClosingParen`、`markdown.ts#findClosingParen` |
| 2 | `VersionCompareUtil` 版本正则把 `.` 也当预发布分隔符 | `1.0.x` 被判为合法版本号 | 预发布后缀仅允许 `-` 分隔（`1.0.0-beta.1` 仍合法）；前端校验正则同步 |
| 3 | `ReleaseNoteMapper.updateRelease` 漏写 `SET version` | 编辑版本时改版本号**静默失效** | SQL 补 `version = #{e.version}`，并新增单测断言 |
| 4 | `ReleaseNoteServiceTest` 中 Mockito `argThat` 匹配器未判空 | 打桩阶段以 null 实参过匹配器，抛 NPE | 匹配器改为 `c != null && ...` |

## 13. 待确认

1. **v0.3.10 样例原文**：当前按三段式结构预置占位内容（`V6__init_release_note_sample.sql`），拿到真实更新说明后替换。
2. **限流阈值**：默认 60 秒 3 条，可按运营反馈调整（配置项 `dsh.feedback.rate-limit`）。
3. **反馈处理流**：是否需要工单化（派单/回复）待产品确认，本迭代不做。
