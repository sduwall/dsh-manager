-- V52：新增「最大每页条数」配置项（默认 100）
--
-- 背景：单页条数的上限原先是后端写死的 100。现在改成可配置项：
--       PageQuery 校验时读 PageSizePolicy，后者随配置快照刷新，所以改完各节点即时生效。
-- 说明：这项决定所有列表接口单次最多返回多少行，页面改动时会要求二次确认；
--       候选档位清单（pageSize）里的值不能超过它。
INSERT INTO `tbl_dict` (`dict_type_code`,`dict_value`,`dict_type_name`,`crt_usr`,`create_time`,`update_time`,`deleted`)
SELECT 'maxPageSize','100','列表与刷新','system',NOW(),NOW(),0 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `tbl_dict` WHERE `dict_type_code`='maxPageSize' AND `deleted`=0);
