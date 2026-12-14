-- 20261214: 用户-角色授权到期 + OIDC 令牌时长入库可配
--
-- 适用：未启用 Flyway、按 external_docs/sql 手工建库/升级的环境。
-- 已启用 Flyway 的环境由 V56__user_role_expire_and_oidc_ttl.sql 自动执行，无需重复。
-- 幂等：MySQL 5.7 用 information_schema + PREPARE 条件加列；种子用 NOT EXISTS，
--       重复执行不覆盖运营改过的值。
--
-- 1) tbl_oidc_user_role.expire_time：NULL=永久；到期后 IdP 签发令牌、后端权限/菜单
--    计算按 NOW() 过滤。记录保留，便于审计与续期。
-- 2) tbl_dict 增加 5 个 OIDC TTL（秒），IdP 运行时 DB 优先、缺失/非法回退 yml 默认。

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_oidc_user_role' AND COLUMN_NAME = 'expire_time'),
  'SELECT 1',
  'ALTER TABLE `tbl_oidc_user_role` ADD COLUMN `expire_time` datetime DEFAULT NULL COMMENT ''角色授权到期时间；NULL=永久，到期后签发令牌与权限/菜单计算按 NOW() 过滤；保留行以便续期与审计'' AFTER `role_code`'
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.STATISTICS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_oidc_user_role' AND INDEX_NAME = 'idx_oidc_ur_expire'),
  'SELECT 1',
  'CREATE INDEX `idx_oidc_ur_expire` ON `tbl_oidc_user_role` (`sub`, `expire_time`)'
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

INSERT INTO `tbl_dict` (`dict_type_code`,`dict_value`,`dict_type_name`,`crt_usr`,`create_time`,`update_time`,`deleted`)
SELECT 'oidcAccessTokenTtl','3600','鉴权与安全','system',NOW(),NOW(),0 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `tbl_dict` WHERE `dict_type_name`='鉴权与安全' AND `dict_type_code`='oidcAccessTokenTtl' AND `deleted`=0);

INSERT INTO `tbl_dict` (`dict_type_code`,`dict_value`,`dict_type_name`,`crt_usr`,`create_time`,`update_time`,`deleted`)
SELECT 'oidcIdTokenTtl','3600','鉴权与安全','system',NOW(),NOW(),0 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `tbl_dict` WHERE `dict_type_name`='鉴权与安全' AND `dict_type_code`='oidcIdTokenTtl' AND `deleted`=0);

INSERT INTO `tbl_dict` (`dict_type_code`,`dict_value`,`dict_type_name`,`crt_usr`,`create_time`,`update_time`,`deleted`)
SELECT 'oidcRefreshTokenTtl','2592000','鉴权与安全','system',NOW(),NOW(),0 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `tbl_dict` WHERE `dict_type_name`='鉴权与安全' AND `dict_type_code`='oidcRefreshTokenTtl' AND `deleted`=0);

INSERT INTO `tbl_dict` (`dict_type_code`,`dict_value`,`dict_type_name`,`crt_usr`,`create_time`,`update_time`,`deleted`)
SELECT 'oidcCodeTtl','300','鉴权与安全','system',NOW(),NOW(),0 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `tbl_dict` WHERE `dict_type_name`='鉴权与安全' AND `dict_type_code`='oidcCodeTtl' AND `deleted`=0);

INSERT INTO `tbl_dict` (`dict_type_code`,`dict_value`,`dict_type_name`,`crt_usr`,`create_time`,`update_time`,`deleted`)
SELECT 'oidcSessionTtl','43200','鉴权与安全','system',NOW(),NOW(),0 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `tbl_dict` WHERE `dict_type_name`='鉴权与安全' AND `dict_type_code`='oidcSessionTtl' AND `deleted`=0);
