-- V36：统一 dsh 适用区间上界口径。
--
-- V34 把配方区间写成 `>=0.2.2-rc.5 <0.2.3`，而服务端在「版本修正工单」里生成的
-- 建议区间按 npm caret 语义取下一个 minor（`>=0.2.2-rc.5 <0.3.0`）。两处口径不一致，
-- 会出现「管理员批准后写进去的区间又和配方自己声明的不一样」，预检结果也随之抖动。
-- 这里统一到 caret 语义（0.x 版本按 minor 收口）。
--
-- 幂等：只在仍为旧口径时更新。
UPDATE `tbl_recipe`
SET `dsh_version_range` = '>=0.2.2-rc.5 <0.3.0'
WHERE `dsh_version_range` = '>=0.2.2-rc.5 <0.2.3'
  AND `recipe_code` IN ('web-workbench', 'agent-team', 'voice-review', 'acp');

UPDATE `tbl_workspace`
SET `dsh_version_range` = '>=0.2.2-rc.5 <0.3.0'
WHERE `dsh_version_range` = '>=0.2.2-rc.5 <0.2.3';
