-- =====================================================================
-- 插件 / 技能分析 · 示例种子数据（v10，分表）
-- 24 个能力（12 插件入 tbl_plugin_info + 12 技能入 tbl_skill_info），
-- 并向 4 张事件日志表分别生成近 120 天安装/调用事件（cap_version 快照）。
-- 安装成功率约 95%、调用成功率约 97%，以保证 useRatio / 环比有合理数值。
-- 注意：MySQL 5.7.28 不支持 CTE（WITH ... AS），日期序列改用派生表生成。
-- 租户字段：各事件日志表物理列名为 tenant_id（语义即 tenant_id），种子数据写入 t_001 / t_002 等真实租户值。
-- =====================================================================

-- 1) 插件原信息
INSERT INTO tbl_plugin_info (cap_code, cap_name, cap_version, cap_description) VALUES
('cap-plugin-01','安全扫描',   '2.3.1','终端安全漏洞与基线扫描'),
('cap-plugin-02','文件加密',   '1.8.0','敏感文件透明加密与权限管控'),
('cap-plugin-03','屏幕水印',   '3.0.2','屏幕动态水印防截屏泄露'),
('cap-plugin-04','远程协助',   '2.1.5','远程桌面协助与审计'),
('cap-plugin-05','打印管控',   '1.4.0','打印行为管控与水印'),
('cap-plugin-06','外设管控',   '2.0.1','U 盘等外设接入管控'),
('cap-plugin-07','流量审计',   '1.6.3','网络流量审计与告警'),
('cap-plugin-08','病毒查杀',   '4.2.0','实时病毒查杀引擎'),
('cap-plugin-09','漏洞修复',   '2.5.4','系统漏洞检测与修复'),
('cap-plugin-10','合规基线',   '1.2.2','等保合规基线核查'),
('cap-plugin-11','数据防泄',   '3.1.0','DLP 数据防泄露'),
('cap-plugin-12','终端防火墙', '2.2.1','主机级防火墙策略');

-- 2) 技能原信息
INSERT INTO tbl_skill_info (cap_code, cap_name, cap_version, cap_description) VALUES
('cap-skill-01','智能问答', '1.0.0','基于知识库的智能问答'),
('cap-skill-02','文档总结', '1.0.0','长文档自动摘要'),
('cap-skill-03','代码生成', '1.0.0','辅助代码生成与补全'),
('cap-skill-04','语音转写', '1.0.0','语音实时转写文字'),
('cap-skill-05','图片识别', '1.0.0','图像内容识别理解'),
('cap-skill-06','翻译助手', '1.0.0','多语种文本翻译'),
('cap-skill-07','会议纪要', '1.0.0','会议语音转纪要'),
('cap-skill-08','知识检索', '1.0.0','企业知识库检索'),
('cap-skill-09','流程审批', '1.0.0','审批流程自动化'),
('cap-skill-10','报表生成', '1.0.0','数据报表自动生成'),
('cap-skill-11','邮件草拟', '1.0.0','邮件智能草拟'),
('cap-skill-12','日程安排', '1.0.0','智能日程编排');

-- 3) 插件安装事件日志（近 120 天，每能力约 2-3 条/天）
-- 5.7 兼容：日期序列由数字辅助派生表生成（0..119 天）
INSERT INTO tbl_plugin_install_log
  (cap_code, cap_version, tenant_id, user_id, user_name, client_id, client_ip, ins_op, install_status, install_time, create_time)
SELECT
  c.cap_code,
  c.cap_version,
  CASE WHEN (FLOOR(d.d/7) + n.n + 1) % 10 < 3 THEN CONCAT('t_00', ((1 + n.n) % 2) + 1) ELSE '' END,
  CONCAT('u', (1 * 13 + n.n * 3 + DAYOFMONTH(d.d)) % 80),
  CONCAT('user', (1 * 13 + n.n * 3 + DAYOFMONTH(d.d)) % 80),
  CONCAT('client-', (1 * 7 + n.n * 5 + DAYOFMONTH(d.d)) % 40),
  '10.12.0.1',
  1,
  IF((1 * 7 + n.n + DAYOFMONTH(d.d)) % 25 = 0, 0, 1),
  d.d + INTERVAL ((1 * 53 + n.n * 97 + DAYOFMONTH(d.d) * 131) % 86000) SECOND,
  NOW()
FROM (
  SELECT CURDATE() - INTERVAL t.n DAY AS d
  FROM (
    SELECT a.n + b.n * 10 AS n
    FROM (SELECT 0 n UNION SELECT 1 UNION SELECT 2 UNION SELECT 3 UNION SELECT 4 UNION SELECT 5 UNION SELECT 6 UNION SELECT 7 UNION SELECT 8 UNION SELECT 9) a
    CROSS JOIN (SELECT 0 n UNION SELECT 1 UNION SELECT 2 UNION SELECT 3 UNION SELECT 4 UNION SELECT 5 UNION SELECT 6 UNION SELECT 7 UNION SELECT 8 UNION SELECT 9) b
  ) t
  WHERE t.n < 120
) d
CROSS JOIN (SELECT cap_code, cap_version FROM tbl_plugin_info) c
CROSS JOIN (SELECT 1 n UNION SELECT 2 UNION SELECT 3 UNION SELECT 4) n
WHERE (1 + n.n + DAYOFMONTH(d.d)) % 4 <> 0;

-- 4) 技能安装事件日志（近 120 天，每能力约 2-3 条/天）
INSERT INTO tbl_skill_install_log
  (cap_code, cap_version, tenant_id, user_id, user_name, client_id, client_ip, ins_op, install_status, install_time, create_time)
SELECT
  c.cap_code,
  c.cap_version,
  CASE WHEN (FLOOR(d.d/7) + n.n + 2) % 10 < 3 THEN CONCAT('t_00', ((2 + n.n) % 2) + 1) ELSE '' END,
  CONCAT('u', (2 * 13 + n.n * 3 + DAYOFMONTH(d.d)) % 80),
  CONCAT('user', (2 * 13 + n.n * 3 + DAYOFMONTH(d.d)) % 80),
  CONCAT('client-', (2 * 7 + n.n * 5 + DAYOFMONTH(d.d)) % 40),
  '10.12.0.1',
  1,
  IF((2 * 7 + n.n + DAYOFMONTH(d.d)) % 25 = 0, 0, 1),
  d.d + INTERVAL ((2 * 53 + n.n * 97 + DAYOFMONTH(d.d) * 131) % 86000) SECOND,
  NOW()
FROM (
  SELECT CURDATE() - INTERVAL t.n DAY AS d
  FROM (
    SELECT a.n + b.n * 10 AS n
    FROM (SELECT 0 n UNION SELECT 1 UNION SELECT 2 UNION SELECT 3 UNION SELECT 4 UNION SELECT 5 UNION SELECT 6 UNION SELECT 7 UNION SELECT 8 UNION SELECT 9) a
    CROSS JOIN (SELECT 0 n UNION SELECT 1 UNION SELECT 2 UNION SELECT 3 UNION SELECT 4 UNION SELECT 5 UNION SELECT 6 UNION SELECT 7 UNION SELECT 8 UNION SELECT 9) b
  ) t
  WHERE t.n < 120
) d
CROSS JOIN (SELECT cap_code, cap_version FROM tbl_skill_info) c
CROSS JOIN (SELECT 1 n UNION SELECT 2 UNION SELECT 3 UNION SELECT 4) n
WHERE (2 + n.n + DAYOFMONTH(d.d)) % 4 <> 0;

-- 5) 插件调用事件日志（近 120 天，每能力约 6-8 条/天）
INSERT INTO tbl_plugin_invoke_log
  (cap_code, cap_version, tenant_id, user_id, user_name, client_id, client_ip, invoke_status, duration_ms, response_code, invoke_time, create_time)
SELECT
  c.cap_code,
  c.cap_version,
  CASE WHEN (FLOOR(d.d/7) + n.n + 1) % 10 < 3 THEN CONCAT('t_00', ((1 + n.n) % 2) + 1) ELSE '' END,
  CONCAT('u', (1 * 13 + n.n * 3 + DAYOFMONTH(d.d)) % 80),
  CONCAT('user', (1 * 13 + n.n * 3 + DAYOFMONTH(d.d)) % 80),
  CONCAT('client-', (1 * 7 + n.n * 5 + DAYOFMONTH(d.d)) % 40),
  '10.12.0.1',
  IF((1 * 7 + n.n + DAYOFMONTH(d.d)) % 40 = 0, 0, 1),
  (1 * 11 + n.n * 17 + DAYOFMONTH(d.d) * 23) % 5000,
  IF((1 * 7 + n.n + DAYOFMONTH(d.d)) % 40 = 0, '500', '200'),
  d.d + INTERVAL ((1 * 29 + n.n * 41 + DAYOFMONTH(d.d) * 67) % 86000) SECOND,
  NOW()
FROM (
  SELECT CURDATE() - INTERVAL t.n DAY AS d
  FROM (
    SELECT a.n + b.n * 10 AS n
    FROM (SELECT 0 n UNION SELECT 1 UNION SELECT 2 UNION SELECT 3 UNION SELECT 4 UNION SELECT 5 UNION SELECT 6 UNION SELECT 7 UNION SELECT 8 UNION SELECT 9) a
    CROSS JOIN (SELECT 0 n UNION SELECT 1 UNION SELECT 2 UNION SELECT 3 UNION SELECT 4 UNION SELECT 5 UNION SELECT 6 UNION SELECT 7 UNION SELECT 8 UNION SELECT 9) b
  ) t
  WHERE t.n < 120
) d
CROSS JOIN (SELECT cap_code, cap_version FROM tbl_plugin_info) c
CROSS JOIN (SELECT 1 n UNION SELECT 2 UNION SELECT 3 UNION SELECT 4 UNION SELECT 5 UNION SELECT 6 UNION SELECT 7 UNION SELECT 8 UNION SELECT 9 UNION SELECT 10) n
WHERE (1 + n.n + DAYOFMONTH(d.d)) % 3 <> 0;

-- 6) 技能调用事件日志（近 120 天，每能力约 6-8 条/天）
INSERT INTO tbl_skill_invoke_log
  (cap_code, cap_version, tenant_id, user_id, user_name, client_id, client_ip, invoke_status, duration_ms, response_code, invoke_time, create_time)
SELECT
  c.cap_code,
  c.cap_version,
  CASE WHEN (FLOOR(d.d/7) + n.n + 2) % 10 < 3 THEN CONCAT('t_00', ((2 + n.n) % 2) + 1) ELSE '' END,
  CONCAT('u', (2 * 13 + n.n * 3 + DAYOFMONTH(d.d)) % 80),
  CONCAT('user', (2 * 13 + n.n * 3 + DAYOFMONTH(d.d)) % 80),
  CONCAT('client-', (2 * 7 + n.n * 5 + DAYOFMONTH(d.d)) % 40),
  '10.12.0.1',
  IF((2 * 7 + n.n + DAYOFMONTH(d.d)) % 40 = 0, 0, 1),
  (2 * 11 + n.n * 17 + DAYOFMONTH(d.d) * 23) % 5000,
  IF((2 * 7 + n.n + DAYOFMONTH(d.d)) % 40 = 0, '500', '200'),
  d.d + INTERVAL ((2 * 29 + n.n * 41 + DAYOFMONTH(d.d) * 67) % 86000) SECOND,
  NOW()
FROM (
  SELECT CURDATE() - INTERVAL t.n DAY AS d
  FROM (
    SELECT a.n + b.n * 10 AS n
    FROM (SELECT 0 n UNION SELECT 1 UNION SELECT 2 UNION SELECT 3 UNION SELECT 4 UNION SELECT 5 UNION SELECT 6 UNION SELECT 7 UNION SELECT 8 UNION SELECT 9) a
    CROSS JOIN (SELECT 0 n UNION SELECT 1 UNION SELECT 2 UNION SELECT 3 UNION SELECT 4 UNION SELECT 5 UNION SELECT 6 UNION SELECT 7 UNION SELECT 8 UNION SELECT 9) b
  ) t
  WHERE t.n < 120
) d
CROSS JOIN (SELECT cap_code, cap_version FROM tbl_skill_info) c
CROSS JOIN (SELECT 1 n UNION SELECT 2 UNION SELECT 3 UNION SELECT 4 UNION SELECT 5 UNION SELECT 6 UNION SELECT 7 UNION SELECT 8 UNION SELECT 9 UNION SELECT 10) n
WHERE (2 + n.n + DAYOFMONTH(d.d)) % 3 <> 0;
