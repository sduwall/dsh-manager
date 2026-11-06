# 插件 / 技能分析 —— 指标计算说明书

> **用途**：供产品与研发对齐「插件与技能分析」每个指标的业务定义、计算公式、取数来源。  
> **版本**：基于 `feature-20260904-wall-track` 分支（2026-09-04）代码。  
> **样例数据**：本地 MySQL 5.7.28 + `V10__init_capability_sample.sql` 种子数据，基准日 2026-09-05。  
> **状态**：文档中标注 ⚠️ 的部分为**已发现的口径问题**，需产品拍板，详见第五章。

---

## 一、全局约定（所有指标共用）

### 1.1 统计类型：插件 / 技能完全分开

插件和技能是**两套独立的表**，字段完全相同，靠请求参数 `type` 路由：

| type     | 能力目录表             | 安装事件表                    | 调用事件表                   |
| -------- | ----------------- | ------------------------ | ----------------------- |
| `PLUGIN` | `tbl_plugin_info` | `tbl_plugin_install_log` | `tbl_plugin_invoke_log` |
| `SKILL`  | `tbl_skill_info`  | `tbl_skill_install_log`  | `tbl_skill_invoke_log`  |

> 传给后端的 type 只要不是 `SKILL`，一律按 `PLUGIN` 处理。

### 1.2 时间窗口怎么算

页面有两个入口，二选一：

- **快捷档** `rangeDays` = 7 / 30 / 90
- **自定义** `startTime` + `endTime`

窗口是**闭区间**（含首尾两天），且**总是以上一期做对比**：

```
当前周期 = [start, end]
周期长度 len = end - start + 1（天）
上一周期 = [start - len, start - 1]     ← 与当前周期等长、紧邻其前
```

若前端误传了倒置区间（start > end），后端会自动交换，不会返回空数据。

### 1.3 「用户数」的统一口径

全模块所有"用户数"都按同一条规则去重：

```sql
COUNT(DISTINCT CASE
    WHEN user_id IS NOT NULL AND user_id <> '' THEN user_id
    ELSE client_id
END)
```

**业务含义**：优先按登录账号（user_id）去重；客户端没上报账号时，退化为按设备（client_id）去重。

⚠️ **需要产品确认**：一个账号在 A、B 两台电脑上使用时算 **1 个用户**；一台电脑上有 3 个账号登录时算 **3 个用户**。当前口径混用了"账号"和"设备"两个维度。

### 1.4 租户口径

- 不传 `tenantId`：统计**全部**数据
- 传 `tenantId`（如 `t_001`）：统计「该租户的数据」+「全局共享数据（`tenant=''`）」

### 1.5 事件有效性过滤

| 过滤条件                 | 含义            | 哪些指标用了                         |
| -------------------- | ------------- | ------------------------------ |
| `ins_op = 1`         | 只要安装事件，排除卸载事件 | 安装次数、安装成功率、分布、明细的安装部分          |
| `install_status = 1` | 安装成功          | **仅**安装成功率、分布（次数统计没用）          |
| `invoke_status = 1`  | 调用成功          | 调用次数、TOP10、使用用户数、明细的调用部分       |
| `cap_enabled = 1`    | 能力项未下架        | 插件数量、明细、分布（**TOP10 没用**，见 4.7） |

---

## 二、数据表与字段字典

### 2.1 能力目录表 `tbl_plugin_info` / `tbl_skill_info`

| 字段                | 类型           | 说明                              |
| ----------------- | ------------ | ------------------------------- |
| `id`              | BIGINT       | 主键                              |
| `cap_code`        | VARCHAR(64)  | 能力编码。客户端未上报时，应用层用 `cap_name` 兜底 |
| `cap_name`        | VARCHAR(128) | 能力名称                            |
| `cap_version`     | VARCHAR(32)  | 版本号                             |
| `cap_description` | VARCHAR(500) | 描述（单条详情页展示）                     |
| `cap_enabled`     | TINYINT      | 1-启用，0-禁用                       |

> 唯一键 `uk_name_code(cap_name, cap_code)`：**先按名称归组，同名再按编码区分**。  
> 这是 2026-09-04 调整后的归类规则，解决了"同名插件被注册成多条"的问题。

### 2.2 安装事件表 `tbl_plugin_install_log` / `tbl_skill_install_log`

一次安装或卸载上报**一条**记录。

| 字段                                 | 说明                                    |
| ---------------------------------- | ------------------------------------- |
| `message_id`                       | 埋点幂等键，唯一；直传接口为 NULL。**重放时静默跳过，不重复计数** |
| `cap_code`                         | 能力编码                                  |
| `tenant` / `user_id` / `client_id` | 租户 / 用户 / 客户端                         |
| `ins_op`                           | **1-安装，0-卸载**                         |
| `install_status`                   | **1-成功，0-失败**                         |
| `install_time`                     | 事件发生时间（统计按 `DATE(install_time)` 归日）   |
| `uninstall_time`                   | 卸载时间                                  |

### 2.3 调用事件表 `tbl_plugin_invoke_log` / `tbl_skill_invoke_log`

一次调用上报**一条**记录。

| 字段                                              | 说明                |
| ----------------------------------------------- | ----------------- |
| `message_id`                                    | 幂等键，同上            |
| `cap_code` / `tenant` / `user_id` / `client_id` | 同上                |
| `invoke_status`                                 | **1-成功，0-失败**     |
| `duration_ms` / `response_code`                 | 耗时 / 响应码（当前未参与分析） |
| `invoke_time`                                   | 调用时间              |

### 2.4 客户端快照表 `tbl_plugin_client_usage` / `tbl_skill_client_usage`

记录每个客户端**当前**在用 / 已调用哪些能力（`is_used` / `is_called`）。

> ⚠️ **这 2 张表目前完全没有参与任何分析指标的计算**，只在"查询某客户端在用能力"接口里使用。  
> 这意味着"当前有多少客户端正在使用某插件"这类指标**目前无法提供**。

---

## 三、样例基准

后续所有计算样例统一使用以下参数（与页面默认保持一致）：

| 项        | 值                                 |
| -------- | --------------------------------- |
| 统计类型     | `PLUGIN`（插件）                      |
| 时间档      | 近 30 天（`rangeDays=30`）            |
| 租户       | 全部                                |
| 基准日      | 2026-09-05                        |
| **当前周期** | **2026-08-07 ~ 2026-09-05（30 天）** |
| **上一周期** | **2026-07-08 ~ 2026-08-06（30 天）** |

样例库数据量：目录 12 个插件；近 30 天安装事件 1080 条（成功 1032 / 失败 48）、调用事件 2280 条。

---

## 四、指标详解


### 4.1 插件数量

| 项        | 内容                                 |
| -------- | ---------------------------------- |
| **页面位置** | 顶部第 1 张指标卡，标题「插件数量」/「技能数量」         |
| **业务定义** | 能力目录中**处于启用状态**的能力项总数              |
| **API**  | `POST /api/v1/capability/overview` |

**计算公式**

```sql
SELECT COUNT(*) FROM tbl_plugin_info WHERE cap_enabled = 1;
```

**取数**：`tbl_plugin_info.cap_enabled`

**计算样例**

```
tbl_plugin_info 中 cap_enabled=1 的记录 = 12 条
→ 插件数量 = 12
```

**下方「较上周新增」是怎么来的**

```sql
-- 活跃能力项数：窗口内有过安装或调用事件的 distinct 能力项
SELECT COUNT(DISTINCT cap_code) FROM (
    SELECT cap_code, DATE(install_time) AS evt_date FROM tbl_plugin_install_log WHERE ins_op = 1
    UNION ALL
    SELECT cap_code, DATE(invoke_time)              FROM tbl_plugin_invoke_log   WHERE invoke_status = 1
) e WHERE evt_date BETWEEN '2026-08-07' AND '2026-09-05';
```

```
活跃能力项 cur = 12，prev = 12
环比 = (12 - 12) / 12 × 100 = 0.0%
```

⚠️ **问题 1（严重）：主值与环比不是同一个量**

- 卡片大数字 = **目录里全部 12 个插件**，切任何时间范围都不会变
- 下面小字 = **活跃插件数的变化率**，会随时间范围变

举例：目录 100 个插件，本周只有 20 个被用过、上周 25 个 → 卡片显示「100」，下面显示「↘ 20.0% 较上周新增」。用户会以为是"插件数量减少了 20%"，实际是"活跃插件少了 20%"，而大数字 100 纹丝不动。

⚠️ **问题 2：文案写死"上周"**

无论选 7 天、30 天、90 天还是自定义区间，文案恒为「较上周新增」。

---

### 4.2 安装次数

| 项        | 内容                           |
| -------- | ---------------------------- |
| **页面位置** | 顶部第 2 张指标卡「安装次数」             |
| **业务定义** | 统计周期内，客户端上报的**安装操作次数**（不含卸载） |

**计算公式**

```sql
SELECT COUNT(*) FROM tbl_plugin_install_log
WHERE ins_op = 1                                    -- 只要安装，排除卸载
  AND DATE(install_time) BETWEEN #{start} AND #{end};
```

**取数**：`tbl_plugin_install_log.ins_op`、`install_time`

**计算样例**

```
当前周期 2026-08-07 ~ 2026-09-05：1080 条
上一周期 2026-07-08 ~ 2026-08-06：1080 条
环比 = (1080 - 1080) / 1080 × 100 = 0.0%
→ 安装次数 = 1080，环比 0.0%
```

⚠️ **问题 3：含失败的安装**

只过滤了 `ins_op=1`，**没有过滤 `install_status`**，所以**安装失败的操作也被计为一次"安装次数"**。  
样例中 1080 次里有 48 次是失败的，占 4.4%。

对比：**调用次数只统计成功的**（见 4.3），两者口径不对称。

---

### 4.3 调用次数

| 项        | 内容                |
| -------- | ----------------- |
| **页面位置** | 顶部第 3 张指标卡「调用次数」  |
| **业务定义** | 统计周期内，**调用成功**的次数 |

**计算公式**

```sql
SELECT COUNT(*) FROM tbl_plugin_invoke_log
WHERE invoke_status = 1                             -- 只统计成功调用
  AND DATE(invoke_time) BETWEEN #{start} AND #{end};
```

**取数**：`tbl_plugin_invoke_log.invoke_status`、`invoke_time`

**计算样例**

```
当前周期：2280 条
上一周期：2292 条
环比 = (2280 - 2292) / 2292 × 100 = -0.5235... → 保留 1 位小数 = -0.5%
→ 调用次数 = 2280，环比 -0.5%
```

⚠️ **问题 4：与安装次数口径不对称**

调用次数只算成功，安装次数却算全部。建议统一：要么都只算成功，要么都算全部。

---

### 4.4 安装成功率

| 项        | 内容                      |
| -------- | ----------------------- |
| **页面位置** | 顶部第 4 张指标卡「安装成功率」       |
| **业务定义** | 统计周期内，安装成功的次数占全部安装操作的比例 |

**计算公式**

```sql
SELECT ROUND(
    SUM(CASE WHEN ins_op = 1 AND install_status = 1 THEN 1 ELSE 0 END) * 100.0
  / SUM(CASE WHEN ins_op = 1 THEN 1 ELSE 0 END), 1)
FROM tbl_plugin_install_log
WHERE DATE(install_time) BETWEEN #{start} AND #{end};
```

**取数**：`tbl_plugin_install_log.ins_op`、`install_status`、`install_time`

**计算样例**

```
当前周期：成功 1032 次 / 全部 1080 次
        = 1032 ÷ 1080 × 100 = 95.555... → 95.6%
上一周期：成功 1032 次 / 全部 1080 次 = 95.6%
环比 = (95.6 - 95.6) / 95.6 × 100 = 0.0%
→ 安装成功率 = 95.6%，环比 0.0%
```

**历史说明**：这个卡片早期叫「使用率」，后端字段名至今仍是 `useRatio`。后来口径改为安装成功率，前端标题已同步，但**字段名未改**，研发看代码时注意别被名字误导。

⚠️ **问题 5：环比是"增长率"不是"百分点差"**

若上期 94.2%、本期 95.6%，显示的是 `+1.5%`（相对增长率），而不是 `+1.4 个百分点`。产品需确认期望哪种。

---

### 4.5 使用用户数

| 项        | 内容                                   |
| -------- | ------------------------------------ |
| **页面位置** | 使用趋势图（次轴）、TOP10 切换「使用用户数」、明细列表「用户数」列 |
| **业务定义** | 统计周期内，有过**成功调用**的去重用户数               |

**计算公式**

```sql
SELECT COUNT(DISTINCT CASE
    WHEN user_id IS NOT NULL AND user_id <> '' THEN user_id ELSE client_id END)
FROM tbl_plugin_invoke_log
WHERE invoke_status = 1 AND DATE(invoke_time) BETWEEN #{start} AND #{end};
```

**取数**：`tbl_plugin_invoke_log.user_id`、`client_id`、`invoke_status`、`invoke_time`

**计算样例**

```
当前周期成功调用的去重用户 = 55
→ 使用用户数 = 55
```

> 注意：概览接口虽然内部算了这个值，但**没有返回给前端**，所以顶部 4 张卡里看不到它。

---


### 4.6 使用热度 TOP10

| 项        | 内容                        |
| -------- | ------------------------- |
| **页面位置** | 第一个图表「插件使用热度 TOP10」       |
| **业务定义** | 按调用次数（或使用用户数）排出前 10 名的能力项 |
| **可切换**  | 「调用次数」/「使用用户数」两种排名依据      |

**计算公式**

```sql
SELECT i.cap_name AS name,
       COUNT(*) AS invokeCount,
       COUNT(DISTINCT CASE WHEN v.user_id IS NOT NULL AND v.user_id <> '' THEN v.user_id ELSE v.client_id END) AS userCount
FROM tbl_plugin_invoke_log v
JOIN tbl_plugin_info i ON i.cap_code = v.cap_code
WHERE v.invoke_status = 1
  AND DATE(v.invoke_time) BETWEEN #{start} AND #{end}
GROUP BY i.cap_code, i.cap_name
ORDER BY invokeCount DESC, i.cap_code ASC      -- 并列时按编码升序保证稳定
LIMIT 10;
```

**取数**：`tbl_plugin_invoke_log`（`invoke_status`, `invoke_time`, `user_id`, `client_id`）+ `tbl_plugin_info`（`cap_code`, `cap_name`）

**计算样例**（近 30 天，按调用次数）

| 排名 | 名称   | 调用次数 | 使用用户数 |
| -- | ---- | ---- | ----- |
| 1  | 安全扫描 | 190  | 55    |
| 2  | 文件加密 | 190  | 55    |
| 3  | 屏幕水印 | 190  | 55    |
| 4  | 远程协助 | 190  | 55    |
| 5  | 打印管控 | 190  | 55    |
| 6  | 外设管控 | 190  | 55    |
| 7  | 流量审计 | 190  | 55    |
| 8  | 病毒查杀 | 190  | 55    |
| 9  | 漏洞修复 | 190  | 55    |
| 10 | 合规基线 | 190  | 55    |

> 种子数据是均匀生成的，所以 12 个插件调用量完全相同（并列），此时按 `cap_code` 升序取前 10，被挤掉的是「数据防泄」「终端防火墙」。

⚠️ **问题 6：未过滤已下架的能力项**

`JOIN` 出来的结果**没有加 `i.cap_enabled = 1`**，所以已禁用的插件只要窗口内有历史调用，仍会出现在 TOP10 里。而插件数量、明细列表都过滤了，口径不一致。

---


### 4.7 安装趋势

| 项        | 内容                      |
| -------- | ----------------------- |
| **页面位置** | 第二个图表「安装趋势」，柱状图，Y 轴「数量」 |
| **业务定义** | 统计周期内**每天**的安装次数        |

**计算公式**

```sql
SELECT d.stat_date, SUM(d.install_count), SUM(d.invoke_count), SUM(d.user_count)
FROM (
    SELECT DATE(l.install_time) AS stat_date, COUNT(*) AS install_count, 0, 0
    FROM tbl_plugin_install_log l
    WHERE l.ins_op = 1 AND DATE(l.install_time) BETWEEN #{start} AND #{end}
    GROUP BY DATE(l.install_time)
    UNION ALL
    SELECT DATE(v.invoke_time), 0, COUNT(*), COUNT(DISTINCT ...)
    FROM tbl_plugin_invoke_log v
    WHERE v.invoke_status = 1 AND DATE(v.invoke_time) BETWEEN #{start} AND #{end}
    GROUP BY DATE(v.invoke_time)
) d GROUP BY d.stat_date ORDER BY d.stat_date;
```

**取数**：`tbl_plugin_install_log.install_time`（`ins_op=1`）

**计算样例**（近 30 天，截取部分日期）

| 日期         | 安装次数 | 调用次数 | 使用用户数 |
| ---------- | ---- | ---- | ----- |
| 2026-08-07 | 36   | 72   | 6     |
| 2026-09-01 | 36   | 72   | 6     |
| 2026-09-02 | 36   | 84   | 7     |
| 2026-09-03 | 36   | 84   | 7     |
| 2026-09-04 | 36   | 72   | 6     |
| 2026-09-05 | 36   | 84   | 7     |

⚠️ **问题 7（严重）：没有数据的日期直接消失**

上面的 SQL 是"有哪些天的事件就返回哪些天"，**不会为没有事件的日期补 0**。

实测：若数据只更新到 09-02，选「近 7 天」（08-30~09-05）时图上**只会出现 4 个点**，09-03/04/05 三天凭空消失，看起来像"数据断更了"。

⚠️ **问题 8：日增长率的分母是"上一个有数据的日子"**

后端还会算一列 `installGrowth`（日环比），逻辑是"当天安装数 vs 上一条记录的安装数"。一旦中间有日期缺失，这个"日环比"实际跨了好几天，却仍标称"日"。

> 好消息：前端当前只画安装数量的柱子，**没有展示这根增长率折线**，所以暂时看不到。但接口仍返回该字段。

---

### 4.8 使用趋势

| 项        | 内容                             |
| -------- | ------------------------------ |
| **页面位置** | 第三个图表「使用趋势」，双轴折线               |
| **业务定义** | 统计周期内**每天**的调用次数（主轴）与使用用户数（次轴） |

**计算公式**：与 4.7 同一条 SQL，只是前端取用不同的列。

**取数**：`tbl_plugin_invoke_log.invoke_time`、`invoke_status`、`user_id`、`client_id`

**计算样例**：见 4.7 表格中的「调用次数」「使用用户数」两列。

⚠️ 同样存在 4.7 的「日期不补零」问题。

---


### 4.9 本地安装分布

| 项        | 内容                             |
| -------- | ------------------------------ |
| **页面位置** | 第四个图表「本地安装分布」，可切换「安装分布」/「安装趋势」 |
| **业务定义** | ⚠️ **当前实现与标题语义不符，见下**          |

**当前实际计算逻辑**

```sql
-- 第一步：统计每个能力项在窗口内被成功安装的次数
SELECT i.cap_code,
       COUNT(l.cap_code) AS installed,                    -- 该能力项被成功安装的总次数
       COUNT(DISTINCT CASE WHEN l.user_id ... END) AS user_count
FROM tbl_plugin_info i
LEFT JOIN tbl_plugin_install_log l
       ON l.cap_code = i.cap_code AND l.ins_op = 1 AND l.install_status = 1
      AND DATE(l.install_time) BETWEEN #{start} AND #{end}
WHERE i.cap_enabled = 1
GROUP BY i.cap_code;

-- 第二步：按"被安装的次数"把能力项分到 6 个区间，并对每个区间求和
```

**取数**：`tbl_plugin_info.cap_enabled` + `tbl_plugin_install_log`（`ins_op`, `install_status`, `install_time`, `user_id`, `client_id`）

**计算样例**（近 30 天）

| 区间        | installCount（图上画的值） | userCount | 落在该区间的能力项个数 |
| --------- | ------------------- | --------- | ----------- |
| 0-5 个     | 0                   | 0         | 0           |
| 6-10 个    | 0                   | 0         | 0           |
| 11-15 个   | 0                   | 0         | 0           |
| 16-20 个   | 0                   | 0         | 0           |
| 21-25 个   | 0                   | 0         | 0           |
| **26个以上** | **1032**            | 456       | **12**      |

推算过程：12 个插件每个被成功安装 86 次（1032 ÷ 12），86 > 26，因此**全部落入「26个以上」这一个桶**。图上会只有一根柱子，高度 1032。

⚠️ **问题 9（严重）：三处对不上**

1. **分桶主体错了**：现在按「能力项」分桶（每个插件被装了几次）；从标题「本地安装分布」和区间文案「0-5 个 / 6-10 个」看，应该是按「**客户端**」分桶（每台电脑装了几个插件），Y 轴才是客户端数量。
2. **画的数和标的名不符**：Y 轴名称写「用户数」、图例写「安装人数」，但画的是 `installCount`，其值是**桶内各能力项安装次数的加总（1032）**，既不是人数也不是客户端数。
3. **分母没意义**：`installCount` 把不同能力项的安装次数直接相加，无法对应任何业务含义。

**按正确语义（按客户端分桶）重算同一份数据**：

| 区间      | 客户端数量 |
| ------- | ----- |
| 0-5 个   | 1     |
| 6-10 个  | 0     |
| 11-15 个 | 11    |
| 16-20 个 | 0     |
| 21-25 个 | 0     |
| 26个以上   | 0     |

（共 12 个客户端，11 台装了 11~15 个插件，1 台只装了 1 个）

**产品需确认**：这张图到底想看什么？

- 想看「客户端装了多少个插件的分布」→ 需要改分桶主体
- 想看「插件被安装了多少次」→ 那区间文案和 Y 轴名称都要改

---


### 4.10 明细列表

| 项        | 内容                           |
| -------- | ---------------------------- |
| **页面位置** | 点「查看详情」进入的明细页左侧列表            |
| **业务定义** | 目录中每个能力项在统计窗口内的调用量、用户数、安装成功率 |
| **默认排序** | 安装成功率降序（`useRatio DESC, i.id ASC`） |
| **可选排序** | 调用次数 `invokeCount` / 使用用户 `userCount` / 安装成功率 `useRatio` / 调用成功率 `invokeSuccessRatio` / 名称 `name`，每项均可切换升序 `asc` / 降序 `desc` |

> **排序实现与性能**：`sortBy` 先经 Service 白名单（`DETAIL_SORT_COLUMNS`），非法或未传一律回退 `useRatio`；Mapper 用固定 `<when>` 分支生成 `ORDER BY`，列名不拼接用户输入，避免 SQL 注入。`sortDir` 只认 `asc`（忽略大小写），其余一律 `desc`。所有可排序列都是聚合后的目录行（行数 = 启用中的能力项数），排序发生在这份小结果集上，不会额外扫描日志表、也不影响时间列的范围索引；次级 `i.id ASC` 必须保留，否则大量并列时翻页会串行。

> **为什么默认按安装成功率**：明细从目录全量 LEFT JOIN，窗口内无安装记录的能力项也列出来，且 `useRatio` 统一补 `0.0`（表示「窗口内没有安装记录」，**不是「未安装」状态**，也不区分「没装过」与「装了全失败」）。若默认按调用量排序，在调用日志为空时所有行调用量并列为 0，次级按目录 id 升序会让未安装项占满首屏，真正装过的少数项被挤到末页，看起来像「一个都没安装」。顶部指标卡是整体口径（只统计有安装事件的行），与明细单能力项口径不是平均关系。

**计算公式**

```sql
SELECT i.cap_code, i.cap_name,
       COALESCE(inv.cnt, 0)   AS invokeCount,      -- 调用次数
       COALESCE(inv.users, 0) AS userCount,        -- 使用用户数
       CASE WHEN ins.cnt > 0
            THEN ROUND(COALESCE(ins.success_cnt,0) * 100.0 / NULLIF(ins.cnt,0), 1)
            ELSE 0 END        AS useRatio          -- 安装成功率
FROM tbl_plugin_info i
LEFT JOIN (... 按 cap_code 聚合的调用子查询 ...) inv ON inv.cap_code = i.cap_code
LEFT JOIN (... 按 cap_code 聚合的安装子查询 ...) ins ON ins.cap_code = i.cap_code
WHERE i.cap_enabled = 1
ORDER BY useRatio DESC, i.id ASC                  -- 默认；实际列/方向由白名单分支生成；次级排序必须有，否则翻页会串行
LIMIT #{offset}, #{size};
```

**取数**：三张表联查，字段同 4.3 / 4.4 / 4.5

**计算样例**（近 30 天，显式切换为「按调用次数」排序时前 5 行）

| 能力编码          | 名称   | 调用量 | 使用用户数 | 安装成功率 |
| ------------- | ---- | --- | ----- | ----- |
| cap-plugin-01 | 安全扫描 | 190 | 55    | 95.6  |
| cap-plugin-02 | 文件加密 | 190 | 55    | 95.6  |
| cap-plugin-03 | 屏幕水印 | 190 | 55    | 95.6  |
| cap-plugin-04 | 远程协助 | 190 | 55    | 95.6  |
| cap-plugin-05 | 打印管控 | 190 | 55    | 95.6  |

成功率推算：每个插件窗口内安装 90 次，其中成功 86 次 → 86 ÷ 90 × 100 = 95.555 → **95.6**

**分页说明**：翻页总条数 = 目录里启用中的能力项数（12），**不受时间窗口影响**。时间窗口只改变每一行的聚合数值，不增删行。

---

### 4.11 单条详情

| 项        | 内容              |
| -------- | --------------- |
| **页面位置** | 明细页右侧，点击某一项后展示  |
| **业务定义** | 单个能力项的档案 + 每日趋势 |

**计算样例**（安全扫描，近 30 天）

| 字段     | 值                   | 来源                                              |
| ------ | ------------------- | ----------------------------------------------- |
| 调用量    | 190                 | 同 4.3，按 cap_code 过滤                             |
| 使用用户数  | 55                  | 同 4.5，按 cap_code 过滤                             |
| 安装成功率  | 95.6                | 同 4.4，按 cap_code 过滤                             |
| 最近活跃时间 | 2026-09-05 00:18:16 | `GREATEST(MAX(invoke_time), MAX(install_time))` |

**每日趋势**（截取 3 天）

| 日期         | 安装次数 | 调用次数 | 使用用户数 |
| ---------- | ---- | ---- | ----- |
| 2026-09-03 | 3    | 7    | 7     |
| 2026-09-04 | 3    | 6    | 6     |
| 2026-09-05 | 3    | 7    | 7     |

⚠️ **问题 10**：若某能力项在所选窗口内**完全没有事件**，`GREATEST` 两个分支都取到兜底值，会显示 **1970-01-01 00:00:00**，而不是"近期无活跃"。

---

## 五、待产品拍板的问题清单

按严重程度排序：

| #  | 问题                    | 影响                         | 建议                                  |
| -- | --------------------- | -------------------------- | ----------------------------------- |
| 1  | **「插件数量」主值与环比不同源**    | 大数字与下方涨跌完全对不上，选 30/90 天更明显 | 二选一：主值改成"活跃能力项数"，或环比改用"目录新增数"       |
| 2  | **「本地安装分布」分桶主体错误**    | Y 轴标"用户数"却画安装次数，数值无业务含义    | 明确想看"客户端装了几个"还是"插件被装了几次"，再改 SQL 和文案 |
| 3  | **趋势图日期不补零**          | 数据断更时图表点位凭空缺失，误判为故障        | 生成日期维度左连接补 0                        |
| 4  | 安装次数含失败、调用次数不含失败      | 两个卡片口径不对称，无法横向比较           | 统一为"只算成功"或"都算全部"                    |
| 5  | 上期为 0 时环比显示 0.0%      | 从 0 涨到 50 次会显示"持平"，且箭头朝上   | 上期为 0、本期 >0 时显示"新增"或 100%           |
| 6  | TOP10 未过滤已下架能力项       | 已禁用的插件仍上榜                  | 补 `cap_enabled = 1`                 |
| 7  | 成功率环比是增长率而非百分点差       | 94.2% → 95.6% 显示 +1.5%，易误读 | 改为显示"+1.4 个百分点"                     |
| 8  | 文案恒写"较上周"             | 选 90 天也显示"上周"              | 文案跟随所选周期动态变化                        |
| 9  | 无事件时最近活跃显示 1970-01-01 | 展示异常                       | 无数据时返回 null，前端显示"暂无"                |
| 10 | 客户端快照表未参与分析           | 无法回答"当前有多少人在用"             | 如需要，新增"当前在用客户端数"指标                  |

---

## 附录 A：如何自己复算

```bash
# 进入数据库

# 例：复算近 30 天安装次数与成功率
SELECT COUNT(*)                              AS 安装次数,
       SUM(install_status = 1)               AS 成功安装,
       ROUND(SUM(install_status = 1) * 100.0 / COUNT(*), 1) AS 成功率
FROM tbl_plugin_install_log
WHERE ins_op = 1
  AND DATE(install_time) BETWEEN '2026-08-07' AND '2026-09-05';
```

把日期换成想验证的窗口即可。注意 `PLUGIN` / `SKILL` 要换成对应的表名。

## 附录 B：代码位置索引

| 内容       | 路径                                                                                                  |
| -------- | --------------------------------------------------------------------------------------------------- |
| 指标计算逻辑   | `dsh-manager-backend/src/main/java/com/dsh/manager/service/capability/CapabilityService.java`       |
| 全部取数 SQL | `dsh-manager-backend/src/main/resources/mapper/CapabilityMapper.xml`                                |
| 接口定义     | `dsh-manager-backend/src/main/java/com/dsh/manager/controller/capability/CapabilityController.java` |
| 分析页      | `dsh-manager-frontend/src/views/CapabilityAnalysis.vue`                                             |
| 明细页      | `dsh-manager-frontend/src/views/CapabilityDetail.vue`                                               |
| 建表脚本     | `dsh-manager-backend/external_docs/sql/20260903/tables.sql`                                         |
| 种子数据     | `dsh-manager-backend/src/main/resources/db/V10__init_capability_sample.sql`                         |
