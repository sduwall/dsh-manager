-- C3 收尾修订：区分「能力唯一码」与「真实安装规格」。
--
-- 背景：cap_code 原本被直接当作 pnpm 包名使用，但两者语义不同 ——
--   * cap_code      = 能力聚合键（用于能力分析上报），如 dsh-wall-notifier
--   * install_spec  = 真正能被 pnpm 解析并安装的依赖规格
-- 例如 dsh-wall-notifier 尚未发布到 npm，其源仓库 dsh-plugins-public 也未推送 gitee，
-- 故无法一键安装，只能引导用户用 download_url 手动集成；直接拿 cap_code 去 add 必然失败。
--
-- install_spec 为空表示该条目暂不可一键安装，前端置灰并引导用 download_url 自行集成。
--
-- 【幂等性说明】install_spec 列已直接并入 V13 的 CREATE TABLE，用于**全新库**。
--   旧版本曾在此处直接执行 `ALTER TABLE ... ADD COLUMN install_spec`，但该语句不可重跑：
--   在已建表的库上第二次执行会抛 `Duplicate column name 'install_spec'`，
--   而 spring.sql.init 默认遇错即中断 —— 结果是后端**第二次启动直接失败**。
--   针对**老库**（表已存在但缺该列），下方用 information_schema 判断 + PREPARE 条件式补列，
--   已在 MySQL 5.7.28 上连跑两轮验证幂等；字符串内无分号，ScriptUtils 按 ';' 切分不会切断。
--
-- 【防覆盖】所有修正都以「仅当当前值仍是旧错值」为条件，
--   避免把运营在管控端（PluginManage）改过的值重置掉。

-- ---------------------------------------------------------------------------
-- 老库增量升级：仅在 install_spec 列不存在时补列（MySQL 5.7 无 ADD COLUMN IF NOT EXISTS）。
-- 顺序上 V13 先建表（新库自带此列），V14 再兜底补列，最后才做数据修正。
-- ---------------------------------------------------------------------------
SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_plugin_catalog' AND COLUMN_NAME = 'install_spec'),
  'SELECT 1',
  'ALTER TABLE tbl_plugin_catalog ADD COLUMN install_spec VARCHAR(255) DEFAULT '''' COMMENT ''可安装的 pnpm 依赖规格（为空=不可一键安装）'' AFTER download_url'
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

-- 修正一：dsh-client-info —— gitee.com/sduwall/dsh-plugins 公开仓库的子目录，
--   pnpm '#path:' 语法实测可装。仅当 install_spec 仍是旧错值（cap_code 本名）时才改写。
UPDATE tbl_plugin_catalog
SET install_spec = 'git+https://gitee.com/sduwall/dsh-plugins.git#path:dsh-client-info'
WHERE cap_code = 'dsh-client-info'
  AND (install_spec IS NULL OR install_spec = '' OR install_spec = 'dsh-client-info');

-- 修正二：dsh-wall-mcp-manager —— 已发布到 npm（@sduwall/dsh-wall-mcp-manager@0.2.0），可直接安装。
UPDATE tbl_plugin_catalog
SET install_spec = '@sduwall/dsh-wall-mcp-manager'
WHERE cap_code = 'dsh-wall-mcp-manager'
  AND (install_spec IS NULL OR install_spec = '' OR install_spec = 'dsh-wall-mcp-manager');

-- 修正三：dsh-wall-notifier（本地仓库 dsh-plugins-public 未推送 gitee，404，且 npm 未发布）、
--   dsh-auto-backup、dsh-notion-sync 均无真实可安装规格 —— 置空并由前端引导用 download_url 自行集成。
--   条件：仅当 install_spec 仍等于 cap_code 本名（即旧错值）时才置空，运营手工填的规格保留。
UPDATE tbl_plugin_catalog
SET install_spec = ''
WHERE cap_code IN ('dsh-wall-notifier', 'dsh-auto-backup', 'dsh-notion-sync')
  AND install_spec IN ('dsh-wall-notifier', 'dsh-auto-backup', 'dsh-notion-sync');

-- 修正四：此前种子里多个插件都被占位成 dsh-plugins-public，但实际情况是：
--   * dsh-client-info / dsh-wall-mcp-manager 等真实源在 dsh-plugins（或 npm），与 dsh-plugins-public 无关；
--   * dsh-wall-notifier 的真实源就是 dsh-plugins-public（仅本地维护、未推 gitee，无法一键安装，只能手动集成）。
-- 因此：除 dsh-wall-notifier 外，其余被错误指向 dsh-plugins-public 的条目改为 dsh-plugins。
--   条件：仅当 download_url 仍等于那个错误值时才改，运营改过的地址保留。
UPDATE tbl_plugin_catalog
SET download_url = 'https://gitee.com/sduwall/dsh-plugins'
WHERE download_url = 'https://gitee.com/sduwall/dsh-plugins-public'
  AND cap_code <> 'dsh-wall-notifier';
