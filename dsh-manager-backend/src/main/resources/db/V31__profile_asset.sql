-- V31：工作台 / 配方的插件与技能引用改为关系表。
--
-- 背景：原先一个工作台的插件白名单、技能集，以及一个配方的包列表，
--      分别塞在 tbl_workspace.plugin_ids_json / skills_json 与 tbl_recipe.bundles_json 单列里。
--      问题：TEXT 上限 65535 字节（约 900~1000 条就会写失败）、无索引无法反查引用、
--      改一条要整列重写、并发编辑互相覆盖。
--
-- 本版本：
--   tbl_profile_asset  一个「归属 × 能力」一条记录，按 (owner_type, owner_id) 与
--                      (cap_type, cap_code / entry_id) 建索引，引用检查走索引而不是扫全表解 JSON。
--
-- 存量数据：
--   旧 JSON 列（tbl_workspace.plugin_ids_json/skills_json、tbl_recipe.bundles_json）
--   已于 2026-12-01 一次性搬入本表并 DROP，仓库里不再保留迁移代码（本脚本只负责建表）。
--
-- 幂等：CREATE TABLE IF NOT EXISTS，可重复执行。

CREATE TABLE IF NOT EXISTS `tbl_profile_asset` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `owner_type` varchar(16) NOT NULL COMMENT '归属类型：WORKSPACE=工作台 / RECIPE=profile 配方',
  `owner_id` bigint(20) NOT NULL COMMENT '归属 id：tbl_workspace.id 或 tbl_recipe.id',
  `cap_type` varchar(16) NOT NULL DEFAULT '' COMMENT '能力类型：PLUGIN / SKILL；手工输入未命中目录时为空串',
  `cap_code` varchar(128) NOT NULL DEFAULT '' COMMENT '命中的目录能力码；未命中为空串',
  `entry_id` varchar(128) NOT NULL DEFAULT '' COMMENT '命中的引用 id（插件=cordis entry id，技能=技能目录名）；未命中为空串',
  `spec` varchar(512) NOT NULL COMMENT '下发给客户端的原始值：工作台插件=entry id，技能=目录名，配方=pnpm 包规格',
  `source` varchar(16) NOT NULL DEFAULT 'MANUAL' COMMENT '来源：PICKED=从平台目录选中 / MANUAL=手工输入',
  `sort_order` int(11) NOT NULL DEFAULT '0' COMMENT '同一归属内的顺序',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_owner_asset` (`owner_type`, `owner_id`, `cap_type`, `spec`),
  KEY `idx_owner` (`owner_type`, `owner_id`, `sort_order`),
  KEY `idx_cap_code` (`cap_type`, `cap_code`),
  KEY `idx_entry_id` (`cap_type`, `entry_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工作台/配方的插件与技能引用（一能力一行，替代 *_json 单列）';
