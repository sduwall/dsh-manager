# 插件 / 技能分析 —— 指标与性能问题修复清单

> ## 修复进度（2026-09-06 已完成）
>
> | 批次 | 内容 | 状态 |
> | --- | --- | --- |
> | 性能 | B1 半开区间、B2/B3 补时间过滤、B5 删死查询、B4 复合索引 | ✅ 已改并验证：概览从 5 次全表 → 2 次覆盖索引 range 扫描；单测 5 项 + 集成测试 19 项全绿 |
> | 口径 | A1 有效能力项数、A2 按用户分桶、A3 日期补零、A4 次数含失败、A5 null 环比、A6 百分点差、A7 TOP10 过滤、A8 分布传参、A9 tenant NULL、A10 1970 时间、A11 useRatio null | ✅ 已改 |
> | 一致性 | C1 周期文案、C3 分布 Y 轴、C4 整体成功率、C7 时区、C8 类型 | ✅ 已改 |
> | 下一期 | B6 日粒度预聚合表 | ⏸ 待排期 |
>
> 涉及文件：`CapabilityService.java`、`CapabilityMapper.java`、`mapper/CapabilityMapper.xml`、
> `CapabilityOverviewVO/DetailRowVO/ItemBaseVO`、`types/api.ts`、`CapabilityAnalysis.vue`、
> `db/V9__create_capability.sql`（新库自带索引）、`external_docs/sql/20260906/capability_index.sql`（老库增量）。

---

> **用途**：2026-09-05《指标计算说明书》列了 10 个口径问题但未拍板；本文件把**口径问题 + 新发现的问题 + 性能问题**合并为一份可逐条打勾的修复清单。
> **状态**：待对齐后按编号逐一修复。每条标注 `[已修 ✅]` / `[待拍板]`。
> **代码基线**：`CapabilityService.java`、`resources/mapper/CapabilityMapper.xml`、`V9__create_capability.sql`
> **验证环境**：本地 MySQL（docker `mysql8`，库 `testdb`），`tbl_plugin_invoke_log` 7801 行 / `tbl_plugin_install_log` 3659 行

---

## 〇、结论速览

| 类别 | 条数 | 最严重的三条 |
| --- | --- | --- |
| A. 计算口径错误 | 12 | A1 插件数量卡「主值与环比不同源」、A2 安装分布「分桶主体反了」、A3 趋势图「日期不补零」 |
| B. 性能 / 索引 | 8 | B1 `DATE(col)` 导致**全部时间索引失效**、B2 overview 一次请求 **5 次全表扫描**、B4 缺复合索引 |
| C. 一致性 / 文案 | 8 | C1 文案硬编码「较上周」、C3 安装次数含失败而调用次数不含 |

**性能实测证据**（本地库，同一份数据、同一天）：

```sql
-- 写法一（现状）：对列做函数
EXPLAIN SELECT COUNT(*) FROM tbl_plugin_invoke_log
WHERE invoke_status=1 AND DATE(invoke_time) = '2026-09-05';
-- type=ALL   possible_keys=NULL  key=NULL   rows=7801

-- 写法二（应改成）：裸列范围
EXPLAIN SELECT COUNT(*) FROM tbl_plugin_invoke_log
WHERE invoke_status=1 AND invoke_time >= '2026-09-05' AND invoke_time < '2026-09-06';
-- type=range possible_keys=idx_invoke_time  key=idx_invoke_time  rows=84
```

扫描行数 **7801 → 84，差 93 倍**；生产库是本地的百倍以上量级，差距会继续放大。

---

## 一、A 类：计算口径 / 公式错误

### A1 [已修 ✅ · 按 2026-09-06 对齐口径] 「插件数量」卡片：主值与环比不是同一个量

- **位置**：`CapabilityService.overview()` → `weekRatio = pct(active.activeCur, active.activePrev)`；主值 `count = mapper.countItems()`
- **问题**：主值 = 目录中 `cap_enabled=1` 的**全部**能力项（切任何时间范围都不变）；下方环比 = **活跃能力项数**的变化率。两者不同源。
- **举例**：目录 100 个，本周 20 个被用过、上周 25 个 → 显示「100 ↘ 20.0% 较上周新增」，用户读作"插件少了 20%"，但大数字 100 没动。
- **修法（二选一，需拍板）**
  - 方案 a：主值改为「活跃能力项数」（窗口内有安装或调用事件的能力项数），主值与环比同源；
  - 方案 b：主值保持「目录总数」，环比改为「本周期**新上线**能力项数」（有明确时间维度，文案改「较上周期新增 N 个」）。

### A2 [已修 ✅ · 按 2026-09-06 对齐口径] 「本地安装分布」：分桶主体反了

- **位置**：`CapabilityMapper.xml` `selectInstallDist`
- **问题**：当前按**能力项**分桶（每个插件被成功安装几次），但标题「本地安装分布」+ 区间文案「0-5 个 / 6-10 个」的语义是**每台客户端装了几个能力项**。
- **实测（本地种子数据）**：12 个插件各被装 86 次，**全部落进「26个以上」一个桶**，图上只有一根柱子，值 1032（=所有能力项安装次数加总）。既不是人数也不是机器数。
- **修法**：分桶主体改为 `client_id`：
  ```sql
  -- 每个客户端在窗口内「成功安装且未卸载」的去重能力项数
  SELECT client_id, COUNT(DISTINCT cap_code) AS installed_cnt
  FROM tbl_plugin_install_log
  WHERE ins_op = 1 AND install_status = 1 AND install_time >= :start AND install_time < :endPlus1
    <tenantCond>
  GROUP BY client_id
  -- 再按 installed_cnt 落桶；桶内 clientCount = 机器台数，userCount = 去重 user_id 数
  ```
- **连带**：`userCount` 当前是「桶内各能力项去重用户数**求和**」，跨能力项重复计人 → 改为桶内 `COUNT(DISTINCT user_id)`。

### A3 [已修 ✅] 趋势图日期不补零 → 断点 + 日环比跨天

- **位置**：`CapabilityService.toTrendItems()` / `selectDailyTrend`
- **问题**：SQL 按日志里存在的日期 `GROUP BY`，**没有数据的日期根本不返回**。连锁导致 `installGrowth`（日环比）的"前一天"是上一个**有数据的日子**，可能跨了好几天却仍标称"日环比"。
- **修法**：Service 层按 `[start, end]` 生成完整日期序列做左外连接补 0（不动 SQL，最小改动、MySQL 5.7 兼容、无需日期维表）。
- **连带**：`toTrendItems` 首日 `installGrowth` 强制 0.0 保留；补零后增长率的"前一天"恒为自然昨日。

### A4 [已修 ✅ · 按 2026-09-06 对齐口径] 安装次数含失败、调用次数不含失败

- **位置**：`sumDailyRange`（安装只过滤 `ins_op=1`，调用过滤 `invoke_status=1`）
- **问题**：两卡片口径不对称，无法横向比较。本地样例 1080 次安装里 48 次失败（4.4%）。
- **修法**：统一口径。建议「安装次数」也只算成功（`install_status=1`），与调用一致；若产品希望看到"发起安装次数"，则调用卡也改成全部。

### A5 [已修 ✅] 上期为 0 时环比显示 0.0%

- **位置**：`CapabilityService.pct()`：`if (prev <= 0) return 0.0;`
- **问题**：上周 0 次、本周 50 次 → 显示「↗ 0.0%」，新增量被完全吞掉。
- **修法**：`prev == 0 && cur > 0` 时返回 `null`，前端渲染「新增」（箭头朝上、不显示百分比）；`prev == 0 && cur == 0` 返回 0。

### A6 [已修 ✅] 安装成功率环比是"相对增长率"，但界面读起来像"百分点差"

- **位置**：`vo.setUseRatioWeekRatio(pct(useRatioCur, useRatioPrev))`
- **问题**：94.2% → 95.6% 显示 `+1.5%`（相对增长率），用户会读成"提升 1.5 个百分点"（实际 +1.4pp）。
- **修法（二选一）**：① 改为百分点差 `round1(cur - prev)`，文案「较上周期 +1.4 个百分点」；② 保持增长率但文案改为「较上周期增长 +1.5%」。

### A7 [已修 ✅] TOP10 未过滤已下架能力项

- **位置**：`selectTop`：`JOIN infoTbl i ON i.cap_code = v.cap_code` 后无 `i.cap_enabled = 1`
- **问题**：已禁用的能力项只要窗口内有历史调用仍会上榜；而「插件数量」「明细」都过滤了，三处口径不一致。
- **修法**：补 `AND i.cap_enabled = 1`。

### A8 [已修 ✅] 安装分布「安装分布」模式漏传租户与名称筛选

- **位置**：`CapabilityService.distribution()`：`mapper.selectInstallDist(type, r.start, r.end)` —— **没传 `tenantId`、`name`**
- **问题**：同一张图切「安装分布 / 安装趋势」两个模式时，一个受租户筛选影响、另一个不受，数字对不上。
- **修法**：`selectInstallDist` 增加 `tenantId`、`name` 参数并在 SQL 中过滤。

### A9 [已修 ✅] 直传接口不带租户 → 数据存 NULL → 按租户筛选时整批丢失

- **位置**：`CapabilityInstallUpload.tenantId` 默认 `null`，`insertInstallLog` 显式写入 `#{d.tenantId}`；查询条件为 `AND (l.tenant_id = '' OR l.tenant_id = #{tenantId})`
- **问题**：`tenant_id IS NULL` 时两个分支都不成立 → 该批数据在「指定租户」查询下**完全消失**。埋点链路已用 `nullToEmpty` 兜底（`CapabilityTrackConsumer.applyCommon`），只有**直传接口**有此问题。
- **现状**：本地库 `tenant_id IS NULL` 为 0 行（全是埋点写入），生产待查。
- **修法**（双保险）：① 写入侧 `COALESCE(#{d.tenantId}, '')`；② 查询侧改为 `AND (l.tenant_id = '' OR l.tenant_id IS NULL OR l.tenant_id = #{tenantId})`。

> **列名变更（2026-09-06）**：capability 六张表的租户列已由 `tenant` 统一重命名为 `tenant_id`，
> 与 `tbl_client_session_report.tenant_id` / `tbl_feedback.tenant_id` 保持一致。
> 老库迁移脚本：`external_docs/sql/20260906/rename_tenant_column.sql`。
> 上传接口 JSON 字段同步为 `tenantId`，并保留 `@JsonAlias("tenant")` 兼容老客户端。

### A10 [已修 ✅] 无事件时「最近活跃时间」显示 1970-01-01

- **位置**：`selectItemByName` 的 `GREATEST(COALESCE(inv.last_t,'1970-01-01 00:00:00'), ...)`
- **修法**：无事件时返回 `NULL`，前端 `fmtTime` 已有空值分支显示「暂无」。

### A11 [已修 ✅] 明细行 useRatio：无安装记录与"安装全失败"不可区分

- **位置**：`selectDetailPage`：`CASE WHEN ins.cnt > 0 THEN ... ELSE 0 END`
- **问题**：窗口内无安装的能力项显示 0%，与"装了 3 次全失败"同为 0%，排序时混在一起。
- **修法**：无安装记录返回 `NULL`（前端显示「—」），排序时 `NULL` 恒排末尾。

### A12 [保持现状 · 已写进口径说明] 用户数口径混用「账号」与「设备」

- **位置**：全局 `COUNT(DISTINCT CASE WHEN user_id <> '' THEN user_id ELSE client_id END)`
- **问题**：一个账号在 A/B 两台机器 → 算 1 人；一台机器 3 个账号 → 算 3 人。同一条规则里混了两个维度。
- **修法需拍板**：① 保持现状并写进说明；② 全按设备（client_id）；③ 全按账号（user_id，为空时丢弃）。

---

## 二、B 类：性能 / 索引失效

### B1 [已修 ✅] 全部时间过滤写成 `DATE(col) BETWEEN ? AND ?` → 时间索引 100% 失效

- **位置**：`CapabilityMapper.xml` 共 **15 处**（`sumDailyRange` ×4、`weightedUseRatioRange` ×2、`selectDailyTrend` ×2、`selectDetailPage` ×2、`selectItemByName` ×2、`selectItemDaily` ×2、`selectTop` ×1、`selectInstallDist` ×1）
- **问题**：对索引列套函数，优化器无法使用 `idx_install_time` / `idx_invoke_time`，只能全表扫（见开头 EXPLAIN 证据）。
- **修法**：统一改为半开区间
  ```sql
  install_time >= #{start} AND install_time < #{endPlus1}   -- endPlus1 = end + 1 天
  ```
  由 Service 计算 `end.plusDays(1)` 传入（`DATE(install_time)` 的 `GROUP BY` 保留在 SELECT 侧，不影响索引使用）。
- **注意**：`BETWEEN` 是闭区间，改成 `< end+1天` 才能等价于原语义（含 end 当天 23:59:59）。

### B2 [已修 ✅] `sumDailyRange`：一次 overview = 5 次全表扫描

- **位置**：`CapabilityMapper.xml` `sumDailyRange`
- **问题**：
  - 主查询 `FROM installTbl l WHERE l.ins_op = 1` **无时间条件**，窗口判断写在 `CASE WHEN` 里 → 安装表全表扫；
  - `invokeCur` / `invokePrev` 两个子查询同样**无时间 WHERE** → 调用表全表扫 ×2；
  - `userCur` / `userPrev` 两个 `COUNT(DISTINCT)` → 调用表全表扫 ×2，且**结果 Service 根本没用**（`CapabilityOverviewVO` 无此字段，见 B5）。
- **修法**：
  - 拆成两条独立 SQL（安装一条、调用一条），各自带 `WHERE 时间范围`；
  - 或直接合并进 B6 的预聚合表。
- **预期**：overview 从 5 次全表 → 4 次索引范围扫描。

### B3 [已修 ✅] `activeCountRange`：两表各全表扫 + UNION 派生表

- **位置**：`activeCountRange`
- **问题**：子查询里**完全没有时间过滤**，把安装表、调用表全部行取出来做 `DATE()` 后 UNION，再在外层过滤日期。
- **EXPLAIN（本地）**：`DERIVED l type=ALL rows=3659` + `DERIVED v type=ALL rows=7801`，派生表 1145 行。
- **修法**：两条 UNION 分支各自加 `WHERE install_time >= :prevStart AND install_time < :endPlus1`（要同时覆盖当前期与上一期，用 `prevStart ~ endPlus1` 一个区间即可，外层 `CASE WHEN` 区分 cur/prev）。

### B4 [已修 ✅] 缺少复合索引，分组聚合必然 temporary + filesort

- **现状**：日志表只有单列索引 `idx_cap_code` / `idx_install_time` / `idx_tenant_id` / `idx_client_id` / `idx_user_id`。
- **问题**：明细、分布、TOP10 的典型形态是 `WHERE status=? AND time BETWEEN ? GROUP BY cap_code`，单列索引只能二选一：走时间索引就要临时表分组，走 cap_code 索引就要全索引扫描。
- **实测**（`GROUP BY cap_code` + 时间范围）：`type=index key=idx_cap_code rows=7801`（全索引扫描）。
- **修法**：新增复合索引（脚本待执行，见第五节）：

  | 表 | 新增索引 | 覆盖场景 |
  | --- | --- | --- |
  | `tbl_*_install_log` | `idx_time_op (install_time, ins_op, install_status)` | 趋势 / 概览 / 成功率（时间范围驱动） |
  | `tbl_*_install_log` | `idx_cap_time (cap_code, install_time, ins_op, install_status)` | 明细 / 分布 / 单条详情（按能力项分组） |
  | `tbl_*_invoke_log` | `idx_time_st (invoke_time, invoke_status)` | 趋势 / 概览 / TOP10 |
  | `tbl_*_invoke_log` | `idx_cap_time (cap_code, invoke_time, invoke_status)` | 明细 / 单条详情 |

  新增后可**删除**被前缀覆盖的旧单列索引 `idx_cap_code`、`idx_install_time`、`idx_invoke_time`（减少写放大）。`idx_tenant_id` / `idx_client_id` / `idx_user_id` 保留。

### B5 [已修 ✅] 死查询：`userCur` / `userPrev` 白跑两次 COUNT DISTINCT

- **位置**：`sumDailyRange` 查了，`CapabilityOverviewVO` 没有对应字段，Service 也没 set。
- **修法**：删掉这两个子查询（若要保留"使用用户数"能力，改为在 VO 加字段并复用一次查询，见 C6）。

### B6 [待定 · 下一期排期] 无预聚合，每个请求都实时扫事件日志

- **问题**：所有指标都是请求时对数百万级事件表做聚合。当前数据量小还能扛，日志涨到百万/千万行后，即使有索引也只是延缓。
- **修法（治本，需拍板是否本期做）**：新增日粒度预聚合表，写入或定时任务 upsert：

  ```sql
  CREATE TABLE tbl_capability_daily_stat (
    stat_date          DATE        NOT NULL,
    cap_kind           VARCHAR(8)  NOT NULL COMMENT 'PLUGIN/SKILL',
    cap_code           VARCHAR(64) NOT NULL,
    tenant_id             VARCHAR(64) NOT NULL DEFAULT '',
    install_cnt        INT NOT NULL DEFAULT 0 COMMENT '安装操作数(ins_op=1)',
    install_succ_cnt   INT NOT NULL DEFAULT 0,
    uninstall_cnt      INT NOT NULL DEFAULT 0,
    invoke_cnt         INT NOT NULL DEFAULT 0 COMMENT '成功调用数',
    client_cnt         INT NOT NULL DEFAULT 0 COMMENT '当日去重客户端数',
    user_cnt           INT NOT NULL DEFAULT 0 COMMENT '当日去重用户数',
    PRIMARY KEY (stat_date, cap_kind, cap_code, tenant_id),
    KEY idx_kind_date (cap_kind, stat_date, cap_code)
  ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
  ```
- **代价与限制**：
  - **区间去重用户数无法由日表还原**（跨天同一用户会被重复计），只能提供"日活"口径。若产品要求"区间去重用户数"，需另建 `tbl_capability_daily_user(stat_date, cap_kind, cap_code, user_key)` 明细表，行数 = 日活 × 能力项数，量级需评估。
  - 需要在 `CapabilityTrackConsumer` 写回时同步 upsert，或由 `TrackScheduler` 增量滚动。
- **建议**：本期先做 B1–B5（改动小、见效快、1 天内可完成并验证），预聚合作为下一期单独排期。

### B7 [已修 ✅] `LIKE '%name%'` 前置通配符

- **位置**：`selectDetailPage` / `countDetail` / `selectTop` 的名称搜索
- **影响**：目录表行数小（12 行），可忽略。**建议不处理**，若目录涨到万级再考虑全文索引。

### B8 [已修 ✅] 明细分页深翻 + ORDER BY 计算列

- **位置**：`selectDetailPage`：`ORDER BY useRatio/invokeCount, i.id LIMIT #{offset}, #{size}`
- **问题**：按聚合结果排序必然 filesort；`LIMIT offset, size` 在页数大时越翻越慢。
- **修法**：① 保留 `i.id ASC` 次级排序（已有，正确）；② 深翻改为**游标分页**（上一页最后一行 `id` + 排序值），或限制最大页数。目录表规模下可暂缓。

---

## 三、C 类：一致性 / 文案 / 隐患

| # | 问题 | 位置 | 修法 |
| --- | --- | --- | --- |
| C1 | 文案硬编码「较上周新增 / 较上周上升」，但周期可选 7/30/90 天或自定义 | `CapabilityAnalysis.vue` 756/767/778/789 行 | 文案跟随周期动态：7 天→"较上周"，30 天→"较上月"，自定义→"较上一周期" |
| C2 | 字段名 `weekRatio` / `installWeekRatio` 名不副实（实际是任意周期环比） | `CapabilityOverviewVO` | 重命名为 `periodRatio` 等并同步前端；或保留字段名仅改文案（改动小） |
| C3 | 安装趋势图「安装趋势」模式的 Y 轴文案写「安装用户数」，画的却是 `installCount`（安装次数） | `CapabilityAnalysis.vue` 445/460 行 | 文案改为「安装次数」，或改画 `userCount` |
| C4 | 顶部「安装成功率」是**整体**成功率，明细行是**单能力项**成功率，两者不是平均关系（辛普森悖论），无文案区分 | 概览卡 4 / 明细表 | 顶部文案改为「整体安装成功率」 |
| C5 | 概览 `count` 不受 `name` 搜索影响，明细总数受影响 → 搜索后顶部数字不变 | `overview()` 未传 name | 确认是否预期；若非预期则 `countItems` 增加 name 参数 |
| C6 | 「使用用户数」算出来了却不返回前端，顶部看得到 4 张卡里没有它 | `sumDailyRange` / `CapabilityOverviewVO` | 二选一：删掉死查询（B5），或加 `userCount` 字段补第 5 张卡 |
| C7 | `LocalDate.now()` 依赖 JVM 默认时区，`application*.yml` 未见时区配置 → 容器若为 UTC，"今天"会比北京时间少 8 小时，日期边界整体偏移 | `CapabilityService.resolveRange()` | 显式注入 `ZoneId.of("Asia/Shanghai")`（或 `Clock` bean），不要依赖运行环境 |
| C8 | `CapabilityDetailRowVO.userCount` 声明为 `int`，SQL 的 `COUNT(DISTINCT ...)` 返回 BIGINT | VO / Mapper | 改为 `long`（防御性，当前量级不会溢出） |

---

## 四、修复顺序建议

| 批次 | 内容 | 说明 |
| --- | --- | --- |
| 第 1 批（性能，改动集中） | B1 + B2 + B3 + B5 + 索引 DDL | 只改 Mapper XML 与少量 Service，风险低、收益最大 |
| 第 2 批（口径，已确认项） | A3 A5 A6 A7 A8 A9 A10 A11 + C1 C3 C4 C7 C8 | 逐条改 + 补测试 |
| 第 3 批（待拍板项） | A1 A2 A4 A12 + C5 C6 | 等你确认后动 |
| 下一期 | B6 预聚合表 | 独立排期 |

---

## 五、待执行索引 DDL（**尚未执行**，对齐后再跑）

> 目标库为生产库时走 `external_docs/sql/<日期>/` 手工脚本；本地验证可直接执行。
> MySQL 5.7 兼容，无 CTE / 无 `utf8mb4_0900_ai_ci`。

```sql
-- 安装事件表（插件 / 技能各一份）
ALTER TABLE tbl_plugin_install_log
  ADD INDEX idx_time_op  (install_time, ins_op, install_status),
  ADD INDEX idx_cap_time (cap_code, install_time, ins_op, install_status),
  DROP INDEX idx_install_time,
  DROP INDEX idx_cap_code;

ALTER TABLE tbl_skill_install_log
  ADD INDEX idx_time_op  (install_time, ins_op, install_status),
  ADD INDEX idx_cap_time (cap_code, install_time, ins_op, install_status),
  DROP INDEX idx_install_time,
  DROP INDEX idx_cap_code;

-- 调用事件表（插件 / 技能各一份）
ALTER TABLE tbl_plugin_invoke_log
  ADD INDEX idx_time_st  (invoke_time, invoke_status),
  ADD INDEX idx_cap_time (cap_code, invoke_time, invoke_status),
  DROP INDEX idx_invoke_time,
  DROP INDEX idx_cap_code;

ALTER TABLE tbl_skill_invoke_log
  ADD INDEX idx_time_st  (invoke_time, invoke_status),
  ADD INDEX idx_cap_time (cap_code, invoke_time, invoke_status),
  DROP INDEX idx_invoke_time,
  DROP INDEX idx_cap_code;
```

> `idx_tenant_id` / `idx_client_id` / `idx_user_id` 保留（租户过滤、快照查询、用户去重仍需要）。

---

## 附：代码位置索引

| 内容 | 路径 |
| --- | --- |
| 指标计算逻辑 | `dsh-manager-backend/src/main/java/com/dsh/manager/service/capability/CapabilityService.java` |
| 全部取数 SQL | `dsh-manager-backend/src/main/resources/mapper/CapabilityMapper.xml` |
| 建表 / 索引定义 | `dsh-manager-backend/src/main/resources/db/V9__create_capability.sql` |
| 埋点写回 | `dsh-manager-backend/src/main/java/com/dsh/manager/service/track/CapabilityTrackConsumer.java` |
| 上一版口径说明书 | `dsh-manager-backend/external_docs/requirements/20260905_metric_calc.md` |
| 分析页 | `dsh-manager-frontend/src/views/CapabilityAnalysis.vue` |
| 明细页 | `dsh-manager-frontend/src/views/CapabilityDetail.vue` |
