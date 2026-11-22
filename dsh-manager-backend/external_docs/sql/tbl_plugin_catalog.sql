-- C3 收尾：真·可安装市场目录表（运营可维护的静态数据源）。
-- 与 V13__create_plugin_catalog.sql + V14__catalog_install_spec.sql 内容一致，供手动执行（无 Flyway/Liquibase 时的手写迁移）。
-- 适用环境：未启用 spring.sql.init 的手工建库环境，建表全靠本目录脚本。
-- 幂等性：CREATE TABLE 带 IF NOT EXISTS；种子用 INSERT IGNORE（只补缺失行）；
--   install_spec 的修正以「仅当仍是旧错值」为条件，可在任意时刻重复执行。
-- 老库升级：下方条件式 ALTER 兜底补 install_spec 列（CREATE TABLE IF NOT EXISTS 不会给已存在的表加列），
--   否则紧随其后的 UPDATE 会在缺列的老库上报 1054 Unknown column。
CREATE TABLE IF NOT EXISTS tbl_plugin_catalog (
    id              BIGINT        NOT NULL AUTO_INCREMENT,
    cap_code        VARCHAR(64)   NOT NULL COMMENT '能力唯一码，如 dsh-wall-notifier（与上报 capCode 对应）',
    entry_id        VARCHAR(64)   DEFAULT '' COMMENT '工作台引用标识：PLUGIN=cordis entry id，SKILL=技能目录名；空=未关联',
    name            VARCHAR(128)  NOT NULL,
    description     VARCHAR(512)  DEFAULT '' COMMENT '一句话简介',
    cap_type        VARCHAR(16)   NOT NULL DEFAULT 'PLUGIN' COMMENT 'PLUGIN / SKILL / RECIPE',
    version         VARCHAR(32)   NOT NULL DEFAULT '1.0.0',
    author          VARCHAR(64)   DEFAULT '' COMMENT '维护者',
    download_url    VARCHAR(512)  DEFAULT '' COMMENT '获取地址（git / npm / 市场详情页）',
    install_spec    VARCHAR(255)  DEFAULT '' COMMENT '可安装的 pnpm 依赖规格（npm 包名 / git+URL#path:子目录 / file:路径）；为空=不可一键安装',
    install_method  VARCHAR(32)   DEFAULT 'market' COMMENT 'market / npm / git / manual / server（server=由管控端存储分发）',
    tags            VARCHAR(255)  DEFAULT '' COMMENT '逗号分隔标签',
    cover           VARCHAR(512)  DEFAULT '' COMMENT '封面图 URL',
    status          TINYINT       NOT NULL DEFAULT 1 COMMENT '1=上架 0=下架',
    create_time     DATETIME      NOT NULL,
    update_time     DATETIME      NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_cap_code (cap_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '插件/技能/Recipe 市场目录（运营可维护，服务端不自动改）';

-- ---------------------------------------------------------------------------
-- 老库增量升级：仅在 install_spec 列不存在时补列。
-- MySQL 5.7 无 ADD COLUMN IF NOT EXISTS，用 information_schema 判断 + PREPARE 条件执行。
-- 已在 MySQL 5.7.28 上连跑两轮验证幂等；补列动作必须在下方任何 UPDATE 之前。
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

-- 老库增量升级：补 entry_id（工作台引用标识）。与 V22__catalog_workspace_ref.sql 一致。
SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_plugin_catalog' AND COLUMN_NAME = 'entry_id'),
  'SELECT 1',
  'ALTER TABLE tbl_plugin_catalog ADD COLUMN entry_id VARCHAR(64) DEFAULT '''' COMMENT ''工作台引用标识：PLUGIN=cordis entry id，SKILL=技能目录名；空=未关联'' AFTER cap_code'
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

-- 种子数据：仅补齐缺失的条目，绝不覆盖运营已在管控端修改过的行。
INSERT IGNORE INTO tbl_plugin_catalog (cap_code, name, description, cap_type, version, author, download_url, install_method, tags, cover, status, create_time, update_time)
VALUES
('dsh-wall-notifier', 'Wall 通知中心', '多通道通知（SMTP / 飞书 / HTTP / IM webhook），覆盖 login、heartbeat、close、failure 事件。', 'PLUGIN', '1.0.0', 'walls', 'https://gitee.com/sduwall/dsh-plugins-public', 'git', 'notification,email,feishu', '', 1, NOW(), NOW()),
('dsh-client-info', '客户端信息上报', '采集并上报客户端环境信息，lazy 加载 notifier，覆盖登录/心跳/退出/失败通知事件。', 'PLUGIN', '1.0.0', 'walls', 'https://gitee.com/sduwall/dsh-plugins-public', 'git', 'telemetry,client-info', '', 1, NOW(), NOW()),
('dsh-auto-backup', '配置自动备份', '示例 Recipe：定时把当前 dsh 配置打包备份到本地指定目录。', 'RECIPE', '0.1.0', 'walls', 'https://gitee.com/sduwall/dsh-plugins-public', 'git', 'backup,recipe', '', 1, NOW(), NOW()),
('dsh-notion-sync', 'Notion 同步技能', '示例 SKILL：把本地笔记同步到 Notion 数据库。', 'SKILL', '0.2.0', 'walls', 'https://gitee.com/sduwall/dsh-plugins-public', 'git', 'notion,sync,skill', '', 1, NOW(), NOW());

-- ---------------------------------------------------------------------------
-- install_spec 修正（对应 V14__catalog_install_spec.sql）
-- 全部以「仅当当前值仍是旧错值」为条件，避免覆盖运营手工填的规格。
-- ---------------------------------------------------------------------------

-- dsh-client-info：gitee.com/sduwall/dsh-plugins 公开仓库的子目录，pnpm '#path:' 语法实测可装。
UPDATE tbl_plugin_catalog
SET install_spec = 'git+https://gitee.com/sduwall/dsh-plugins.git#path:dsh-client-info'
WHERE cap_code = 'dsh-client-info'
  AND (install_spec IS NULL OR install_spec = '' OR install_spec = 'dsh-client-info');

-- dsh-wall-mcp-manager：已发布到 npm（@sduwall/dsh-wall-mcp-manager@0.2.0），可直接安装。
UPDATE tbl_plugin_catalog
SET install_spec = '@sduwall/dsh-wall-mcp-manager'
WHERE cap_code = 'dsh-wall-mcp-manager'
  AND (install_spec IS NULL OR install_spec = '' OR install_spec = 'dsh-wall-mcp-manager');

-- dsh-wall-notifier（源仓库未推 gitee，404 且 npm 未发布）、dsh-auto-backup、dsh-notion-sync
-- 均无真实可安装规格 —— 置空并由前端引导用 download_url 自行集成。
UPDATE tbl_plugin_catalog
SET install_spec = ''
WHERE cap_code IN ('dsh-wall-notifier', 'dsh-auto-backup', 'dsh-notion-sync')
  AND install_spec IN ('dsh-wall-notifier', 'dsh-auto-backup', 'dsh-notion-sync');

-- 修正此前种子里多个插件被占位成 dsh-plugins-public 的问题：
-- 除 dsh-wall-notifier（其真实源就是 dsh-plugins-public）外，其余改 dsh-plugins。
UPDATE tbl_plugin_catalog
SET download_url = 'https://gitee.com/sduwall/dsh-plugins'
WHERE download_url = 'https://gitee.com/sduwall/dsh-plugins-public'
  AND cap_code <> 'dsh-wall-notifier';

-- ---------------------------------------------------------------------------
-- V23 拆表（与 V23__split_catalog_by_cap_type.sql 内容一致）：
-- 本表自此只存 PLUGIN；SKILL/RECIPE 搬到 tbl_skill_catalog，
-- 对应包从 tbl_plugin_package 搬到 tbl_skill_package。两表各自按 cap_code 唯一，
-- 允许插件与技能同名同版本。以下语句可重复执行。
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS tbl_skill_catalog (
    id              BIGINT        NOT NULL AUTO_INCREMENT,
    cap_code        VARCHAR(64)   NOT NULL COMMENT '能力唯一码（技能表内唯一；可与插件表同名）',
    entry_id        VARCHAR(64)   DEFAULT '' COMMENT '工作台引用标识：SKILL=技能目录名',
    name            VARCHAR(128)  NOT NULL,
    description     VARCHAR(512)  DEFAULT '' COMMENT '一句话简介',
    cap_type        VARCHAR(16)   NOT NULL DEFAULT 'SKILL' COMMENT 'SKILL / RECIPE',
    version         VARCHAR(32)   NOT NULL DEFAULT '1.0.0',
    author          VARCHAR(64)   DEFAULT '' COMMENT '维护者',
    download_url    VARCHAR(512)  DEFAULT '' COMMENT '获取地址',
    install_spec    VARCHAR(255)  DEFAULT '' COMMENT '安装规格；技能为空时走包上传',
    install_method  VARCHAR(32)   DEFAULT 'market' COMMENT 'market / git / manual / server',
    tags            VARCHAR(255)  DEFAULT '' COMMENT '逗号分隔标签',
    cover           VARCHAR(512)  DEFAULT '' COMMENT '封面图 URL',
    status          TINYINT       NOT NULL DEFAULT 1 COMMENT '1=上架 0=下架',
    create_time     DATETIME      NOT NULL,
    update_time     DATETIME      NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_cap_code (cap_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '技能/配方市场目录（与插件目录分表，允许同名同版本）';

CREATE TABLE IF NOT EXISTS tbl_skill_package (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    cap_code     VARCHAR(128) NOT NULL,
    version      VARCHAR(64)  NOT NULL,
    file_name    VARCHAR(255) NOT NULL,
    storage_path VARCHAR(512) NOT NULL,
    size_bytes   BIGINT       DEFAULT 0,
    checksum     VARCHAR(128) DEFAULT '' COMMENT 'SHA-256',
    source_type  VARCHAR(32)  DEFAULT 'upload' COMMENT 'upload/mirror',
    create_time  DATETIME     DEFAULT CURRENT_TIMESTAMP,
    update_time  DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_cap_ver (cap_code, version)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='技能包本地存储元数据（与插件包分表）';

INSERT IGNORE INTO tbl_skill_catalog (
    cap_code, entry_id, name, description, cap_type, version, author,
    download_url, install_spec, install_method, tags, cover, status, create_time, update_time
)
SELECT
    cap_code, entry_id, name, description, cap_type, version, author,
    download_url, install_spec, install_method, tags, cover, status, create_time, update_time
FROM tbl_plugin_catalog
WHERE cap_type <> 'PLUGIN';

INSERT IGNORE INTO tbl_skill_package (
    cap_code, version, file_name, storage_path, size_bytes, checksum, source_type, create_time, update_time
)
SELECT
    p.cap_code, p.version, p.file_name, p.storage_path, p.size_bytes, p.checksum, p.source_type, p.create_time, p.update_time
FROM tbl_plugin_package p
INNER JOIN tbl_skill_catalog s ON s.cap_code = p.cap_code;

DELETE FROM tbl_plugin_catalog WHERE cap_type <> 'PLUGIN';

DELETE p FROM tbl_plugin_package p
LEFT JOIN tbl_plugin_catalog c ON c.cap_code = p.cap_code
WHERE c.id IS NULL
  AND EXISTS (SELECT 1 FROM tbl_skill_catalog s WHERE s.cap_code = p.cap_code);

-- ---------------------------------------------------------------------------
-- V24 增量：为两张目录表补 access_rule（访问条件 JSON，空=不限制），与
-- V24__catalog_access_rule.sql 一致；CREATE TABLE IF NOT EXISTS 不会给已存在的表加列。
-- ---------------------------------------------------------------------------
SET @ddl_plugin = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_plugin_catalog' AND COLUMN_NAME = 'access_rule'),
  'SELECT 1',
  'ALTER TABLE tbl_plugin_catalog ADD COLUMN access_rule VARCHAR(4000) NOT NULL DEFAULT '''' COMMENT ''访问条件JSON；空=不限制'' AFTER cover'
);
PREPARE ddl_plugin_stmt FROM @ddl_plugin;
EXECUTE ddl_plugin_stmt;
DEALLOCATE PREPARE ddl_plugin_stmt;

SET @ddl_skill = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_skill_catalog' AND COLUMN_NAME = 'access_rule'),
  'SELECT 1',
  'ALTER TABLE tbl_skill_catalog ADD COLUMN access_rule VARCHAR(4000) NOT NULL DEFAULT '''' COMMENT ''访问条件JSON；空=不限制'' AFTER cover'
);
PREPARE ddl_skill_stmt FROM @ddl_skill;
EXECUTE ddl_skill_stmt;
DEALLOCATE PREPARE ddl_skill_stmt;
