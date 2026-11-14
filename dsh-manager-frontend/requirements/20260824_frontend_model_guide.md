# 模型管理 - 前端接入文档
> **归档说明**：本文为历史版本设计/测试文档，描述的是已下线的「静态共享 Token + 管控台密码登录」鉴权。
> 自 OIDC 单点登录接入后，凭据一律由环境变量注入（见根目录 README「本地配置与凭据」），
> 文中 token / 口令字面量均已替换为占位符，请勿当作可用凭据。


| 项目 | 内容 |
| --- | --- |
| 文档编号 | FE-MODEL-20260824 |
| 创建日期 | 2026-08-24 |
| 关联契约 | API-20260820（见 `20260820_api.md`） |
| 后端实现 | `ModelController` / `ModelService` |
| 前端实现 | `src/api/model.ts`、`src/views/ModelManage.vue` |
| 状态 | 已联调验证 |

> 本文所有请求/响应示例均为本地实测结果（后端 `local` profile + MySQL 8.0.46），非手工编写。

## 1. 通用约定

沿用 [`20260820_api.md`](./20260820_api.md) 第 1 节，此处仅列模型模块相关差异：

| 项 | 约定 |
| --- | --- |
| Base URL | `/api/v1`（前端 Axios `baseURL: '/api'`，开发期 Vite 代理 `/api` → `http://localhost:8080`） |
| 请求方法 | **全部为 POST**，操作类型体现在 URL 路径上（`list`/`detail`/`create`/`update`/`delete`） |
| 鉴权 | 请求头 `Authorization: Bearer <token>`，由请求拦截器自动注入；缺失返回 40101 |
| 内容类型 | `application/json;charset=UTF-8` |
| 时间格式 | 出参统一 `yyyy-MM-dd HH:mm:ss`（`Asia/Shanghai`）；入参额外兼容 ISO `yyyy-MM-ddTHH:mm:ss` |

**为何统一 POST**：模型接口挂在 `/api/v1/client/` 前缀下以复用 `AuthFilter` 的静态 Token 鉴权，同时避免部分网关对 PUT/DELETE 的限制。因此前端 `request.ts` 只保留 `get`/`post` 两个方法。

## 2. TS 类型定义

定义于 `src/types/api.ts` 与 `src/api/model.ts`：

```ts
/** 生效时间区间入参：整数小时，左闭右开（startHour 0~23，endHour 1~24） */
export interface EffectivePeriod {
  startHour: number
  endHour: number
}

/** 生效时间区间出参：字段名同入参，取值为带分钟的字符串，如 '1:00' */
export interface EffectivePeriodView {
  startHour: string
  endHour: string
}

export interface ModelInfo {
  id: number
  displayModelId: string
  realModelId: string
  /** 模型类型，如 文本、多模态 */
  modelType?: string
  /** 空数组/未返回表示全天生效 */
  effectivePeriods?: EffectivePeriodView[]
  remark?: string
  createBy?: string
  updateBy?: string
  createTime?: string
  updateTime?: string
}

/** 列表查询参数 */
export interface ModelQueryParams {
  page?: number
  size?: number
  displayModelId?: string
  realModelId?: string
  /** 模型类型，模糊匹配 */
  modelType?: string
  /** 是否分页，默认 true；false 时忽略 page/size 返回全量（服务端上限 500 条） */
  paged?: boolean
}

/** 新增/编辑请求体（createBy/updateBy 由服务端写入，前端不传） */
export interface ModelSavePayload {
  displayModelId: string
  realModelId: string
  modelType?: string
  effectivePeriods?: EffectivePeriod[]
  remark?: string
}
```

### 2.1 关键语义（易踩坑）

1. **`effectivePeriods` 为空数组表示「全天生效」**，不是「不生效」。DB 中存 `NULL`，接口返回 `[]`。判空时不要跳过该模型。
2. **区间为左闭右开小时**：入参 `{startHour: 9, endHour: 18}` 表示每天 09:00~**17:59** 生效，18 点起不生效。`endHour` 可取 24，表示生效至当天 23:59。
3. **入参是整数、出参是带分钟的字符串**：请求传 `{"startHour": 1, "endHour": 4}`，响应返回 `{"startHour": "1:00", "endHour": "4:00"}`（不补前导零）。回填编辑表单时需把 `"1:00"` 解析成 `1`。
4. 存储格式为逗号分隔字符串（如 `1-4,10-15`），编解码在服务端完成，前端只处理结构化数组。
5. 服务端按 `startHour` 升序归一化后存储，前端传入顺序不影响结果；相邻区间（`prev.endHour == cur.startHour`）不算重叠。
6. **`modelType` 为自由文本**（≤32 字符），服务端不校验取值，如 `文本`、`多模态`。

## 3. 接口清单

### 3.1 模型列表

`POST /api/v1/client/model/list`

分页查询，仅返回未删除（`is_enabled=1`）记录，按 `id` 倒序。

| 参数 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| page | int | 否 | 页码，从 1 起，默认 1 |
| size | int | 否 | 每页条数，默认 20，上限 100（超限返回 40001） |
| displayModelId | string | 否 | 显示模型 ID，**模糊**匹配 |
| realModelId | string | 否 | 真实模型 ID，**模糊**匹配 |
| modelType | string | 否 | 模型类型（如 文本/多模态），**模糊**匹配 |
| paged | boolean | 否 | 默认 true；传 `false` 时忽略 `page`/`size` 返回全量 |

请求体可为 `{}`（全部走默认值）。

**不分页用法**：下拉选择、客户端本地缓存全量映射等场景传 `{"paged": false}`，服务端一次返回全部启用模型，**硬上限 500 条**（超出被截断并在服务端打 WARN，此时应改用分页）。响应结构不变：`total` = 实际返回条数，`page` 固定为 1，`size` 与 `total` 相同，因此调用方无需为不分页写第二套解析逻辑。

分页请求示例：

```bash
curl -X POST http://127.0.0.1:8080/api/v1/client/model/list \
  -H 'Authorization: Bearer <OIDC_ACCESS_TOKEN>' \
  -H 'Content-Type: application/json' \
  -d '{"page":1,"size":20,"displayModelId":"gpt"}'
```

不分页请求示例：

```bash
curl -X POST http://127.0.0.1:8080/api/v1/client/model/list \
  -H 'Authorization: Bearer <OIDC_ACCESS_TOKEN>' \
  -H 'Content-Type: application/json' \
  -d '{"paged":false}'
```

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "list": [
      {
        "id": 2,
        "displayModelId": "gpt-4o-mini",
        "realModelId": "azure-gpt-4o-mini-2024-07-18",
        "modelType": "多模态",
        "effectivePeriods": [
          { "startHour": "0:00", "endHour": "8:00" },
          { "startHour": "22:00", "endHour": "24:00" }
        ],
        "remark": "低峰时段走小模型降本",
        "createBy": "admin",
        "updateBy": "admin",
        "createTime": "2026-08-24 21:41:12",
        "updateTime": "2026-08-24 21:41:12"
      },
      {
        "id": 1,
        "displayModelId": "gpt-4o",
        "realModelId": "azure-gpt-4o-2024-08-06",
        "modelType": "文本",
        "effectivePeriods": [],
        "remark": "旗舰模型，全天生效",
        "createBy": "admin",
        "updateBy": "admin",
        "createTime": "2026-08-24 21:41:12",
        "updateTime": "2026-08-24 21:41:12"
      }
    ],
    "total": 2,
    "page": 1,
    "size": 20
  }
}
```

### 3.2 模型详情

`POST /api/v1/client/model/detail/{id}`

无请求体。已逻辑删除的记录同样返回 40402。

```bash
curl -X POST http://127.0.0.1:8080/api/v1/client/model/detail/4 \
  -H 'Authorization: Bearer <OIDC_ACCESS_TOKEN>'
```

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "id": 4,
    "displayModelId": "deepseek-v3",
    "realModelId": "volc-deepseek-v3-250324",
    "modelType": "文本",
    "effectivePeriods": [
      { "startHour": "1:00", "endHour": "4:00" },
      { "startHour": "10:00", "endHour": "15:00" }
    ],
    "remark": "跨多区间示例（1:00~3:59 与 10:00~14:59 生效）",
    "createBy": "admin",
    "updateBy": "admin",
    "createTime": "2026-08-24 21:41:12",
    "updateTime": "2026-08-24 21:41:12"
  }
}
```

### 3.3 新增模型

`POST /api/v1/client/model/create`

| 参数 | 类型 | 必填 | 校验 |
| --- | --- | --- | --- |
| displayModelId | string | 是 | 非空，≤128 字符，未删除范围内唯一 |
| realModelId | string | 是 | 非空，≤128 字符 |
| modelType | string | 否 | 自由文本，≤32 字符（如 `文本`、`多模态`） |
| effectivePeriods | array | 否 | 整数小时、左闭右开：`startHour` 0~23、`endHour` 1~24，须 `startHour < endHour`，区间不可重叠；空/不传表示全天 |
| remark | string | 否 | ≤512 字符 |

```bash
curl -X POST http://127.0.0.1:8080/api/v1/client/model/create \
  -H 'Authorization: Bearer <OIDC_ACCESS_TOKEN>' \
  -H 'Content-Type: application/json' \
  -d '{
    "displayModelId": "qwen-plus",
    "realModelId": "ali-qwen-plus-2025-01-25",
    "modelType": "文本",
    "effectivePeriods": [{"startHour": 9, "endHour": 18}],
    "remark": "工作时段生效（9:00~17:59）"
  }'
```

成功返回创建后的完整对象（含 `id`、`createTime`）。

### 3.4 编辑模型

`POST /api/v1/client/model/update/{id}`

请求体同新增。`effectivePeriods` 为**全量覆盖**语义：传 `[]` 或不传即改为全天生效，不是「保持不变」。

```bash
curl -X POST http://127.0.0.1:8080/api/v1/client/model/update/5 \
  -H 'Authorization: Bearer <OIDC_ACCESS_TOKEN>' \
  -H 'Content-Type: application/json' \
  -d '{
    "displayModelId": "qwen-max",
    "realModelId": "ali-qwen-max-2025-01-25",
    "modelType": "多模态",
    "effectivePeriods": [{"startHour": 20, "endHour": 24}],
    "remark": "夜间兜底（20:00~23:59）"
  }'
```

### 3.5 删除模型

`POST /api/v1/client/model/delete/{id}`

无请求体。**逻辑删除**（置 `is_enabled=0`），记录保留。

```bash
curl -X POST http://127.0.0.1:8080/api/v1/client/model/delete/6 \
  -H 'Authorization: Bearer <OIDC_ACCESS_TOKEN>'
```

```json
{ "code": 0, "message": "success", "data": null }
```

删除后该 `displayModelId` **可被再次使用**（唯一约束只作用于未删除范围），已实测验证。

## 4. 前端调用方式

`src/api/model.ts` 已封装，响应拦截器在 `code===0` 时直接返回 `data`，业务代码无需处理外层包装：

```ts
import { listModels, createModel, updateModel, deleteModel } from '@/api/model'

// 列表
const result = await listModels({ page: 1, size: 20, displayModelId: 'gpt' })
console.log(result.total, result.list)

// 新增
await createModel({
  displayModelId: 'qwen-plus',
  realModelId: 'ali-qwen-plus-2025-01-25',
  modelType: '文本',
  effectivePeriods: [{ startHour: 9, endHour: 18 }],
  remark: '工作时段生效（9:00~17:59）',
})

// 编辑（effectivePeriods 全量覆盖）
await updateModel(5, {
  displayModelId: 'qwen-max',
  realModelId: 'ali-qwen-max-2025-01-25',
  modelType: '多模态',
  effectivePeriods: [],   // 改为全天生效
})

// 逻辑删除
await deleteModel(6)
```

错误处理已在 `request.ts` 拦截器统一完成：非 0 错误码会 `ElMessage.error` 提示并 reject，40101 自动清 token 跳登录页。业务侧只需在需要时 `try/catch` 控制 loading 状态。

## 5. 错误码

| code | 触发场景 | 实测返回 message |
| --- | --- | --- |
| 0 | 成功 | `success` |
| 40001 | 显示模型 ID 重复 | `显示模型ID 已存在: gpt-4o` |
| 40001 | 必填缺失 | `displayModelId 不能为空` |
| 40001 | 小时越界 | `生效时间区间的结束小时必须在 1~24 之间，当前: 0-25` |
| 40001 | 起止大小非法 | `生效时间区间的起始小时必须小于结束小时，当前: 5-5` |
| 40001 | 区间重叠 | `生效时间区间存在重叠: 1-5 与 4-9` |
| 40001 | 分页超限 | `size 必须在 1~100 之间` |
| 40101 | 未携带/无效 Token | `缺失请求头 Authorization: Bearer <token>` |
| 40402 | 模型不存在或已逻辑删除 | `模型不存在或已删除: id=6` |
| 50001 | DB 异常等 | `服务内部错误` |

前端错误码映射见 `src/utils/errorCode.ts`（40402 → 「模型不存在」）。后端返回的 `message` 优先展示，比通用映射更具体。

## 6. 联调准备

### 6.1 启动

```bash
# 后端（端口 8080，profile=local）
cd dsh-manager-backend && mvn spring-boot:run

# 前端（端口 5173，/api 代理至 8080）
cd dsh-manager-frontend && npm run dev
```

登录账号 `admin / <DSH_OIDC_BOOTSTRAP_PASSWORD>`，Token 为 `<OIDC_ACCESS_TOKEN>`（见 `application-local.yml` 的 `security.auth`）。

### 6.2 测试数据

`tbl_model_info` 已灌入 6 条（第 6 条 `is_enabled=0` 用于验证逻辑删除过滤）：

| id | displayModelId | realModelId | modelType | 生效区间（存储值） | 状态 |
| --- | --- | --- | --- | --- | --- |
| 1 | gpt-4o | azure-gpt-4o-2024-08-06 | 空 | 全天 | 启用 |
| 2 | gpt-4o-mini | azure-gpt-4o-mini-2024-07-18 | 空 | 0-8,22-23 | 启用 |
| 3 | claude-3-7-sonnet | aws-claude-3-7-sonnet-v1 | 空 | 9-18 | 启用 |
| 4 | deepseek-v3 | volc-deepseek-v3-250324 | 空 | 1-4,10-15 | 启用 |
| 5 | qwen-max | ali-qwen-max-2025-01-25 | 空 | 20-23 | 启用 |
| 6 | gpt-3-5-turbo | azure-gpt-35-turbo-0125 | 空 | 全天 | 已删除 |

`model_type` 为本次新增列，存量测试数据为 `NULL`（列表/详情返回 `modelType: null`）。存储值仍是整数区间字符串，接口出参会转成带分钟的字符串并按**左闭右开**解释（如 `1-4` → `{"startHour":"1:00","endHour":"4:00"}`，实际生效 1:00~3:59）。

用 `docker exec` 灌数据时**必须加 `--default-character-set=utf8mb4`**，否则容器内客户端默认 `character_set_client=latin1`，中文会被双重编码存成乱码：

```bash
docker exec -i mysql8 mysql --default-character-set=utf8mb4 -uroot -p"$DSH_DB_PASSWORD" testdb < data.sql
```
