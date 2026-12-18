# dsh-manager-frontend

客户端管控端 **Web 管控台**：实时在线监控、会话明细、版本分布统计、异常追踪、模型管理五大页面，与后端查询接口联调，鉴权统一注入。

本 README 覆盖前端完整说明（环境、页面、联调）；接口契约与模型管理接入文档见本模块 [`requirements/`](requirements/)。

## 技术栈

| 类别 | 选型 |
| --- | --- |
| 框架 | Vue 3.4（`<script setup lang="ts">`） |
| 语言 | TypeScript（严格模式） |
| UI | Element Plus 2（按需引入）+ ECharts 5（版本统计图表） |
| 状态/路由 | Pinia、Vue Router 4 |
| 构建 | Vite 5（别名 `@`、`/api` 代理） |
| 测试 | Vitest + @vue/test-utils |

## 快速开始

包管理器统一使用 **pnpm 11+**（仓库仅提交 `pnpm-lock.yaml`，不要使用 npm / yarn）。后端服务需先启动（默认 `http://localhost:8080`）。

```bash
pnpm install     # 安装依赖（国内网络如需镜像，自行配置本机全局 ~/.npmrc，仓库不内置镜像源）
pnpm dev         # 开发服务器 http://localhost:5173，/api 代理到 http://localhost:8080
pnpm build       # 类型检查（vue-tsc）+ 构建
pnpm test        # Vitest 组件测试
```

## 登录（OIDC 单点登录）

打开 `http://localhost:5173`，页面会自动跳转到 IdP（`dsh-oidc-sso`，默认 `http://127.0.0.1:9000`）完成标准 OIDC PKCE 授权码登录，回调后换取 access_token 并持久化，后续请求自动注入 `Authorization: Bearer <token>`；token 过期时自动刷新一次并重试，接口返回 40101 则跳回登录页。

- 相关配置见 `.env.example`（`VITE_OIDC_ISSUER` / `VITE_OIDC_CLIENT_ID` 等，**不含任何凭据**）。
- 初始 admin 账号由 IdP 首次启动时创建，口令通过 `DSH_OIDC_BOOTSTRAP_PASSWORD` 环境变量注入，见根目录 README「本地配置与凭据」。
- 替换成 Keycloak / dex 等兼容 IdP 只需改 issuer / client_id，业务代码零改动。

## 页面与路由

| 页面 | 路由 | 说明 |
| --- | --- | --- |
| 实时在线监控 | `/online` | 在线概览卡片 + 会话列表（状态下拉：在线/已关闭/超时/全部；支持客户端ID、API Key、用户、部门、租户、版本、IP 筛选；30s 轮询可暂停） |
| 会话明细 | `/session/:clientId/:loginTime` | 会话基本信息卡 + 上报时序（LOGIN→HEARTBEAT…→CLOSE/TIMEOUT），异常信息弹窗 |
| 版本分布统计 | `/stats/version` | ECharts 饼图/柱状图 + 版本明细表（时间范围/租户/状态筛选） |
| 异常追踪 | `/exceptions` | 异常会话列表（TIMEOUT 或异常信息非空，空串不算异常），点击跳转明细 |
| 模型管理 | `/models` | 模型列表（displayModelId/realModelId 模糊筛选）+ 新增/编辑/删除 |
| 登录 | `/login` | 独立布局（无侧边栏），用户名密码登录 |

- 会话明细从在线/会话列表**点击行进入**（非独立菜单）
- 侧边栏 + 顶栏（含退出登录）由 `MainLayout` 承载，登录页独立布局

## 目录结构

```
src/
├── api/            # Axios 封装：baseURL /api、鉴权头注入、错误码拦截、40101 跳登录
│   ├── request.ts  # Axios 实例与拦截器
│   ├── auth.ts     # 登录接口
│   ├── session.ts  # 在线监控、会话明细、异常列表
│   ├── stats.ts    # 版本分布统计
│   └── model.ts    # 模型管理
├── layouts/        # MainLayout 主布局（侧边栏/顶栏/退出登录）
├── views/          # 登录页 + 五大页面
├── components/     # StatusTag/IpTag/TimerangePicker 等通用组件
├── composables/    # usePagination / usePolling / useTimerange
├── stores/         # Pinia 鉴权态（token 持久化 localStorage）
├── types/          # 与后端 DTO 对齐的 TS 类型
├── utils/          # 时间格式化（Asia/Shanghai）、错误码映射
└── __tests__/      # Vitest 组件测试
```

## 联调说明

- 开发期 Vite 代理 `/api → http://localhost:8080`（见 `vite.config.ts`），无跨域；生产由 Nginx 反代统一域名
- 分页参数 `page`（默认 1）/`size`（默认 20，上限 100）；模型列表可传 `paged=false` 取全量（服务端硬上限 500 条）
- 时间字段响应统一为 `yyyy-MM-dd HH:mm:ss`（Asia/Shanghai），请求时 `2026-08-20 09:00:00` 与 ISO 写法均可
- 前端 TS 类型与后端接口契约手工对齐（`src/types/api.ts`）

## 文档

- [查询/统计接口契约](requirements/20260820_api.md)（与后端模块内同名文档保持一致，后端为契约提供方）
- [模型管理前端接入文档](requirements/20260824_frontend_model_guide.md)（接口清单、字段语义、错误码、实测联调数据）
- [用户反馈 + 发版轨迹前端规范](requirements/20260901_settings_feedback_release.md)（信息架构、交互、视觉；接口契约见后端模块内同名文档）
- [能力分析需求](requirements/20260901_capability_analysis.md)
