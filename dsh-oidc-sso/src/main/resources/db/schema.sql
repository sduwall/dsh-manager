-- dsh-oidc-sso 建表脚本
-- 适用 MySQL 5.7.28（utf8mb4 / utf8mb4_general_ci，不用 8.x 语法）
-- spring.sql.init.mode=always 每次启动都会重跑，故必须完全幂等：
--   只用 CREATE TABLE IF NOT EXISTS；种子一律 INSERT IGNORE；禁止 ON DUPLICATE KEY UPDATE；
--   老库补列请用 information_schema + PREPARE 条件式 ALTER，字符串内不要放分号。
-- 列名避开 MySQL 保留字（is_enabled / is_used / is_revoked / is_active / is_pkce_required）。

CREATE TABLE IF NOT EXISTS `tbl_oidc_user` (
  `sub` varchar(64) NOT NULL COMMENT 'OIDC subject，稳定不变的用户标识',
  `username` varchar(64) NOT NULL COMMENT '登录名',
  `password_hash` varchar(255) NOT NULL COMMENT 'pbkdf2$iterations$salt$hash',
  `display_name` varchar(128) DEFAULT NULL COMMENT '真实姓名 / 显示名',
  `email` varchar(128) DEFAULT NULL,
  `is_enabled` tinyint(4) NOT NULL DEFAULT '1',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`sub`),
  UNIQUE KEY `uk_oidc_username` (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='OIDC 用户目录';

CREATE TABLE IF NOT EXISTS `tbl_oidc_client` (
  `client_id` varchar(64) NOT NULL,
  `redirect_uris` varchar(1000) NOT NULL COMMENT '逗号分隔，精确匹配；{port} 表示允许任意回环端口',
  `scopes` varchar(255) NOT NULL DEFAULT 'openid profile email',
  `is_pkce_required` tinyint(4) NOT NULL DEFAULT '1',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`client_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='OIDC 客户端注册（public client，强制 PKCE）';

INSERT IGNORE INTO `tbl_oidc_client` (`client_id`, `redirect_uris`, `scopes`, `is_pkce_required`) VALUES
('dsh-manager-console', 'http://127.0.0.1:5173/oidc/callback', 'openid profile email', 1),
('wall-harness-desk', 'http://127.0.0.1:{port}/oauth/callback', 'openid profile email', 1);

CREATE TABLE IF NOT EXISTS `tbl_oidc_auth_code` (
  `code` varchar(128) NOT NULL,
  `client_id` varchar(64) NOT NULL,
  `sub` varchar(64) NOT NULL,
  `redirect_uri` varchar(512) NOT NULL,
  `scope` varchar(255) DEFAULT NULL,
  `nonce` varchar(255) DEFAULT NULL,
  `code_challenge` varchar(128) NOT NULL,
  `expires_at` bigint(20) NOT NULL COMMENT 'epoch seconds',
  `auth_time` bigint(20) NOT NULL DEFAULT '0' COMMENT '用户实际认证时间',
  `is_used` tinyint(4) NOT NULL DEFAULT '0',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`code`),
  KEY `idx_oidc_code_exp` (`expires_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='一次性授权码';

CREATE TABLE IF NOT EXISTS `tbl_oidc_refresh_token` (
  `token_hash` char(64) NOT NULL COMMENT '令牌明文的 SHA-256，明文不落库',
  `sub` varchar(64) NOT NULL,
  `client_id` varchar(64) NOT NULL,
  `scope` varchar(255) DEFAULT NULL,
  `expires_at` bigint(20) NOT NULL,
  `is_revoked` tinyint(4) NOT NULL DEFAULT '0',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`token_hash`),
  KEY `idx_oidc_refresh_sub` (`sub`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='刷新令牌（轮换制）';

CREATE TABLE IF NOT EXISTS `tbl_oidc_login_session` (
  `session_id` char(64) NOT NULL,
  `sub` varchar(64) NOT NULL,
  `auth_time` bigint(20) NOT NULL,
  `expires_at` bigint(20) NOT NULL,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`session_id`),
  KEY `idx_oidc_session_exp` (`expires_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='IdP 登录会话，支撑多客户端免密 SSO';

CREATE TABLE IF NOT EXISTS `tbl_oidc_signing_key` (
  `kid` varchar(64) NOT NULL,
  `private_der` text NOT NULL COMMENT 'PKCS8 DER 的 Base64',
  `public_der` text NOT NULL COMMENT 'X509 DER 的 Base64',
  `is_active` tinyint(4) NOT NULL DEFAULT '0',
  `created_at` bigint(20) NOT NULL,
  PRIMARY KEY (`kid`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='RS256 签名密钥，按 kid 支持轮换';
