-- V56: 用户-角色授权到期时间 + OIDC 令牌时长入库可配
--
-- 背景：
--   1) 此前 tbl_oidc_user_role 只有 create_time，授予的角色永久有效，无法做
--      “临时授权 / 到期自动收回”。新增 expire_time：NULL=永久；到期后 IdP 签发
--      令牌、后端权限/菜单计算均按 NOW() 过滤。记录保留不物理删除，便于审计与续期。
--   2) OIDC 各令牌时长此前写死在 dsh-oidc-sso/application.yml，调整需重启。
--      现将 5 个时长种子写入通用配置表 tbl_dict（块「鉴权与安全」），IdP 运行时
--      读取：DB 有合法值优先，缺失/非法/表不可用时回退 yml 默认值。
--
-- 【幂等】MySQL 5.7 无 ADD COLUMN IF NOT EXISTS，用 information_schema + PREPARE；
--   种子用 INSERT ... WHERE NOT EXISTS，重复执行不覆盖运营改过的值。
--   动态 DDL 字符串内不含分号，Spring ScriptUtils 按 ';' 切分不会截断。

-- ===== 1. 用户-角色关联增加到期时间 =====

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_oidc_user_role' AND COLUMN_NAME = 'expire_time'),
  'SELECT 1',
  'ALTER TABLE `tbl_oidc_user_role` ADD COLUMN `expire_time` datetime DEFAULT NULL COMMENT ''角色授权到期时间；NULL=永久，到期后签发令牌与权限/菜单计算按 NOW() 过滤；保留行以便续期与审计'' AFTER `role_code`'
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

-- 到期过滤走 (sub, expire_time) 索引；主键已是 (sub, role_code)，这里补一个以 expire_time 收尾的索引。
SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.STATISTICS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_oidc_user_role' AND INDEX_NAME = 'idx_oidc_ur_expire'),
  'SELECT 1',
  'CREATE INDEX `idx_oidc_ur_expire` ON `tbl_oidc_user_role` (`sub`, `expire_time`)'
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

-- ===== 2. OIDC 令牌时长种子（单位：秒；默认值与 dsh-oidc-sso/application.yml 一致）=====
-- 仅在配置项缺失时插入；运营在「通用配置 → 鉴权与安全」修改后不被重跑覆盖。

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
