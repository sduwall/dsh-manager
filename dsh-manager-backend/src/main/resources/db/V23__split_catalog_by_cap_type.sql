-- V23：市场目录与包元数据按能力类型拆表。
--
-- 背景：单表 tbl_plugin_catalog 的唯一键 uk_cap_code(cap_code)、包表 uk_cap_ver(cap_code, version)
-- 让插件与技能无法使用同一个能力码；而真实场景中同名同版本是合理的（插件是 npm/cordis 包，
-- 技能是 SKILL.md 目录，二者在客户端本就是两套安装体系）。拆表后每张表各自唯一，
-- 插件 foo@1.0.0 与技能 foo@1.0.0 可以共存。
--
-- 归属：PLUGIN -> tbl_plugin_catalog / tbl_plugin_package（保留原表名，插件链路零改名）
--       SKILL / RECIPE -> tbl_skill_catalog / tbl_skill_package（新建）
--       RECIPE 在客户端市场里不展示（市场只读 PLUGIN/SKILL），但目录表里仍有历史种子行，
--       一并归入技能表，避免 cap_code 在两个体系间冲突。
--
-- 幂等性：verify profile 每次启动都会重跑本脚本，且 V13 每次都会 INSERT IGNORE 回 SKILL/RECIPE
-- 种子行，因此搬迁必须可重复执行：新表 CREATE IF NOT EXISTS，搬迁 INSERT IGNORE，
-- 原表只删「非 PLUGIN 行」与「已迁到技能表的孤儿包」。所有语句可安全重跑。

-- ---------------------------------------------------------------------------
-- 1. 技能目录表（字段与最终态的 tbl_plugin_catalog 完全一致）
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

-- ---------------------------------------------------------------------------
-- 2. 技能包元数据表
-- ---------------------------------------------------------------------------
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

-- ---------------------------------------------------------------------------
-- 3. 搬迁目录行：非 PLUGIN 行 -> 技能表（INSERT IGNORE 保证重复执行不报错）
-- ---------------------------------------------------------------------------
INSERT IGNORE INTO tbl_skill_catalog (
    cap_code, entry_id, name, description, cap_type, version, author,
    download_url, install_spec, install_method, tags, cover, status, create_time, update_time
)
SELECT
    cap_code, entry_id, name, description, cap_type, version, author,
    download_url, install_spec, install_method, tags, cover, status, create_time, update_time
FROM tbl_plugin_catalog
WHERE cap_type <> 'PLUGIN';

-- ---------------------------------------------------------------------------
-- 4. 搬迁包行：技能表里的 cap_code 对应的包 -> 技能包表
-- ---------------------------------------------------------------------------
INSERT IGNORE INTO tbl_skill_package (
    cap_code, version, file_name, storage_path, size_bytes, checksum, source_type, create_time, update_time
)
SELECT
    p.cap_code, p.version, p.file_name, p.storage_path, p.size_bytes, p.checksum, p.source_type, p.create_time, p.update_time
FROM tbl_plugin_package p
INNER JOIN tbl_skill_catalog s ON s.cap_code = p.cap_code;

-- ---------------------------------------------------------------------------
-- 5. 清理原表中的非插件数据。
--    - 目录行：只删非 PLUGIN（V13 每次启动会重新插入种子，故每次都需清理）。
--    - 包行：只删「技能表存在 + 插件目录已无此码」的孤儿包；
--      若插件与技能同名且插件行仍在，则保留插件包，避免误删。
-- ---------------------------------------------------------------------------
DELETE FROM tbl_plugin_catalog WHERE cap_type <> 'PLUGIN';

DELETE p FROM tbl_plugin_package p
LEFT JOIN tbl_plugin_catalog c ON c.cap_code = p.cap_code
WHERE c.id IS NULL
  AND EXISTS (SELECT 1 FROM tbl_skill_catalog s WHERE s.cap_code = p.cap_code);
