-- =====================================================================
-- V26: 意见反馈增强——反馈类型 / 严重程度 / 模块定位 + 截图附件
-- 说明：
--   1) tbl_feedback 增加三个展示与筛选维度：
--      dsh_feedback_type  反馈类型（ISSUE 问题反馈 / SUGGESTION 功能建议 /
--                         EXPERIENCE 体验优化 / OTHER 其他）
--      dsh_severity       严重程度（MINOR 轻微 / NORMAL 一般 / MAJOR 严重 / BLOCKER 阻塞）
--      module_path        模块/页面定位（用户填写发生问题的功能页面）
--   2) 新建 tbl_feedback_attachment 存截图元信息，文件本体落本地磁盘
--      （./data/feedback-attachments/<yyyyMMdd>/<uuid>.<ext>），DB 只记相对路径，
--      不存 BLOB；idx_feedback_id 支撑详情按反馈批量取图，无 N+1。
--   3) 新增列全部允许 NULL，历史数据（V5 之前的反馈）不受影响，展示时兜底为空。
-- =====================================================================

ALTER TABLE tbl_feedback
    ADD COLUMN dsh_feedback_type VARCHAR(24) DEFAULT NULL COMMENT '反馈类型: ISSUE问题/SUGGESTION建议/EXPERIENCE体验/OTHER其他' AFTER issue_types,
    ADD COLUMN dsh_severity      VARCHAR(16) DEFAULT NULL COMMENT '严重程度: MINOR轻微/NORMAL一般/MAJOR严重/BLOCKER阻塞' AFTER dsh_feedback_type,
    ADD COLUMN module_path       VARCHAR(128) DEFAULT NULL COMMENT '模块/页面定位(用户填写发生问题的功能页面)' AFTER dsh_severity;

CREATE TABLE IF NOT EXISTS tbl_feedback_attachment (
    id           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    feedback_id  BIGINT       NOT NULL                COMMENT '所属反馈ID',
    user_id      VARCHAR(64)  DEFAULT NULL            COMMENT '上传者OIDC sub',
    file_name    VARCHAR(255) NOT NULL                COMMENT '原始文件名(展示用)',
    storage_path VARCHAR(512) NOT NULL                COMMENT '磁盘相对路径(相对附件根目录)',
    content_type VARCHAR(64)  DEFAULT NULL            COMMENT 'MIME类型',
    file_size    BIGINT       NOT NULL DEFAULT 0      COMMENT '文件字节数',
    create_time  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '上传时间',
    PRIMARY KEY (id),
    KEY idx_feedback_id (feedback_id),
    KEY idx_user_id (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='意见反馈截图附件(文件落磁盘, DB存元信息)';
