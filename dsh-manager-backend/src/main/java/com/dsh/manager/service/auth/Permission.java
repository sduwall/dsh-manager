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

    /** 内置角色编码，仅用于「最后一个管理员」这类数据完整性保护，不用于鉴权。 */
    public static final String ROLE_ADMIN = "ADMIN";
    public static final String ROLE_USER = "USER";

    private Permission() {
    }
}
