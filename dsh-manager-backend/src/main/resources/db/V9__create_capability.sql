-- =====================================================================
-- 插件 / 技能分析 · 事件日志模型（v9，分表设计）
-- 插件与技能各自独立信息表 + 安装/调用事件按类型拆成不同表，
-- 避免单表数据量过大、查询低效；所有表名以 tbl_ 开头。
-- 客户端每次安装/卸载、每次调用各上报一条事件；分析接口实时聚合。
-- 所有列名均避开 MySQL 保留字：用 cap_ 前缀、client_id / client_ip 代替 client 等。
-- =====================================================================

-- 兼容旧表名（v7/v8 的 tbl_capability_* 与上一版的 capability_*）与新表名，保证重复执行幂等
DROP TABLE IF EXISTS tbl_capability_item;
DROP TABLE IF EXISTS tbl_capability_daily_stat;
DROP TABLE IF EXISTS tbl_capability_install_dist;
DROP TABLE IF EXISTS capability_info;
DROP TABLE IF EXISTS capability_install_log;
DROP TABLE IF EXISTS capability_invoked_log;
DROP TABLE IF EXISTS capability_client_usage;
DROP TABLE IF EXISTS tbl_plugin_info;
DROP TABLE IF EXISTS tbl_skill_info;
DROP TABLE IF EXISTS tbl_plugin_install_log;
DROP TABLE IF EXISTS tbl_plugin_invoke_log;
DROP TABLE IF EXISTS tbl_skill_install_log;
DROP TABLE IF EXISTS tbl_skill_invoke_log;
DROP TABLE IF EXISTS tbl_plugin_client_usage;
DROP TABLE IF EXISTS tbl_skill_client_usage;

-- 1) 插件原信息（基础信息，全局共享，不按租户隔离）
CREATE TABLE tbl_plugin_info (
  id            BIGINT      NOT NULL AUTO_INCREMENT,
  cap_code      VARCHAR(64) NOT NULL,
  cap_name      VARCHAR(128) NOT NULL,
  cap_version   VARCHAR(32) NOT NULL DEFAULT '1.0.0',
  cap_description VARCHAR(500) DEFAULT NULL,
  cap_icon      VARCHAR(500) DEFAULT NULL,
  cap_enabled   TINYINT     NOT NULL DEFAULT 1 COMMENT '1-启用 0-禁用',
  create_time   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_cap_code (cap_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='插件原信息（基础信息）';

-- 2) 技能原信息（基础信息，全局共享，不按租户隔离）
CREATE TABLE tbl_skill_info (
  id            BIGINT      NOT NULL AUTO_INCREMENT,
  cap_code      VARCHAR(64) NOT NULL,
  cap_name      VARCHAR(128) NOT NULL,
  cap_version   VARCHAR(32) NOT NULL DEFAULT '1.0.0',
  cap_description VARCHAR(500) DEFAULT NULL,
  cap_icon      VARCHAR(500) DEFAULT NULL,
  cap_enabled   TINYINT     NOT NULL DEFAULT 1 COMMENT '1-启用 0-禁用',
  create_time   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_cap_code (cap_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='技能原信息（基础信息）';

-- 3) 插件安装事件日志：每次安装/卸载上报一条
CREATE TABLE tbl_plugin_install_log (
  id            BIGINT      NOT NULL AUTO_INCREMENT,
  message_id    VARCHAR(64) DEFAULT NULL COMMENT '埋点 messageId（幂等键；直传接口为 NULL）',
  cap_code      VARCHAR(64) NOT NULL,
  cap_version   VARCHAR(32) DEFAULT NULL COMMENT '上报时的版本快照',
  -- 租户ID：与 tbl_client_session_report.tenant_id 同名同义（未上报时落 ''，不落 NULL）
  tenant_id     VARCHAR(64) DEFAULT '' COMMENT '租户ID',
  user_id       VARCHAR(64) DEFAULT NULL,
  user_name     VARCHAR(128) DEFAULT NULL,
  client_id     VARCHAR(128) NOT NULL,
  client_ip     VARCHAR(64) NOT NULL,
  profile       VARCHAR(64) NOT NULL DEFAULT '' COMMENT 'dsh 环境（Profile 名，如 web；空=未指定）',
  ins_op        TINYINT     NOT NULL DEFAULT 1 COMMENT '1-安装 0-卸载',
  install_status TINYINT    NOT NULL DEFAULT 1 COMMENT '1-成功 0-失败',
  install_time  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  uninstall_time DATETIME    DEFAULT NULL,
  create_time   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  stat_date DATE GENERATED ALWAYS AS (DATE(install_time)) STORED,
  PRIMARY KEY (id),
  UNIQUE KEY uk_msg_id (message_id),
  KEY idx_tenant_id  (tenant_id),
  KEY idx_client_id  (client_id),
  KEY idx_user_id    (user_id),
  -- 时间范围驱动（趋势 / 概览 / 成功率）：裸列范围扫描，禁止在 SQL 里对 install_time 套 DATE()
  KEY idx_time_op    (install_time, ins_op, install_status),
  -- 按能力项分组（明细 / 分布 / 单条详情）
  KEY idx_cap_time   (cap_code, install_time, ins_op, install_status),
  KEY idx_stat_date (stat_date, ins_op, install_status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='插件安装事件日志';

-- 4) 插件调用事件日志：每次调用上报一条
CREATE TABLE tbl_plugin_invoke_log (
  id            BIGINT      NOT NULL AUTO_INCREMENT,
  message_id    VARCHAR(64) DEFAULT NULL COMMENT '埋点 messageId（幂等键；直传接口为 NULL）',
  cap_code      VARCHAR(64) NOT NULL,
  cap_version   VARCHAR(32) DEFAULT NULL COMMENT '上报时的版本快照',
  -- 租户ID：与 tbl_client_session_report.tenant_id 同名同义（未上报时落 ''，不落 NULL）
  tenant_id     VARCHAR(64) DEFAULT '' COMMENT '租户ID',
  user_id       VARCHAR(64) DEFAULT NULL,
  user_name     VARCHAR(128) DEFAULT NULL,
  client_id     VARCHAR(128) NOT NULL,
  client_ip     VARCHAR(64) NOT NULL,
  profile       VARCHAR(64) NOT NULL DEFAULT '' COMMENT 'dsh 环境（Profile 名，如 web；空=未指定）',
  invoke_status TINYINT     NOT NULL DEFAULT 1 COMMENT '1-成功 0-失败',
  duration_ms   INT         DEFAULT NULL,
  response_code VARCHAR(16) DEFAULT NULL,
  invoke_time   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  create_time   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  stat_date DATE GENERATED ALWAYS AS (DATE(invoke_time)) STORED,
  PRIMARY KEY (id),
  UNIQUE KEY uk_msg_id (message_id),
  KEY idx_tenant_id  (tenant_id),
  KEY idx_client_id  (client_id),
  KEY idx_user_id    (user_id),
  KEY idx_time_st    (invoke_time, invoke_status),
  KEY idx_cap_time   (cap_code, invoke_time, invoke_status),
  KEY idx_stat_date (stat_date, invoke_status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='插件调用事件日志';

-- 5) 技能安装事件日志：每次安装/卸载上报一条
CREATE TABLE tbl_skill_install_log (
  id            BIGINT      NOT NULL AUTO_INCREMENT,
  message_id    VARCHAR(64) DEFAULT NULL COMMENT '埋点 messageId（幂等键；直传接口为 NULL）',
  cap_code      VARCHAR(64) NOT NULL,
  cap_version   VARCHAR(32) DEFAULT NULL COMMENT '上报时的版本快照',
  -- 租户ID：与 tbl_client_session_report.tenant_id 同名同义（未上报时落 ''，不落 NULL）
  tenant_id     VARCHAR(64) DEFAULT '' COMMENT '租户ID',
  user_id       VARCHAR(64) DEFAULT NULL,
  user_name     VARCHAR(128) DEFAULT NULL,
  client_id     VARCHAR(128) NOT NULL,
  client_ip     VARCHAR(64) NOT NULL,
  profile       VARCHAR(64) NOT NULL DEFAULT '' COMMENT 'dsh 环境（Profile 名，如 web；空=未指定）',
  ins_op        TINYINT     NOT NULL DEFAULT 1 COMMENT '1-安装 0-卸载',
  install_status TINYINT    NOT NULL DEFAULT 1 COMMENT '1-成功 0-失败',
  install_time  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  uninstall_time DATETIME    DEFAULT NULL,
  create_time   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  stat_date DATE GENERATED ALWAYS AS (DATE(install_time)) STORED,
  PRIMARY KEY (id),
  UNIQUE KEY uk_msg_id (message_id),
  KEY idx_tenant_id  (tenant_id),
  KEY idx_client_id  (client_id),
  KEY idx_user_id    (user_id),
  -- 时间范围驱动（趋势 / 概览 / 成功率）：裸列范围扫描，禁止在 SQL 里对 install_time 套 DATE()
  KEY idx_time_op    (install_time, ins_op, install_status),
  -- 按能力项分组（明细 / 分布 / 单条详情）
  KEY idx_cap_time   (cap_code, install_time, ins_op, install_status),
  KEY idx_stat_date (stat_date, ins_op, install_status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='技能安装事件日志';

-- 6) 技能调用事件日志：每次调用上报一条
CREATE TABLE tbl_skill_invoke_log (
  id            BIGINT      NOT NULL AUTO_INCREMENT,
  message_id    VARCHAR(64) DEFAULT NULL COMMENT '埋点 messageId（幂等键；直传接口为 NULL）',
  cap_code      VARCHAR(64) NOT NULL,
  cap_version   VARCHAR(32) DEFAULT NULL COMMENT '上报时的版本快照',
  -- 租户ID：与 tbl_client_session_report.tenant_id 同名同义（未上报时落 ''，不落 NULL）
  tenant_id     VARCHAR(64) DEFAULT '' COMMENT '租户ID',
  user_id       VARCHAR(64) DEFAULT NULL,
  user_name     VARCHAR(128) DEFAULT NULL,
  client_id     VARCHAR(128) NOT NULL,
  client_ip     VARCHAR(64) NOT NULL,
  profile       VARCHAR(64) NOT NULL DEFAULT '' COMMENT 'dsh 环境（Profile 名，如 web；空=未指定）',
  invoke_status TINYINT     NOT NULL DEFAULT 1 COMMENT '1-成功 0-失败',
  duration_ms   INT         DEFAULT NULL,
  response_code VARCHAR(16) DEFAULT NULL,
  invoke_time   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  create_time   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  stat_date DATE GENERATED ALWAYS AS (DATE(invoke_time)) STORED,
  PRIMARY KEY (id),
  UNIQUE KEY uk_msg_id (message_id),
  KEY idx_tenant_id  (tenant_id),
  KEY idx_client_id  (client_id),
  KEY idx_user_id    (user_id),
  KEY idx_time_st    (invoke_time, invoke_status),
  KEY idx_cap_time   (cap_code, invoke_time, invoke_status),
  KEY idx_stat_date (stat_date, invoke_status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='技能调用事件日志';

-- 7) 插件客户端当前在用/调用快照（upload/used 与 upload/called 写入）
CREATE TABLE tbl_plugin_client_usage (
  id              BIGINT      NOT NULL AUTO_INCREMENT,
  cap_code        VARCHAR(64) NOT NULL,
  cap_version     VARCHAR(32) DEFAULT NULL,
  tenant_id       VARCHAR(64) DEFAULT '' COMMENT '租户ID',
  user_id         VARCHAR(64) DEFAULT NULL,
  user_name       VARCHAR(128) DEFAULT NULL,
  client_id       VARCHAR(128) NOT NULL,
  client_ip       VARCHAR(64) NOT NULL,
  profile         VARCHAR(64) NOT NULL DEFAULT '' COMMENT 'dsh 环境（Profile 名，如 web；空=未指定）',
  is_used         TINYINT     NOT NULL DEFAULT 0 COMMENT '当前是否在使用(已装/启用)',
  is_called       TINYINT     NOT NULL DEFAULT 0 COMMENT '当前是否在调用',
  last_active_time DATETIME   DEFAULT NULL,
  create_time     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_client_cap (client_id, profile, cap_code),
  KEY idx_user_id (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='插件客户端当前在用/调用快照';

-- 8) 技能客户端当前在用/调用快照（upload/used 与 upload/called 写入）
CREATE TABLE tbl_skill_client_usage (
  id              BIGINT      NOT NULL AUTO_INCREMENT,
  cap_code        VARCHAR(64) NOT NULL,
  cap_version     VARCHAR(32) DEFAULT NULL,
  tenant_id       VARCHAR(64) DEFAULT '' COMMENT '租户ID',
  user_id         VARCHAR(64) DEFAULT NULL,
  user_name       VARCHAR(128) DEFAULT NULL,
  client_id       VARCHAR(128) NOT NULL,
  client_ip       VARCHAR(64) NOT NULL,
  profile         VARCHAR(64) NOT NULL DEFAULT '' COMMENT 'dsh 环境（Profile 名，如 web；空=未指定）',
  is_used         TINYINT     NOT NULL DEFAULT 0 COMMENT '当前是否在使用(已装/启用)',
  is_called       TINYINT     NOT NULL DEFAULT 0 COMMENT '当前是否在调用',
  last_active_time DATETIME   DEFAULT NULL,
  create_time     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_client_cap (client_id, profile, cap_code),
  KEY idx_user_id (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='技能客户端当前在用/调用快照';
