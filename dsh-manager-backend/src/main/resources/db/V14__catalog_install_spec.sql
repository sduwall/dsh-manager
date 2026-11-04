-- C3 收尾修订：区分「能力唯一码」与「真实安装规格」。
--
-- 背景：cap_code 原本被直接当作 pnpm 包名使用，但两者语义不同 ——
--   * cap_code      = 能力聚合键（用于能力分析上报），如 dsh-wall-notifier
--   * install_spec  = 真正能被 pnpm 解析并安装的依赖规格
-- 例如 dsh-wall-notifier 尚未发布到 npm，其源仓库 dsh-plugins-public 也未推送 gitee，
-- 故无法一键安装，只能引导用户用 download_url 手动集成；直接拿 cap_code 去 add 必然失败。
--
-- install_spec 为空表示该条目暂不可一键安装，前端置灰并引导用 download_url 自行集成。
ALTER TABLE tbl_plugin_catalog
    ADD COLUMN install_spec VARCHAR(255) DEFAULT '' COMMENT '可安装的 pnpm 依赖规格（npm 包名 / git+URL#path:子目录 / file:路径）；为空=不可一键安装' AFTER download_url;

-- 回填：把种子条目的 install_spec 修正为真实可解析的规格（均已实机验证）。
-- dsh-client-info：gitee.com/sduwall/dsh-plugins 公开仓库的子目录，pnpm '#path:' 语法实测可装。
-- dsh-wall-notifier：本地仓库 dsh-plugins-public 未推送 gitee（404），仅 npm 未发布，
--   故暂不可一键安装 —— 置空并由前端引导用 download_url 自行集成。
-- dsh-wall-mcp-manager：已发布到 npm（@sduwall/dsh-wall-mcp-manager@0.2.0），可直接安装。
UPDATE tbl_plugin_catalog
SET install_spec = 'git+https://gitee.com/sduwall/dsh-plugins.git#path:dsh-client-info'
WHERE cap_code = 'dsh-client-info';

UPDATE tbl_plugin_catalog
SET install_spec = '@sduwall/dsh-wall-mcp-manager'
WHERE cap_code = 'dsh-wall-mcp-manager';

UPDATE tbl_plugin_catalog
SET install_spec = ''
WHERE cap_code IN ('dsh-wall-notifier', 'dsh-auto-backup', 'dsh-notion-sync');

-- 修正此前编造的 download_url：
-- 种子里多个插件都被占位成 dsh-plugins-public，但实际情况是：
--   * dsh-client-info / dsh-wall-mcp-manager 等真实源在 dsh-plugins（或 npm），与 dsh-plugins-public 无关；
--   * dsh-wall-notifier 的真实源就是 dsh-plugins-public（仅本地维护、未推 gitee，无法一键安装，只能手动集成）。
-- 因此：除 dsh-wall-notifier 外，其余被错误指向 dsh-plugins-public 的条目改为 dsh-plugins。
UPDATE tbl_plugin_catalog
SET download_url = 'https://gitee.com/sduwall/dsh-plugins'
WHERE download_url = 'https://gitee.com/sduwall/dsh-plugins-public'
  AND cap_code <> 'dsh-wall-notifier';
