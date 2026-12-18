<!-- 请尽量填写完整；不适用的项可删除。PR 标题建议遵循 Conventional Commits，如 feat(notice): xxx -->

## 变更说明

<!-- 简述做了什么、为什么这样做；涉及接口/表结构变化时请明确指出 -->

## 关联 Issue

Closes #

## 变更类型

- [ ] `feat` 新功能
- [ ] `fix` 缺陷修复
- [ ] `refactor` 重构（不改变外部行为）
- [ ] `docs` 文档
- [ ] `test` 测试
- [ ] `chore` / `build` / `ci` 工程化

## 测试情况

- [ ] 后端单元测试通过：`mvn -B test`
- [ ] 前端构建与类型检查通过：`pnpm run build`
- [ ] 前端单元测试通过：`pnpm test`
- [ ] 如涉及集成测试：`mvn -Pit test`（使用独立 `testdb_it`，不碰开发库）
- [ ] 手动验证步骤：

## 数据库迁移

- [ ] 新增/修改 Flyway 脚本（`src/main/resources/db/V*.sql`），且可重复执行（幂等）
- [ ] 同步更新 `external_docs/sql/` 下的手工脚本与 `all_tables.sql`（如适用）
- [ ] 已说明升级顺序、回滚方案与对旧版本客户端的兼容性

## 配置与凭据

- [ ] 未提交任何真实密码、密钥、`.env` 或证书
- [ ] 新增配置项已写入 `.env.example` / `application*.yml` 与文档
- [ ] 破坏性变更、默认值变化或需要手动执行的操作已在 PR 与 CHANGELOG 说明

## 兼容性与发布

- [ ] 对外 HTTP 接口保持向后兼容（或已明确标注不兼容变更与迁移方式）
- [ ] 需要桌面端 / 插件 / OIDC 同步发布的部分已标注
- [ ] 已更新 README、DEPENDENCIES、CHANGELOG 等相关文档

## 自检清单

- [ ] 代码遵循现有分层（controller / service / mapper）与命名约定
- [ ] 新增业务逻辑附带单元测试
- [ ] 权限校验通过 `AccessGuard` / 现有授权机制，未遗漏写接口
- [ ] 日志不打印密码、令牌、手机号等敏感信息
