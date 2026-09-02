-- =====================================================================
-- 插件 / 技能分析 · 事件日志模型（v9）
-- 取代旧版 tbl_capability_item / tbl_capability_daily_stat / tbl_capability_install_dist。
-- 客户端每次安装/卸载、每次调用各上报一条事件；分析接口实时聚合。
-- 所有列名均避开 MySQL 保留字：用 cap_ 前缀、cap_kind 代替 type、
--   install_status 代替 status、client_id / client_ip 代替 client 等。
-- =====================================================================

-- 兼容旧表名（v7/v8）与新表名，保证重复执行幂等
DROP TABLE IF EXISTS tbl_capability_item;
DROP TABLE IF EXISTS tbl_capability_daily_stat;
DROP TABLE IF EXISTS tbl_capability_install_dist;
DROP TABLE IF EXISTS capability_info;
DROP TABLE IF EXISTS capability_install_log;
DROP TABLE IF EXISTS capability_invoked_log;
DROP TABLE IF EXISTS capability_client_usage;

-- 1) 插件/技能目录（基础信息，全局共享，不按租户隔离）
CREATE TABLE capability_info (
  id            BIGINT      NOT NULL AUTO_INCREMENT,
  cap_code      VARCHAR(64) NOT NULL,
  cap_name      VARCHAR(128) NOT NULL,
  cap_kind      TINYINT     NOT NULL DEFAULT 1 COMMENT '1-插件 2-技能',
  cap_version   VARCHAR(32) NOT NULL DEFAULT '1.0.0',
  cap_description VARCHAR(500) DEFAULT NULL,
  cap_icon      VARCHAR(500) DEFAULT NULL,
  cap_enabled   TINYINT     NOT NULL DEFAULT 1 COMMENT '1-启用 0-禁用',
  create_time   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_cap_code (cap_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='插件/技能目录（基础信息）';

-- 2) 安装事件日志：每次安装/卸载上报一条
CREATE TABLE capability_install_log (
  id            BIGINT      NOT NULL AUTO_INCREMENT,
  cap_code      VARCHAR(64) NOT NULL,
  cap_kind      TINYINT     NOT NULL DEFAULT 1,
  tenant        VARCHAR(64) DEFAULT '',
  user_id       VARCHAR(64) DEFAULT NULL,
  user_name     VARCHAR(128) DEFAULT NULL,
  client_id     VARCHAR(128) NOT NULL,
  client_ip     VARCHAR(64) NOT NULL,
  ins_op        TINYINT     NOT NULL DEFAULT 1 COMMENT '1-安装 0-卸载',
  install_status TINYINT    NOT NULL DEFAULT 1 COMMENT '1-成功 0-失败',
  install_time  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  uninstall_time DATETIME    DEFAULT NULL,
  create_time   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_cap_code   (cap_code),
  KEY idx_cap_kind   (cap_kind),
  KEY idx_tenant     (tenant),
  KEY idx_client_id  (client_id),
  KEY idx_user_id    (user_id),
  KEY idx_install_time (install_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='插件/技能安装事件日志';

-- 3) 调用事件日志：每次调用上报一条
CREATE TABLE capability_invoked_log (
  id            BIGINT      NOT NULL AUTO_INCREMENT,
  cap_code      VARCHAR(64) NOT NULL,
  cap_kind      TINYINT     NOT NULL DEFAULT 1,
  tenant        VARCHAR(64) DEFAULT '',
  user_id       VARCHAR(64) DEFAULT NULL,
  user_name     VARCHAR(128) DEFAULT NULL,
  client_id     VARCHAR(128) NOT NULL,
  client_ip     VARCHAR(64) NOT NULL,
  invoke_status TINYINT     NOT NULL DEFAULT 1 COMMENT '1-成功 0-失败',
  duration_ms   INT         DEFAULT NULL,
  response_code VARCHAR(16) DEFAULT NULL,
  invoke_time   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  create_time   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_cap_code   (cap_code),
  KEY idx_cap_kind   (cap_kind),
  KEY idx_tenant     (tenant),
  KEY idx_client_id  (client_id),
  KEY idx_user_id    (user_id),
  KEY idx_invoke_time (invoke_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='插件/技能调用事件日志';

-- 4) 客户端当前在用/调用快照（upload/used 与 upload/called 写入）
CREATE TABLE capability_client_usage (
  id              BIGINT      NOT NULL AUTO_INCREMENT,
  cap_code        VARCHAR(64) NOT NULL,
  cap_kind        TINYINT     NOT NULL DEFAULT 1,
  tenant          VARCHAR(64) DEFAULT '',
  user_id         VARCHAR(64) DEFAULT NULL,
  user_name       VARCHAR(128) DEFAULT NULL,
  client_id       VARCHAR(128) NOT NULL,
  client_ip       VARCHAR(64) NOT NULL,
  is_used         TINYINT     NOT NULL DEFAULT 0 COMMENT '当前是否在使用(已装/启用)',
  is_called       TINYINT     NOT NULL DEFAULT 0 COMMENT '当前是否在调用',
  last_active_time DATETIME   DEFAULT NULL,
  create_time     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_client_cap (client_id, cap_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户端当前在用/调用快照';
