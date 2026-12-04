-- V51：列表「每页条数」改成候选清单（默认 10,20,50,100）
--
-- 背景：一屏 100 条可读性差，列表默认改成 10 条。这里存的是「候选行数清单」，
--       各页「每页条数」下拉直接按它展示；管理员往清单里加一档（如 30），
--       各页下拉就多一个可选值。第一个值同时是默认每页条数。
-- 口径：只把仍是旧单值（20 或 10）的行改写成清单，管理员手改成其他值的保持不动；
--       该行缺失时由 GeneralSettingService.FALLBACK 兜底为 10,20,50,100。
UPDATE `tbl_dict`
SET `dict_value` = '10,20,50,100',
    `update_time` = NOW()
WHERE `dict_type_code` = 'pageSize'
  AND `dict_type_name` = '列表与刷新'
  AND `dict_value` IN ('10', '20')
  AND `deleted` = 0;
