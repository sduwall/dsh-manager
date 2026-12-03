-- V45：人员分组（批量操作的选取单位，不参与鉴权）。
--
-- 分组只解决「一次对一群人做同一件事」：统一停用、统一追加角色、按组导出。
-- 权限仍然只由角色/权限点决定，进组不会带来任何隐含授权。
--
-- 幂等：CREATE TABLE IF NOT EXISTS。

CREATE TABLE IF NOT EXISTS `tbl_user_group` (
  `id`          bigint(20)   NOT NULL AUTO_INCREMENT COMMENT '主键',
  `group_code`  varchar(32)  NOT NULL COMMENT '分组编码（唯一）',
  `group_name`  varchar(64)  NOT NULL COMMENT '分组名称',
  `description` varchar(200) NOT NULL DEFAULT '' COMMENT '说明',
  `sort_order`  int(11)      NOT NULL DEFAULT 100 COMMENT '排序（小的在前）',
  `create_time` datetime     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_group_code` (`group_code`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '人员分组';

CREATE TABLE IF NOT EXISTS `tbl_user_group_member` (
  `group_id` bigint(20)   NOT NULL COMMENT '分组 id',
  `sub`      varchar(128) NOT NULL COMMENT '用户 OIDC sub',
  PRIMARY KEY (`group_id`, `sub`),
  KEY `idx_member_sub` (`sub`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '分组成员';
