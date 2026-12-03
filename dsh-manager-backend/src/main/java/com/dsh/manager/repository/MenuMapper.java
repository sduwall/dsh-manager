package com.dsh.manager.repository;

import com.dsh.manager.domain.vo.MenuPermissionVO;
import com.dsh.manager.domain.vo.MenuVO;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 菜单树与角色↔菜单关联的 Mapper（与 IdP 共用 testdb 的 tbl_oidc_menu / tbl_oidc_role_menu 表）。
 *
 * <p>菜单树在 IdP 侧由 schema.sql 幂等维护（新增菜单随版本发布登记），
 * 管控端只读菜单结构、可写角色↔菜单关联。
 */
@Mapper
public interface MenuMapper {

    @Select("SELECT menu_code, menu_name, parent_code, menu_path, route_path, permission_code, icon, "
            + "sort_order, create_time FROM tbl_oidc_menu ORDER BY sort_order, menu_path")
    List<MenuVO> listMenus();

    /** 需要单独功能授权的权限点（auto_grant = 0），一次查全量避免逐菜单 N+1。 */
    @Select("SELECT menu_code AS menuCode, permission_code AS permissionCode "
            + "FROM tbl_oidc_menu_permission WHERE auto_grant = 0")
    List<MenuPermissionVO> listExtraMenuPermissions();

    /** 随菜单授权自动授予的权限点（auto_grant = 1）。 */
    @Select("SELECT permission_code FROM tbl_oidc_menu_permission "
            + "WHERE menu_code = #{menuCode} AND auto_grant = 1 ORDER BY permission_code")
    List<String> listAutoPermissions(@Param("menuCode") String menuCode);

    @Select("SELECT COUNT(*) FROM tbl_oidc_menu WHERE menu_code = #{menuCode}")
    long countMenu(@Param("menuCode") String menuCode);

    @Select("SELECT menu_code FROM tbl_oidc_role_menu WHERE role_code = #{roleCode} ORDER BY menu_code")
    List<String> listMenuCodesByRole(@Param("roleCode") String roleCode);

    @Select("SELECT role_code FROM tbl_oidc_role_menu WHERE menu_code = #{menuCode} ORDER BY role_code")
    List<String> listRoleCodesByMenu(@Param("menuCode") String menuCode);

    /** 覆盖式保存角色↔菜单关联：先删后插。 */
    @Delete("DELETE FROM tbl_oidc_role_menu WHERE role_code = #{roleCode}")
    int deleteRoleMenus(@Param("roleCode") String roleCode);

    @Insert("INSERT IGNORE INTO tbl_oidc_role_menu (role_code, menu_code) VALUES (#{roleCode}, #{menuCode})")
    int insertRoleMenu(@Param("roleCode") String roleCode, @Param("menuCode") String menuCode);
}
