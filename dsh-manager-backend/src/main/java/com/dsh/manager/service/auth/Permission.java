package com.dsh.manager.service.auth;

/**
 * 权限点常量（与 IdP 的 tbl_oidc_permission.permission_code 一一对应）。
 *
 * <p>这里是「代码支持的权限集合」，实际「谁拥有哪个权限」由 IdP 的
 * 用户-角色、角色-权限关联表决定，并随 access_token 的 permissions claim 下发。
 * 新增接口时在此登记权限点，并往 tbl_oidc_permission / tbl_oidc_role_permission 补数据即可，
 * 不需要改角色判定逻辑。
 */
public final class Permission {

    /** 匿名或已登录用户自助注册。 */
    public static final String USER_REGISTER = "user:register";
    /** 查看本人资料。 */
    public static final String USER_READ_SELF = "user:read:self";
    /** 更新本人资料（不含角色与启停）。 */
    public static final String USER_UPDATE_SELF = "user:update:self";
    /** 分页查询所有用户。 */
    public static final String USER_LIST = "user:list";
    /** 查询任意指定用户。 */
    public static final String USER_READ_ANY = "user:read:any";
    /** 更新任意用户（含分配角色、启停账号）。 */
    public static final String USER_UPDATE_ANY = "user:update:any";
    /** 删除用户。 */
    public static final String USER_DELETE = "user:delete";
    /** 查看角色及角色权限。 */
    public static final String ROLE_LIST = "role:list";
    /** 新增/编辑/删除角色、调整角色权限。 */
    public static final String ROLE_MANAGE = "role:manage";
    /** 查看权限点及其被授予的角色。 */
    public static final String PERMISSION_LIST = "permission:list";
    /** 维护权限点显示名与说明。 */
    public static final String PERMISSION_MANAGE = "permission:manage";

    /** 新增/编辑/发布/下线/删除发版记录；查看不改不校验此权限。 */
    public static final String RELEASE_RECORD_MANAGE = "release:record:manage";
    /** 上传/发布/下线/删除安装包；查看与下载不校验此权限。 */
    public static final String RELEASE_PACKAGE_MANAGE = "release:package:manage";

    /** 模型管理菜单：进入模型管理页。 */
    public static final String MODEL_MANAGE = "model:manage";
    /** 插件市场管理菜单：进入插件市场管理页。 */
    public static final String PLUGIN_MANAGE = "plugin:manage";
    /** 通用配置菜单：进入通用配置页。 */
    public static final String GENERAL_CONFIG_MANAGE = "general-config:manage";
    /** 限流配置菜单：进入限流配置页。 */
    public static final String RATE_LIMIT_MANAGE = "rate-limit:manage";
    /** 埋点配置菜单：进入埋点配置页。 */
    public static final String TRACK_CONFIG_MANAGE = "track-config:manage";
    /** 配方市场管理：进入配方管理页并维护客户端配方广场目录（管理授权隐含使用）。 */
    public static final String RECIPE_MANAGE = "recipe:manage";
    /**
     * 配方使用（全局超权）：可看到并使用客户端「配方广场」的全部配方。
     *
     * <p>细粒度控制仍走 {@code tbl_recipe_grant}（逐条配方的管理 / 使用授权），
     * 以及「profile 继承」：对某 profile 下任一工作台有权限，即默认拥有该 profile 的配方权限。
     * 只有需要「一次性放开全部配方」时才授这个权限点。
     */
    public static final String RECIPE_USE = "recipe:use";
    /**
     * 工作台管理：进入工作台管理页并维护客户端工作台目录（归属 profile、启用插件白名单、技能集）。
     * 与配方管理权限相互独立：配方管「装什么包」，工作台管「以什么身份运行」。
     */
    public static final String WORKSPACE_MANAGE = "workspace:manage";

    /**
     * 版本修正工单审核：查看客户端上报的版本不兼容工单，批准后才会真正改写
     * 配方/工作台的安装规格与适用区间（客户端只能上报，不能直接改数据）。
     */
    public static final String COMPAT_FIX_REVIEW = "compat:fix:review";

    /**
     * 用户反馈管理：管控端提交反馈、查看全部反馈、流转处理状态。
     * 无此权限的普通用户只能查看自己提交的反馈（按 OIDC sub 隔离），不能提交或流转。
     * 桌面客户端反馈走埋点上报，不经提交接口，不受此权限影响。
     */
    public static final String FEEDBACK_MANAGE = "feedback:manage";

    /** 实时通道运维：查看 Centrifugo 节点统计/频道/在线连接的只读能力。 */
    public static final String CENTRIFUGO_MONITOR = "centrifugo:monitor";
    /** 实时通道运维：手动发布消息/断开连接（有副作用，权限独立于只读）。 */
    public static final String CENTRIFUGO_MANAGE = "centrifugo:manage";

    /** 审计日志：查看所有变更操作记录（谁改了插件/配方/工作台/用户/配置，结果如何）。 */
    public static final String AUDIT_LOG_VIEW = "audit:log:view";

    /** 通知公告：发布/删除站内公告，查看各通知的已读情况。 */
    public static final String NOTICE_MANAGE = "notice:manage";

    /** 运行状态：查看数据库/Redis/Centrifugo/JVM/磁盘等实时状态（只读）。 */
    public static final String SYSTEM_STATUS_VIEW = "system:status:view";
    /** 运行状态：维护要逐节点探测的 MySQL/Redis 清单（写库，改完即时生效）。 */
    public static final String SYSTEM_MONITOR_MANAGE = "system:monitor:manage";

    /** 内置角色编码，仅用于种子初始化与数据完整性保护，不用于鉴权。 */
    public static final String ROLE_ADMIN = "ADMIN";
    public static final String ROLE_USER = "USER";
    /** 默认发版轨迹角色：同时具备发版记录与安装包管理权限。 */
    public static final String ROLE_RELEASE_TRACK = "RELEASE_TRACK";
    /** 资源分发管理员：模型管理 + 插件市场管理。 */
    public static final String ROLE_RESOURCE_MANAGER = "RESOURCE_MANAGER";
    /** 系统配置管理员：通用配置 + 限流配置 + 埋点配置。 */
    public static final String ROLE_SYSTEM_CONFIG = "SYSTEM_CONFIG";
    /** 反馈管理员：管控端提交、查看全部反馈与流转状态。 */
    public static final String ROLE_FEEDBACK_MANAGER = "FEEDBACK_MANAGER";
    /** 配方管理员：维护客户端配方广场目录。 */
    public static final String ROLE_RECIPE_MANAGER = "RECIPE_MANAGER";
    /** 工作台管理员：维护客户端工作台目录。 */
    public static final String ROLE_WORKSPACE_MANAGER = "WORKSPACE_MANAGER";

    private Permission() {
    }
}
