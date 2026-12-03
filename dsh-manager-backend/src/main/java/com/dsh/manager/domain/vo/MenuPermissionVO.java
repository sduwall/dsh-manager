package com.dsh.manager.domain.vo;

import lombok.Data;

/**
 * 菜单 → 权限点的关联行（tbl_oidc_menu_permission）。
 *
 * <p>只用于给前端菜单树补「这个菜单还额外需要哪些功能权限」的提示，
 * 不参与鉴权本身（鉴权仍按 token 里的 permissions claim）。
 */
@Data
public class MenuPermissionVO {

    private String menuCode;

    private String permissionCode;
}
