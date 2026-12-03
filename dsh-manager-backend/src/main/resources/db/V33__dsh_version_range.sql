-- V33：给「工作台 / 配方 / 插件目录 / 技能目录」补上 dsh 版本范围。
--
-- 背景：插件与技能（尤其实验性包）都声明了自己要求的 dsh 运行时版本，而工作台与配方
--      只记录「装哪些包」。结果配置时看不出兼容性，只能等客户端真正 install 时被 dsh 的
--      `installation rejected: incompatible with dsh x.y.z` 拦下来 —— 反馈太晚、太贵。
--
-- 本版本四张表各加一列 `dsh_version_range`：
--   * 值是一个版本区间表达式，空串 / `*` 表示不限制；
--   * 语法沿用 npm semver range 的常用子集：`>=0.2.0-rc.2 <0.3.0`、`^0.2.0`、`~0.2.0`、
--     `0.2.2-rc.5`（精确）、`>=0.2.0`（仅下界）；
--   * 管控端保存前会用 DshVersionRange 解析校验，非法表达式直接拒绝，避免脏数据进库。
--
-- 【幂等性】MySQL 5.7 无 ADD COLUMN IF NOT EXISTS，沿用 V14 的
--   information_schema 判断 + PREPARE 条件式补列写法，可重复执行。

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_workspace' AND COLUMN_NAME = 'dsh_version_range'),
  'SELECT 1',
  'ALTER TABLE tbl_workspace ADD COLUMN dsh_version_range VARCHAR(64) NOT NULL DEFAULT ''*'' COMMENT ''适用 dsh 版本区间（空/*=不限制）'''
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_recipe' AND COLUMN_NAME = 'dsh_version_range'),
  'SELECT 1',
  'ALTER TABLE tbl_recipe ADD COLUMN dsh_version_range VARCHAR(64) NOT NULL DEFAULT ''*'' COMMENT ''适用 dsh 版本区间（空/*=不限制）'''
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_plugin_catalog' AND COLUMN_NAME = 'dsh_version_range'),
  'SELECT 1',
  'ALTER TABLE tbl_plugin_catalog ADD COLUMN dsh_version_range VARCHAR(64) NOT NULL DEFAULT ''*'' COMMENT ''要求 dsh 版本区间（空/*=不限制）'''
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_skill_catalog' AND COLUMN_NAME = 'dsh_version_range'),
  'SELECT 1',
  'ALTER TABLE tbl_skill_catalog ADD COLUMN dsh_version_range VARCHAR(64) NOT NULL DEFAULT ''*'' COMMENT ''要求 dsh 版本区间（空/*=不限制）'''
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

-- 存量纠正：这几条配方的插件全部 pin 在 0.2.0-rc.2，与 0.2.2-rc.5 运行时不兼容（实测被拒）。
-- 仅当前值仍是默认 `*` 时才写，保留运营已手工维护的区间。
UPDATE tbl_recipe SET dsh_version_range = '>=0.2.0-rc.2 <0.2.1'
WHERE dsh_version_range = '*'
  AND recipe_code IN ('web-workbench', 'agent-team', 'voice-review', 'acp');
