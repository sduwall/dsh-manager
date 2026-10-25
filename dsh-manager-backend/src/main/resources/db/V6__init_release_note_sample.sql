-- =====================================================================
-- V6: 版本说明初始化样例（v0.3.10）
-- 说明：
--   1) 仅用于开发/联调环境快速看到"版本情况"效果，内容为占位样例；
--      拿到真实 v0.3.10 更新说明后，执行 UPDATE 覆盖 content_md 即可
--      （或生产环境直接不执行本脚本）。
--   2) Markdown 分节约定：## 新增功能 / ## 修复 / ## 其他变动。
--   3) 幂等：按 version 判重，重复执行不会产生多条。
-- =====================================================================

INSERT INTO tbl_release_note
    (dsh_version, dsh_title, release_date, dsh_content_md, dsh_status, publish_time, is_enabled, create_by, update_by, create_time, update_time)
SELECT
    '0.3.10',
    '设置模块与稳定性更新',
    '2026-09-01',
    CONCAT(
        '## 新增功能\n',
        '- 新增【设置】模块，支持提交意见反馈（5 档星级评分 + 建议描述）\n',
        '- 新增【版本情况】模块，按版本展示更新内容，区分新增功能、修复、其他变动\n',
        '- 版本内容支持 Markdown 编写，前端与客户端均渲染为格式化内容\n',
        '\n',
        '## 修复\n',
        '- 修复会话列表在租户筛选下分页跳页后条件丢失的问题\n',
        '- 修复心跳超时兜底偶发把已关闭会话误置为 TIMEOUT 的问题\n',
        '- 修复模型管理编辑生效时间区间后列表未及时刷新的问题\n',
        '\n',
        '## 其他变动\n',
        '- 在线监控默认轮询间隔调整为 30 秒，支持手动暂停\n',
        '- 版本分布统计图例交互优化，支持点击图例隐藏对应版本\n'
    ),
    'PUBLISHED',
    '2026-09-01 18:00:00',
    1,
    'system',
    'system',
    NOW(),
    NOW()
WHERE NOT EXISTS (SELECT 1 FROM (SELECT dsh_version FROM tbl_release_note WHERE dsh_version = '0.3.10') t);
