-- =====================================================================
-- 增量：把 AuthFilter 的匿名放行清单迁到「通用配置」表（tbl_dict）
-- 日期：2026-11-15
--
-- 背景：此前放行清单一度由 application.yml 的 security.auth.permit-all-paths 提供，
--   改配置需要重启服务。现改为运行时读 tbl_dict 的 authPermitAllPaths，
--   管控端「通用配置 → 鉴权与安全」保存后由版本探测 / Redis 广播即时刷新各节点快照。
--
-- 执行方式（存量库；全新库直接跑 all_tables.sql 即可）：
--   mysql --default-character-set=utf8mb4 -uroot -p testdb \
--     < external_docs/sql/20261115/auth_permit_all_setting.sql
--
-- 前置：tbl_dict / tbl_dict_version / tbl_dict_his 已存在（V16、V17）。
-- 【幂等铁律】重复执行不新增行、不覆盖运营在管控端保存过的清单、不重复自增版本号。
--   只有真的插入了新行才 +1 版本并写一条 INSERT 历史；否则全部退化为 0 行变更。
-- 【集群生效】手工 SQL 不会发 Redis 广播，其它节点靠 15s 版本探测 + 随机抖动收敛；
--   本次新增了 INSERT 历史，GeneralSettingService 会识别为结构性变更并全量校对，
--   因此不会等到 10 分钟的全量同步周期。之后在管控端改值则是 Pub/Sub 毫秒级广播。
-- MySQL 5.7 兼容：无 CTE / 窗口函数 / ADD INDEX IF NOT EXISTS。
-- =====================================================================

-- 1) 新增配置项：默认只放行匿名注册（与改造前 yml 的默认值一致）
INSERT INTO `tbl_dict` (`dict_type_code`,`dict_value`,`dict_type_name`,`crt_usr`,`create_time`,`update_time`,`deleted`)
SELECT 'authPermitAllPaths','/api/v1/auth/register','鉴权与安全','system',NOW(),NOW(),0 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `tbl_dict`
                  WHERE `dict_type_name`='鉴权与安全' AND `dict_type_code`='authPermitAllPaths' AND `deleted`=0);

-- 记住本次是否真的插入了行，供下面两条语句判断是否要推动版本。
SET @permit_rows = ROW_COUNT();

-- 2) 让其它节点感知「配置表变了」：只有新增行时才自增全局版本号
UPDATE `tbl_dict_version`
SET `version` = `version` + 1, `update_time` = NOW()
WHERE `id` = 1 AND @permit_rows > 0;

-- 3) 写一条结构变更历史：增量同步见到非 UPDATE/ROLLBACK 的 operation 会走全量校对，
--    从而拿到新行；同时管控端「变更历史」里也能看到这次升级。
INSERT INTO `tbl_dict_his`
  (`version`,`dict_id`,`dict_type_code`,`dict_type_name`,`old_value`,`new_value`,`operation`,`upt_usr`,`create_time`)
SELECT v.`version`, d.`id`, d.`dict_type_code`, d.`dict_type_name`,
       NULL, d.`dict_value`, 'INSERT', 'system', NOW()
FROM `tbl_dict_version` v
JOIN `tbl_dict` d
  ON d.`dict_type_code`='authPermitAllPaths' AND d.`dict_type_name`='鉴权与安全' AND d.`deleted`=0
WHERE v.`id` = 1 AND @permit_rows > 0;

-- 4) 执行后核对：应只有一行有效配置，值为逗号分隔的 Ant 路径清单
SELECT `id`,`dict_type_code`,`dict_value`,`dict_type_name`,`deleted`
FROM `tbl_dict`
WHERE `dict_type_code`='authPermitAllPaths';
