# dsh-manager-frontend

客户端管控端 **Web 管控台**：实时在线监控、会话明细、版本分布统计、异常追踪四大页面，与后端查询接口联调，鉴权统一注入。

> 完整项目说明与接口契约见[项目根 README](../README.md) 与 [`requirements/`](../requirements/)。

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

```bash
npm install      # 镜像源已配置于 .npmrc（清华 TUNA）
npm run dev      # 开发服务器 http://localhost:5173，/api 代理到 http://localhost:8080
npm run build    # 类型检查 + 构建
npm run test     # Vitest 组件测试
```

## 登录

打开 `http://localhost:5173`，使用账号 **admin / Admin2026**（后端 `security.auth.username/password`）登录。登录成功后自动注入 `Authorization: Bearer <token>` 调用查询接口；40101 自动跳转登录页。

## 页面与路由

| 页面 | 路由 | 说明 |
| --- | --- | --- |
| 实时在线监控 | `/online` | 在线概览卡片 + 会话列表（状态下拉：在线/已关闭/超时/全部；多维筛选；30s 轮询可暂停） |
| 会话明细 | `/session/:clientId/:loginTime` | 会话基本信息卡 + 上报时序（LOGIN→HEARTBEAT…→CLOSE/TIMEOUT），异常信息弹窗 |
| 版本分布统计 | `/stats/version` | ECharts 饼图/柱状图 + 版本明细表（时间范围/租户/状态筛选） |
| 异常追踪 | `/exceptions` | 异常会话列表（TIMEOUT 或异常信息非空），点击跳转明细 |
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
│   └── stats.ts    # 版本分布统计
├── layouts/        # MainLayout 主布局（侧边栏/顶栏/退出登录）
├── views/          # 登录页 + 四大页面
├── components/     # StatusTag/IpTag/TimerangePicker 等通用组件
├── composables/    # usePagination / usePolling / useTimerange
├── stores/         # Pinia 鉴权态（token 持久化 localStorage）
├── types/          # 与后端 DTO 对齐的 TS 类型
├── utils/          # 时间格式化（Asia/Shanghai）、错误码映射
└── __tests__/      # Vitest 组件测试
```

## 联调说明

- 开发期 Vite 代理 `/api → http://localhost:8080`（见 `vite.config.ts`），无跨域；生产由 Nginx 反代统一域名
- 前端 TS 类型与后端接口契约手工对齐（`src/types/api.ts`），契约见 [`requirements/20260820_api.md`](../requirements/20260820_api.md)
- 模型管理模块前端接入说明（接口清单、字段语义、错误码、联调数据）见 [`requirements/20260824_frontend_model_guide.md`](../requirements/20260824_frontend_model_guide.md)
