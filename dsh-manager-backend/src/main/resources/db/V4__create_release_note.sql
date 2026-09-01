-- =====================================================================
-- V4: 版本发布说明表 tbl_release_note
-- 支撑【设置 - 版本情况】模块：版本列表、新版本标记、Markdown 更新内容展示
-- 说明：
--   1) dsh_version 建唯一索引 uk_dsh_version，作为"发布幂等"的最终仲裁（集群下
--      多实例并发发布同一版本号时由 DB 兜底，返回 40901，不会产生重复版本）。
--   2) "最新/NEW" 标记不落库：latest 由查询时按 semver 倒序 + publish_time 倒序
--      计算，newFlag 由 publish_time 是否在 N 天内计算，避免集群多实例写标记
--      导致的中间态不一致（详见设计文档 §7.2）。
--   3) dsh_content_md 存 Markdown 原文（唯一真实源），服务端按约定分节标题
--      （新增功能 / 修复 / 其他变动）解析出结构化分节与安全 HTML 后下发。
--   4) dsh_status: DRAFT 草稿 / PUBLISHED 已发布 / OFFLINE 已下线；
--      is_enabled 为逻辑删除标记（1=有效，0=已删除），查询一律带该条件。
--   5) 保留字规避：原 status/version/title/content_md 命中内网保留字，统一加
--      dsh_ 前缀（dsh_status/dsh_version/dsh_title/dsh_content_md）。
-- =====================================================================

DROP TABLE IF EXISTS tbl_release_note;

CREATE TABLE tbl_release_note (
    id            BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    dsh_version   VARCHAR(32) NOT NULL                COMMENT '版本号(x.y.z, 如 0.3.10), 全局唯一(规避保留字 status/version)',
    dsh_title     VARCHAR(128) DEFAULT NULL           COMMENT '版本标题(如 插件生态与稳定性更新)(规避保留字 title)',
    release_date  DATE         DEFAULT NULL           COMMENT '发布日期(展示用)',
    dsh_content_md TEXT                                COMMENT '更新内容 Markdown 原文(分节约定: 新增功能/修复/其他变动)(规避保留字 content)',
    dsh_status    VARCHAR(16) NOT NULL DEFAULT 'DRAFT' COMMENT '状态: DRAFT草稿/PUBLISHED已发布/OFFLINE已下线(规避保留字 status)',
    publish_time  DATETIME    DEFAULT NULL            COMMENT '发布时间(下线后保留最近一次发布时间)',
    is_enabled    TINYINT(1)  NOT NULL DEFAULT 1      COMMENT '逻辑删除标记: 1=有效, 0=已删除',
    create_by     VARCHAR(64) DEFAULT NULL            COMMENT '创建人',
    update_by     VARCHAR(64) DEFAULT NULL            COMMENT '更新人',
    create_time   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间',
    update_time   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '记录更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_dsh_version (dsh_version),
    KEY idx_dsh_status_publish (dsh_status, publish_time),
    KEY idx_dsh_enabled_status (is_enabled, dsh_status, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='版本发布说明表(设置-版本情况)';
