package com.dsh.manager.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 菜单展示对象（管控端菜单树节点）。
 *
 * <p>菜单树按 {@code menuPath}（物化路径）组织：
 * <ul>
 *   <li>分组节点：parentCode 为空，无 routePath，不持有权限点；</li>
 *   <li>叶子节点：有 routePath，permissionCode 指向该菜单的权限点（为空表示登录即可见）。</li>
 * </ul>
 */
@Data
public class MenuVO {

    private String menuCode;

    private String menuName;

    private String parentCode;

    /** 物化路径，如 resource/models；用于一次 LIKE 展开子树。 */
    private String menuPath;

    /** 前端路由路径；分组本身无路由。 */
    private String routePath;

    /** 该菜单的权限点；为空表示登录即可见。 */
    private String permissionCode;

    /**
     * 页面内还需要单独授权的功能权限点（tbl_oidc_menu_permission.auto_grant = 0）。
     *
     * <p>入口权限随菜单授权自动获得；这里列的是「勾了菜单也仍要单独做功能授权」的动作权限，
     * 供配置界面提示，不参与菜单可见性判断。
     */
    private List<String> extraPermissionCodes = new ArrayList<>();

    /** 前端图标组件名（如 Monitor / Box）；为空时前端用默认图标。 */
    private String icon;

    private Integer sortOrder;

    /** 子菜单（仅 /menus/mine 组装树时填充）。 */
    private List<MenuVO> children = new ArrayList<>();

    /** 直接关联该菜单的角色编码。 */
    private List<String> roleCodes = new ArrayList<>();

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime createTime;
}
