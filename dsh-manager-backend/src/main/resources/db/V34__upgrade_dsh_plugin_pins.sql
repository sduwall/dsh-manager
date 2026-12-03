-- V34：把配方里的插件 pin 从 0.2.0-rc.2 升到当前 dsh 运行时（0.2.2-rc.5），并同步配方区间。
--
-- 背景：机器上的 dsh 运行时已是 0.2.2-rc.5，而配方仍 pin 0.2.0-rc.2。dsh 安装时会比对
--       包内 package.json 对 @deepseek-ai/dsh-shell-env / dsh-system-prompt 的声明，
--       版本不一致直接 `installation rejected`，配方广场因此一直装不上。
--       逐个包做 allow-version 豁免不现实（一条依赖链有几十个包，且 allow-version 一次只收一个）。
--
-- 【幂等性】REPLACE / LIKE 只在仍指向旧版本时命中，重复执行无副作用。

UPDATE tbl_profile_asset
SET spec = REPLACE(spec, '@0.2.0-rc.2', '@0.2.2-rc.5')
WHERE owner_type = 'RECIPE' AND cap_type = 'PLUGIN' AND spec LIKE '@deepseek-ai/%@0.2.0-rc.2';

-- 这两个实验包在 registry 上没有 0.2.2-rc.5：agent-team-profile 最新 next 是 0.2.2-rc.1，
-- schedule-bundle 只有 0.2.0-rc.1 / 0.2.0-rc.2。统一按各自可用版本（都不声明运行时要求，
-- 因此 dsh 不会因它们被拒）。
UPDATE tbl_profile_asset
SET spec = '@deepseek-ai/dsh-experimental-agent-team-profile@0.2.2-rc.1'
WHERE owner_type = 'RECIPE' AND spec LIKE '@deepseek-ai/dsh-experimental-agent-team-profile@%';

UPDATE tbl_profile_asset
SET spec = '@deepseek-ai/dsh-experimental-schedule-bundle@0.2.0-rc.2'
WHERE owner_type = 'RECIPE' AND spec LIKE '@deepseek-ai/dsh-experimental-schedule-bundle@%';

-- 区间同步到「0.2.2 这一批」：base / web-app 声明了 shell-env、system-prompt = 0.2.2-rc.5，
-- 所以四条配方实际只能在 0.2.2-rc.5 上装通，上界留到下一个 minor 之前。
UPDATE tbl_recipe
SET dsh_version_range = '>=0.2.2-rc.5 <0.2.3'
WHERE recipe_code IN ('web-workbench', 'agent-team', 'voice-review', 'acp')
  AND dsh_version_range IN ('*', '>=0.2.0-rc.2 <0.2.1');
