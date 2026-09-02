-- =====================================================================
-- 插件 / 技能分析 · 示例种子数据（v10）
-- 24 个能力（12 插件 + 12 技能），并生成近 120 天安装/调用事件日志。
-- 安装成功率约 95%、调用成功率约 97%，以保证 useRatio / 环比有合理数值。
-- =====================================================================

-- 1) 目录
INSERT INTO capability_info (cap_code, cap_name, cap_kind, cap_version, cap_description) VALUES
-- 插件（cap_kind=1）
('cap-plugin-01','安全扫描',   1,'2.3.1','终端安全漏洞与基线扫描'),
('cap-plugin-02','文件加密',   1,'1.8.0','敏感文件透明加密与权限管控'),
('cap-plugin-03','屏幕水印',   1,'3.0.2','屏幕动态水印防截屏泄露'),
('cap-plugin-04','远程协助',   1,'2.1.5','远程桌面协助与审计'),
('cap-plugin-05','打印管控',   1,'1.4.0','打印行为管控与水印'),
('cap-plugin-06','外设管控',   1,'2.0.1','U 盘等外设接入管控'),
('cap-plugin-07','流量审计',   1,'1.6.3','网络流量审计与告警'),
('cap-plugin-08','病毒查杀',   1,'4.2.0','实时病毒查杀引擎'),
('cap-plugin-09','漏洞修复',   1,'2.5.4','系统漏洞检测与修复'),
('cap-plugin-10','合规基线',   1,'1.2.2','等保合规基线核查'),
('cap-plugin-11','数据防泄',   1,'3.1.0','DLP 数据防泄露'),
('cap-plugin-12','终端防火墙', 1,'2.2.1','主机级防火墙策略'),
-- 技能（cap_kind=2）
('cap-skill-01','智能问答',   2,'1.0.0','基于知识库的智能问答'),
('cap-skill-02','文档总结',   2,'1.0.0','长文档自动摘要'),
('cap-skill-03','代码生成',   2,'1.0.0','辅助代码生成与补全'),
('cap-skill-04','语音转写',   2,'1.0.0','语音实时转写文字'),
('cap-skill-05','图片识别',   2,'1.0.0','图像内容识别理解'),
('cap-skill-06','翻译助手',   2,'1.0.0','多语种文本翻译'),
('cap-skill-07','会议纪要',   2,'1.0.0','会议语音转纪要'),
('cap-skill-08','知识检索',   2,'1.0.0','企业知识库检索'),
('cap-skill-09','流程审批',   2,'1.0.0','审批流程自动化'),
('cap-skill-10','报表生成',   2,'1.0.0','数据报表自动生成'),
('cap-skill-11','邮件草拟',   2,'1.0.0','邮件智能草拟'),
('cap-skill-12','日程安排',   2,'1.0.0','智能日程编排')
;

-- 2) 安装事件日志：近 120 天，每能力约 2-3 条/天
INSERT INTO capability_install_log
  (cap_code, cap_kind, tenant, user_id, user_name, client_id, client_ip, ins_op, install_status, install_time, create_time)
WITH RECURSIVE dates(d) AS (
  SELECT CURDATE() - INTERVAL 119 DAY
  UNION ALL
  SELECT d + INTERVAL 1 DAY FROM dates WHERE d < CURDATE()
),
nums(n) AS (SELECT 1 UNION SELECT 2 UNION SELECT 3 UNION SELECT 4),
caps AS (SELECT cap_code, cap_kind FROM capability_info)
SELECT
  c.cap_code,
  c.cap_kind,
  CASE WHEN (FLOOR(d/7) + n + c.cap_kind) % 10 < 3 THEN CONCAT('t_00', ((c.cap_kind + n) % 2) + 1) ELSE '' END,
  CONCAT('u', (c.cap_kind * 13 + n * 3 + DAYOFMONTH(d)) % 80),
  CONCAT('user', (c.cap_kind * 13 + n * 3 + DAYOFMONTH(d)) % 80),
  CONCAT('client-', (c.cap_kind * 7 + n * 5 + DAYOFMONTH(d)) % 40),
  '10.12.0.1',
  1,
  IF((c.cap_kind * 7 + n + DAYOFMONTH(d)) % 25 = 0, 0, 1),
  d + INTERVAL ((c.cap_kind * 53 + n * 97 + DAYOFMONTH(d) * 131) % 86000) SECOND,
  NOW()
FROM dates d CROSS JOIN caps c CROSS JOIN nums n
WHERE (c.cap_kind + n + DAYOFMONTH(d)) % 4 <> 0;

-- 3) 调用事件日志：近 120 天，每能力约 6-8 条/天
INSERT INTO capability_invoked_log
  (cap_code, cap_kind, tenant, user_id, user_name, client_id, client_ip, invoke_status, duration_ms, response_code, invoke_time, create_time)
WITH RECURSIVE dates(d) AS (
  SELECT CURDATE() - INTERVAL 119 DAY
  UNION ALL
  SELECT d + INTERVAL 1 DAY FROM dates WHERE d < CURDATE()
),
nums(n) AS (SELECT 1 UNION SELECT 2 UNION SELECT 3 UNION SELECT 4 UNION SELECT 5 UNION SELECT 6 UNION SELECT 7 UNION SELECT 8 UNION SELECT 9 UNION SELECT 10),
caps AS (SELECT cap_code, cap_kind FROM capability_info)
SELECT
  c.cap_code,
  c.cap_kind,
  CASE WHEN (FLOOR(d/7) + n + c.cap_kind) % 10 < 3 THEN CONCAT('t_00', ((c.cap_kind + n) % 2) + 1) ELSE '' END,
  CONCAT('u', (c.cap_kind * 13 + n * 3 + DAYOFMONTH(d)) % 80),
  CONCAT('user', (c.cap_kind * 13 + n * 3 + DAYOFMONTH(d)) % 80),
  CONCAT('client-', (c.cap_kind * 7 + n * 5 + DAYOFMONTH(d)) % 40),
  '10.12.0.1',
  IF((c.cap_kind * 7 + n + DAYOFMONTH(d)) % 40 = 0, 0, 1),
  (c.cap_kind * 11 + n * 17 + DAYOFMONTH(d) * 23) % 5000,
  IF((c.cap_kind * 7 + n + DAYOFMONTH(d)) % 40 = 0, '500', '200'),
  d + INTERVAL ((c.cap_kind * 29 + n * 41 + DAYOFMONTH(d) * 67) % 86000) SECOND,
  NOW()
FROM dates d CROSS JOIN caps c CROSS JOIN nums n
WHERE (c.cap_kind + n + DAYOFMONTH(d)) % 3 <> 0;
