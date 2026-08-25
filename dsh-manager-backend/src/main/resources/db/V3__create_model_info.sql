-- =====================================================================
-- V3: 模型信息表 tbl_model_info
-- 支撑模型管理（显示模型ID ↔ 真实模型ID 映射 + 生效时间区间）
-- 说明：
--   1) effective_periods 存储"每天生效的小时区间"，格式为逗号分隔的
--      "startHour-endHour"（左闭右开，startHour 取 0~23，endHour 取 1~24），
--      如 "1-4,10-15" 表示每天 1:00~3:59 与 10:00~14:59 生效
--      （4 点、15 点起不生效）；为空表示全天生效。
--   2) is_enabled 为逻辑删除标记：1=有效，0=已删除；所有查询均带该条件。
--   3) 显示模型ID 在"未删除"范围内唯一（MySQL 唯一索引无法带条件，
--      故由服务端校验保证，未建唯一键以支持删除后重新添加同名模型）。
-- =====================================================================

DROP TABLE IF EXISTS tbl_model_info;

CREATE TABLE tbl_model_info (
    id                BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    display_model_id  VARCHAR(128) NOT NULL                COMMENT '显示模型ID(对外暴露给客户端)',
    real_model_id     VARCHAR(128) NOT NULL                COMMENT '真实模型ID(实际路由到的模型)',
    model_type        VARCHAR(32)  DEFAULT NULL            COMMENT '模型类型(如 文本/多模态)',
    effective_periods VARCHAR(255) DEFAULT NULL            COMMENT '生效时间区间(每天小时,左闭右开,逗号分隔如 1-4,10-15;空=全天)',
    remark            VARCHAR(512) DEFAULT NULL            COMMENT '备注',
    is_enabled        TINYINT(1)   NOT NULL DEFAULT 1      COMMENT '逻辑删除标记: 1=有效, 0=已删除',
    create_by         VARCHAR(64)  DEFAULT NULL            COMMENT '创建人',
    update_by         VARCHAR(64)  DEFAULT NULL            COMMENT '更新人',
    create_time       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间',
    update_time       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '记录更新时间',
    PRIMARY KEY (id),
    KEY idx_display_model_id (display_model_id),
    KEY idx_real_model_id (real_model_id),
    KEY idx_enabled_create (is_enabled, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='模型信息表(显示模型与真实模型映射)';
