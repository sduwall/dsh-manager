-- V39：菜单动态化。
--
-- 1) 菜单表补 icon 列：侧边栏改由后端按当前用户角色/权限下发，图标不能写死在前端。
-- 2) 审计日志从「资源分发」移出，作为独立一级菜单：审计是运维/合规视角，不属于资源分发。
--
-- 幂等：加列用 information_schema + PREPARE 条件式执行；UPDATE 可重复跑。

SET @has_icon = (SELECT COUNT(*) FROM information_schema.COLUMNS
                 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_oidc_menu' AND COLUMN_NAME = 'icon');
SET @ddl = IF(@has_icon = 0,
  'ALTER TABLE `tbl_oidc_menu` ADD COLUMN `icon` varchar(64) NOT NULL DEFAULT '''' AFTER `permission_code`',
  'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

UPDATE `tbl_oidc_menu` SET `icon` = 'Monitor'        WHERE `menu_code` = 'monitor';
UPDATE `tbl_oidc_menu` SET `icon` = 'Monitor'        WHERE `menu_code` = 'online';
UPDATE `tbl_oidc_menu` SET `icon` = 'Connection'     WHERE `menu_code` = 'centrifugo';
UPDATE `tbl_oidc_menu` SET `icon` = 'PieChart'       WHERE `menu_code` = 'version-stats';
UPDATE `tbl_oidc_menu` SET `icon` = 'Warning'        WHERE `menu_code` = 'exceptions';
UPDATE `tbl_oidc_menu` SET `icon` = 'DataLine'       WHERE `menu_code` = 'capability';
UPDATE `tbl_oidc_menu` SET `icon` = 'DataLine'       WHERE `menu_code` = 'capability-analysis';
UPDATE `tbl_oidc_menu` SET `icon` = 'Box'            WHERE `menu_code` = 'resource';
UPDATE `tbl_oidc_menu` SET `icon` = 'Cpu'            WHERE `menu_code` = 'models';
UPDATE `tbl_oidc_menu` SET `icon` = 'Box'            WHERE `menu_code` = 'plugins';
UPDATE `tbl_oidc_menu` SET `icon` = 'Box'            WHERE `menu_code` = 'recipes';
UPDATE `tbl_oidc_menu` SET `icon` = 'Box'            WHERE `menu_code` = 'workspaces';
UPDATE `tbl_oidc_menu` SET `icon` = 'Promotion'      WHERE `menu_code` = 'releases';
UPDATE `tbl_oidc_menu` SET `icon` = 'CircleCheck'    WHERE `menu_code` = 'compat-fixes';
UPDATE `tbl_oidc_menu` SET `icon` = 'ChatDotRound'   WHERE `menu_code` = 'operation';
UPDATE `tbl_oidc_menu` SET `icon` = 'ChatDotRound'   WHERE `menu_code` = 'feedback';
UPDATE `tbl_oidc_menu` SET `icon` = 'ChatLineRound'  WHERE `menu_code` = 'feedback-conversations';
UPDATE `tbl_oidc_menu` SET `icon` = 'Setting'        WHERE `menu_code` = 'system';
UPDATE `tbl_oidc_menu` SET `icon` = 'Setting'        WHERE `menu_code` = 'general-config';
UPDATE `tbl_oidc_menu` SET `icon` = 'Timer'          WHERE `menu_code` = 'rate-limit-config';
UPDATE `tbl_oidc_menu` SET `icon` = 'Aim'            WHERE `menu_code` = 'track-config';
UPDATE `tbl_oidc_menu` SET `icon` = 'UserFilled'     WHERE `menu_code` = 'users';
UPDATE `tbl_oidc_menu` SET `icon` = 'Tickets'        WHERE `menu_code` = 'audit-logs';

-- 审计日志改为一级菜单（parent_code 置空、menu_path 改为自身、排序排到系统配置之后）。
UPDATE `tbl_oidc_menu`
   SET `parent_code` = NULL, `menu_path` = 'audit-logs', `route_path` = '/audit-logs',
       `permission_code` = 'audit:log:view', `sort_order` = 60
 WHERE `menu_code` = 'audit-logs';

-- 角色-菜单关联保持不变（ADMIN / SYSTEM_CONFIG 已绑定），一级化不影响可见性。
