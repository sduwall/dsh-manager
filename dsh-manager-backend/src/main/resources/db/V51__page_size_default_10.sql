-- V51：列表默认每页 10 条（原来是 20）
--
-- 背景：100 条一屏可读性太差，列表默认改成 10 条，下拉给 10 / 20 / 50 / 100 四档，上限 100
--       （后端 PageQuery.MAX_SIZE 与下面的档位保持一致）。
-- 口径：只改仍是旧默认值 20 的行，管理员已经手改成别的值的保持不动；没有该行时由
--       GeneralSettingService.FALLBACK 兜底为 10，无需补种。
UPDATE `tbl_dict`
SET `dict_value` = '10',
    `update_time` = NOW()
WHERE `dict_type_code` = 'pageSize'
  AND `dict_type_name` = '列表与刷新'
  AND `dict_value` = '20'
  AND `deleted` = 0;
