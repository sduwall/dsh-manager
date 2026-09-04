-- 备份
DROP TABLE IF EXISTS tbl_release_note_bak_20260902;
CREATE TABLE tbl_release_note_bak_20260902 AS SELECT * FROM tbl_release_note;
DROP TABLE IF EXISTS tbl_feedback_bak_20260902;
CREATE TABLE tbl_feedback_bak_20260902 AS SELECT * FROM tbl_feedback;

-- release_note: 列改 dsh_ 前缀
ALTER TABLE tbl_release_note
  CHANGE COLUMN version    dsh_version    VARCHAR(32)  NOT NULL,
  CHANGE COLUMN title      dsh_title      VARCHAR(128) DEFAULT NULL,
  CHANGE COLUMN content_md dsh_content_md TEXT,
  CHANGE COLUMN status     dsh_status     VARCHAR(16)  NOT NULL DEFAULT 'DRAFT';

-- feedback: 列改 dsh_ 前缀 + 补齐业务字段
ALTER TABLE tbl_feedback
  CHANGE COLUMN content dsh_content VARCHAR(1000) DEFAULT NULL,
  CHANGE COLUMN contact dsh_contact VARCHAR(64)   DEFAULT NULL,
  CHANGE COLUMN source  dsh_source  VARCHAR(16)   NOT NULL DEFAULT 'WEB',
  CHANGE COLUMN ip      dsh_ip      VARCHAR(64)   DEFAULT NULL,
  CHANGE COLUMN status  dsh_status  VARCHAR(16)   NOT NULL DEFAULT 'PENDING',
  ADD COLUMN user_id    VARCHAR(64)  DEFAULT NULL AFTER fingerprint,
  ADD COLUMN user_name  VARCHAR(128) DEFAULT NULL AFTER user_id,
  ADD COLUMN department VARCHAR(128) DEFAULT NULL AFTER user_name,
  ADD COLUMN tenant_id  VARCHAR(64)  DEFAULT NULL AFTER department;
