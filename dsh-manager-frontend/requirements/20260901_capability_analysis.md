# 能力生态分析（插件 / 技能）- 需求与接口契约

| 项目 | 内容 |
| --- | --- |
| 文档编号 | REQ-20260901 |
| 版本 | v2.4（前端对齐版本） |
| 创建日期 | 2026-09-01 |
| 状态 | 待评审 |
| 关联模块 | `dsh-manager-frontend/src/views/CapabilityAnalysis.vue`、`CapabilityDetail.vue` |
| 关联后端 | `dsh-manager-backend/.../controller/capability/CapabilityController.java`（`/api/v1/capability/**`） |
| 关联前端 Mock | 已下线（2026-09-02 移除，接口全部走真实后端） |

> 本文件描述「AI助手管控端 - 能力生态分析」统领视图与明细视图的需求及前后端接口契约，方便后端按相同契约实现。

---

## 1. 页面定位

本页面是 **AI助手客户端技能与插件使用分析的统领视图**，统一监控插件/技能的安装、调用及用户使用表现。

主页面聚焦整体趋势与统计指标，明细页可下钻查看每一项的实际表现（图表与表格）。

---

## 2. 模块组成

| 模块 | 路由 | 说明 |
| --- | --- | --- |
| 分析总览 | `/capability` | Tab 切换插件/技能 + 4 指标卡 + 4 图表 |
| 使用明细 | `/capability/detail` | 表格 + 排序 + 分页 |

---

## 3. 筛选条件（公共）

| 字段 | 说明 | 必填 |
| --- | --- | --- |
| `type` | `PLUGIN` 插件 / `SKILL` 技能 | 是 |
| `rangeDays` | 7 / 30 / 90 三档快捷；与 `startTime/endTime` 二选一 | 否 |
| `startTime` | yyyy-MM-dd | 否 |
| `endTime` | yyyy-MM-dd | 否 |
| `tenantId` | 租户 ID；空表示全部 | 否 |
| `name` | 名称模糊匹配 | 否 |

---

## 4. 核心指标卡

| 指标 | 含义 | 计算方式 |
| --- | --- | --- |
| 数量 | 当前上线的插件/技能总数 | 直接统计 |
| 安装次数 | 统计周期内累计安装次数 | 直接统计 |
| 调用次数 | 统计周期内累计调用次数 | 直接统计 |
| 安装成功率 | 安装成功次数 / 安装尝试次数 × 100% | 百分比，保留 1 位小数 |

每个指标卡附带周环比百分比（与上一统计周期对比），正值上升、负值下降；展示时附带「↗ / ↘」图标与「较上周上升/下降/新增」说明文案。

---

## 5. 图表区（4 个）

| 图表 | 类型 | 数据来源 |
| --- | --- | --- |
| 使用热度 TOP10 | 横向条形图（带前 N 排名角标） | `getCapabilityTop` |
| 安装趋势 | 柱（数量）+ 折线（增长率）双 Y 轴 | `getCapabilityInstallTrend` |
| 使用趋势 | 双 Y 轴折线图（调用次数 + 使用用户数） | `getCapabilityInvokeTrend` |
| 本地安装分布 | 柱状图；安装分布按区间（0-5、6-10…26以上） / 安装趋势按日期 | `getCapabilityDistribution` |

---

## 6. 明细视图

- 支持独立筛选条件（与总览同条件）；筛选变更后回到第 1 页
- 表格列：`名称 | 调用量 | 使用用户数 | 安装成功率`
- 列可排序（调用量、安装成功率）
- 分页默认每页 20 条；支持 10 / 20 / 50 切换
- 表格列头显示 ⇅ 标识提示可排序

---

## 7. 交互说明

- **筛选联动**：顶部筛选条件变更，所有图表 + 表格同步重查
- **页签联动**：切换 插件/技能 Tab 时所有视图切到对应数据源
- **时间维度联动**：近 7/30/90 日快捷档与日期范围互斥，选择日期范围时自动清空快捷档
- **视窗交互**：所有 ECharts 图表支持 tooltip / 色块数值 / 单击放大

---

## 8. 后端接口契约

> 路径前缀 `/api/v1/capability`，统一响应体 `{ code, message, data }`，鉴权沿用既有 Bearer Token。
> 时间格式与现有契约一致：`yyyy-MM-dd HH:mm:ss` / ISO；时区 `Asia/Shanghai`。

### 8.1 总览 / 4 指标卡

`GET /v1/capability/overview`

请求参数：见 §3 公共筛选参数。

```json
{
  "code": 0,
  "message": "OK",
  "data": {
    "type": "PLUGIN",
    "count": 32,
    "installCount": 4280,
    "invokeCount": 1284502,
    "useRatio": 92.4,
    "weekRatio": 6.5,
    "installWeekRatio": 12.4,
    "invokeWeekRatio": 18.2,
    "useRatioWeekRatio": -6.7
  }
}
```

字段含义：所有比值字段为百分比，保留 1 位小数；正值代表上升，负值代表下降。

### 8.2 使用热度 TOP10

`GET /v1/capability/top?metric=invokeCount|userCount`

```json
{
  "code": 0,
  "message": "OK",
  "data": {
    "metric": "invokeCount",
    "items": [
      { "rank": 1, "name": "安全扫描", "type": "PLUGIN", "invokeCount": 1200, "userCount": 198 }
    ]
  }
}
```

返回按 `metric` 排序后的 TOP 10。

### 8.3 安装趋势

`GET /v1/capability/trend/install?metric=installGrowth|installCount`

```json
{
  "code": 0,
  "message": "OK",
  "data": {
    "metric": "installGrowth",
    "items": [
      { "date": "2026-08-01", "installCount": 12, "installGrowth": 4.1 }
    ]
  }
}
```

`date` 为 `yyyy-MM-dd`；`installGrowth` 表示当日相对前一日的增长率（百分比，可为负）。

### 8.4 使用趋势

`GET /v1/capability/trend/invoke`

```json
{
  "code": 0,
  "message": "OK",
  "data": {
    "items": [
      { "date": "2026-08-01", "invokeCount": 410, "userCount": 36 }
    ]
  }
}
```

`invokeCount` 对应主 Y 轴调用次数，`userCount` 对应次 Y 轴用户数。

### 8.5 本地安装分布

`GET /v1/capability/distribution?metric=INSTALL_DIST|INSTALL_TREND`

```json
{
  "code": 0,
  "message": "OK",
  "data": {
    "metric": "INSTALL_DIST",
    "buckets": [
      { "label": "0-5 个", "userCount": 120, "installCount": 0 },
      { "label": "6-10 个", "userCount": 85, "installCount": 0 }
    ]
  }
}
```

- `INSTALL_DIST` 模式：`label` 为安装数量区间（如「0-5 个」），`userCount` 为该区间内用户数
- `INSTALL_TREND` 模式：`label` 为 `MM-dd`，`installCount` 为当日安装数

### 8.6 明细页（分页 + 排序）

`GET /v1/capability/detail?page=1&size=20&sortBy=invokeCount&sortDir=desc`

```json
{
  "code": 0,
  "message": "OK",
  "data": {
    "list": [
      { "name": "安全扫描", "type": "PLUGIN", "invokeCount": 1200, "userCount": 198, "useRatio": 95.0 }
    ],
    "total": 12,
    "page": 1,
    "size": 20
  }
}
```

`sortBy` 限定：`invokeCount` / `useRatio`；`sortDir`：`asc` / `desc`；非法值回退默认。

### 8.7 租户下拉选项

`GET /v1/capability/tenants`

```json
{
  "code": 0,
  "message": "OK",
  "data": {
    "list": [
      { "id": "t_001", "name": "示例租户A" }
    ]
  }
}
```

返回的列表第一项固定为 `id="" name="全部租户"`，便于前端做"全部"兜底展示。

### 8.8 单条明细（含每日趋势）— 主-从布局右侧详情

`GET /v1/capability/detail/by-name`

| Query | 类型 | 必填 | 说明 |
|---|---|---|---|
| `type` | `PLUGIN` / `SKILL` | 是 | 类型 |
| `name` | string | 是 | 插件/技能名称（精确匹配） |
| `rangeDays` | `7` / `30` / `90` | 否 | 时间快捷档，约定与第 8 节一致 |
| `tenantId` | string | 否 | 租户过滤 |

```json
{
  "code": 0,
  "message": "OK",
  "data": {
    "name": "安全扫描",
    "type": "PLUGIN",
    "invokeCount": 12300,
    "userCount": 1980,
    "useRatio": 95.2,
    "recentActiveTime": "2026-08-31T10:42:00.000Z",
    "description": "本插件用于日常运营，调用量较高，建议持续关注成功率指标。",
    "daily": [
      { "date": "2026-08-25", "invokeCount": 1760, "userCount": 282 },
      { "date": "2026-08-26", "invokeCount": 1820, "userCount": 290 },
      "..."
    ]
  }
}
```

- `daily` 数组长度由 `rangeDays` 决定（7/30/90）；
- `recentActiveTime` 缺省时前端展示「-」；
- 未匹配到 `name` 时返回 `code: 1001, message: "未找到"`。

---

## 9. 前端 Mock 策略（已下线）

> **2026-09-02 更新**：后端接口已全部实现（8 张 `tbl_plugin_*` / `tbl_skill_*` 分表），
> mock 中间件与 `mock/capabilityMock.mjs` 已删除，插件/技能分析全部走真实后端。
> 历史 mock 数据可从 git 记录找回（`git show HEAD~1:dsh-manager-frontend/mock/capabilityMock.mjs`）。

早期为支持后端未就绪时前端独立交付，Vite dev server 曾注册 mock 中间件（优先级高于 `server.proxy`），
由 `process.env.VITE_DISABLE_CAPABILITY_MOCK=1` 关闭。现该机制已整体移除。

当前联调方式：所有 `/api` 请求经 `server.proxy` 转发到真实后端，后端地址可由环境变量覆盖：

```bash
# 默认 http://localhost:8080；后端端口不同时覆盖
VITE_PROXY_TARGET=http://localhost:8080 npm run dev
```

注：本机 Spring 端口可能被沙箱注入的 `SERVER__PORT` 改写，且 Java 只监听 IPv6，
必要时写 `VITE_PROXY_TARGET=http://[::1]:<port>`。

---

## 10. 验收要点

- [ ] Tab 切换插件/技能后指标卡和图表正确更新
- [ ] 近 7/30/90 日与日期范围互斥生效
- [ ] 时间 / 租户 / 名称筛选变更触发图表和明细表格重查
- [ ] 明细页列排序、分页正常
- [ ] 路由传参保留筛选条件：明细 → 总览 → 明细不丢条件
- [ ] 关闭 mock 后所有接口走真实后端并返回相同契约的数据

---

## 11. 安装记录（2026-12-08 新增）

能力分析页新增第三个一级视图「安装记录」，与「能力概览」「客户端快照」并列。
与前两者口径不同：概览是窗口内聚合，安装记录是**原始事件流水**，一行 = 客户端上报的一次安装/卸载操作，
因此能带出单次操作的两个客户端实测值 —— 安装耗时与实际命中的仓库地址。

### 11.1 接口

`GET /api/v1/capability/install/logs`

| Query | 类型 | 必填 | 说明 |
|---|---|---|---|
| `type` | `PLUGIN` / `SKILL` | 否 | 不传 = 插件 + 技能合并（流水默认口径） |
| `keyword` | string | 否 | 能力编码 / 名称 / 包名 / 仓库地址 / 客户端 / 用户 模糊匹配 |
| `action` | `1` / `0` | 否 | 1 安装、0 卸载；不传 = 两者都要 |
| `profile` | string | 否 | 不传 = 全部环境；空串 = 只看「未指定」；具体值 = 精确匹配 |
| `rangeDays` | `7` / `30` / `90` | 否 | 时间快捷档，与 `startTime`/`endTime` 互斥，默认 7 |
| `tenantId` | string | 否 | 租户口径：全局共享（''/NULL）+ 该租户 |
| `page` / `size` | int | 否 | 默认 1 / 20，size 上限 100 |

响应 `data`：`{ list, total, page, size }`，`list` 行字段：

| 字段 | 说明 |
|---|---|
| `id` / `capKind` | 行标识与类型（插件表、技能表各自自增，跨表 id 不唯一） |
| `capCode` / `capName` / `capVersion` | 能力标识与本次操作版本；`capName` 旧数据可能为空，前端回退展示 `capCode` |
| `capSource` | `LOCAL` 本机安装 / `CATALOG` 目录安装；旧数据空串 |
| `packageSpec` | 安装入参（npm 包名或本地包名） |
| `registryUrl` | 实际命中的仓库地址；本地包 / 目录安装为 null |
| `installDurationMs` | 客户端实测安装耗时（毫秒）；旧客户端未上报为 null |
| `installAction` / `installStatus` | 1 安装 0 卸载 / 1 成功 0 失败 |
| `installTime` / `uninstallTime` | 客户端上报的真实操作时间（补报场景下早于入库时间） |
| `clientId` / `clientIp` / `userName` / `profile` | 上报身份与环境，`profile` 空串为「未指定」 |

### 11.2 展示约定

- 耗时：`<1s` 显示毫秒，`<60s` 显示秒（1 位小数），更长显示「X 分 YY 秒」；`null` 显示「—」（未上报，不是 0）；
- 仓库：长 URL 单行省略 + 悬浮看全，本地包安装显示「—」；
- 排序：`install_time DESC, cap_kind ASC, id DESC`，分页在后端完成；
- 实现位置：后端 `CapabilityController#installLogs` + `CapabilityMapper.selectInstallLogs/countInstallLogs`，
  前端 `src/components/InstallLogPanel.vue`（挂在 `CapabilityAnalysis.vue` 的 `installs` 视图）。
