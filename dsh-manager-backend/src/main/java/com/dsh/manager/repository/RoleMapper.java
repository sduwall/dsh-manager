package com.dsh.manager.repository;

import com.dsh.manager.domain.vo.PermissionVO;
import com.dsh.manager.domain.vo.RoleVO;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/** 角色 / 权限定义与关联的 Mapper（与 IdP 共用 testdb 的 tbl_oidc_* 表）。 */
@Mapper
public interface RoleMapper {

    // ===== 角色 =====

    @Select("SELECT role_code, role_name, description, is_builtin AS builtin, create_time "
            + "FROM tbl_oidc_role ORDER BY role_code")
    List<RoleVO> listRoles();

    /**
     * 角色分页：keyword 为空串时不过滤；builtinFilter 为 -1 时不过滤。
     *
     * <p>角色表只有几十行，这里用 %keyword% 模糊匹配换取「编码/名称都能搜」的体验，
     * 不追加索引。角色详情字段（权限点、用户数、菜单）由 Service 逐行补齐。
     */
    @Select("SELECT role_code, role_name, description, is_builtin AS builtin, create_time "
            + "FROM tbl_oidc_role "
            + "WHERE (#{keyword} = '' OR role_code LIKE CONCAT('%', #{keyword}, '%') "
            + "       OR role_name LIKE CONCAT('%', #{keyword}, '%')) "
            + "AND (#{builtinFilter} = -1 OR is_builtin = #{builtinFilter}) "
            + "ORDER BY role_code LIMIT #{offset}, #{size}")
    List<RoleVO> selectRolesPage(@Param("keyword") String keyword,
                                 @Param("builtinFilter") int builtinFilter,
                                 @Param("offset") int offset,
                                 @Param("size") int size);

    @Select("SELECT COUNT(*) FROM tbl_oidc_role "
            + "WHERE (#{keyword} = '' OR role_code LIKE CONCAT('%', #{keyword}, '%') "
            + "       OR role_name LIKE CONCAT('%', #{keyword}, '%')) "
            + "AND (#{builtinFilter} = -1 OR is_builtin = #{builtinFilter})")
    long countRolesPage(@Param("keyword") String keyword,
                        @Param("builtinFilter") int builtinFilter);

    @Select("SELECT COUNT(*) FROM tbl_oidc_role WHERE role_code = #{roleCode}")
    long countRole(@Param("roleCode") String roleCode);

    @Select("SELECT is_builtin FROM tbl_oidc_role WHERE role_code = #{roleCode}")
    Integer selectBuiltin(@Param("roleCode") String roleCode);

    @Select("SELECT COUNT(*) FROM tbl_oidc_user_role WHERE role_code = #{roleCode}")
    long countUsers(@Param("roleCode") String roleCode);

    @Select("SELECT rp.permission_code FROM tbl_oidc_role_permission rp "
            + "JOIN tbl_oidc_permission p ON p.permission_code = rp.permission_code "
            + "WHERE rp.role_code = #{roleCode} ORDER BY rp.permission_code")
    List<String> listPermissionsOfRole(@Param("roleCode") String roleCode);

    /**
     * 持有任一给定权限点的角色编码。
     *
     * <p>用于把「授权候选角色」收窄到与模块相关的角色：给配方授权时不该出现发版、配置、
     * 菜单占位等无关角色，否则很容易配错对象。
     */
    @Select("<script>SELECT DISTINCT rp.role_code FROM tbl_oidc_role_permission rp "
            + "JOIN tbl_oidc_role r ON r.role_code = rp.role_code "
            + "WHERE rp.permission_code IN "
            + "<foreach collection='codes' item='code' open='(' separator=',' close=')'>#{code}</foreach> "
            + "ORDER BY rp.role_code</script>")
    List<String> listRoleCodesWithPermissions(@Param("codes") List<String> codes);

    @Insert("INSERT INTO tbl_oidc_role (role_code, role_name, description, is_builtin) "
            + "VALUES (#{roleCode}, #{roleName}, #{description}, 0)")
    int insertRole(@Param("roleCode") String roleCode,
                   @Param("roleName") String roleName,
                   @Param("description") String description);

    @Update("UPDATE tbl_oidc_role SET role_name = #{roleName}, description = #{description} "
            + "WHERE role_code = #{roleCode}")
    int updateRole(@Param("roleCode") String roleCode,
                   @Param("roleName") String roleName,
                   @Param("description") String description);

    @Delete("DELETE FROM tbl_oidc_role WHERE role_code = #{roleCode}")
    int deleteRole(@Param("roleCode") String roleCode);

    @Delete("DELETE FROM tbl_oidc_role_permission WHERE role_code = #{roleCode}")
    int deleteRolePermissions(@Param("roleCode") String roleCode);

    @Insert("INSERT IGNORE INTO tbl_oidc_role_permission (role_code, permission_code) "
            + "VALUES (#{roleCode}, #{permissionCode})")
    int insertRolePermission(@Param("roleCode") String roleCode,
                             @Param("permissionCode") String permissionCode);

    // ===== 权限点 =====

    @Select("SELECT permission_code, permission_name, description, create_time "
            + "FROM tbl_oidc_permission ORDER BY permission_code")
    List<PermissionVO> listPermissions();

    @Select("SELECT COUNT(*) FROM tbl_oidc_permission WHERE permission_code = #{code}")
    long countPermission(@Param("code") String code);

    /** 权限点分页：keyword 为空串时不过滤；已授予角色由 Service 逐行补齐。 */
    @Select("SELECT permission_code, permission_name, description, create_time "
            + "FROM tbl_oidc_permission "
            + "WHERE (#{keyword} = '' OR permission_code LIKE CONCAT('%', #{keyword}, '%') "
            + "       OR permission_name LIKE CONCAT('%', #{keyword}, '%')) "
            + "ORDER BY permission_code LIMIT #{offset}, #{size}")
    List<PermissionVO> selectPermissionsPage(@Param("keyword") String keyword,
                                             @Param("offset") int offset,
                                             @Param("size") int size);

    @Select("SELECT COUNT(*) FROM tbl_oidc_permission "
            + "WHERE (#{keyword} = '' OR permission_code LIKE CONCAT('%', #{keyword}, '%') "
            + "       OR permission_name LIKE CONCAT('%', #{keyword}, '%'))")
    long countPermissionsPage(@Param("keyword") String keyword);

    @Select("SELECT rp.role_code FROM tbl_oidc_role_permission rp "
            + "JOIN tbl_oidc_role r ON r.role_code = rp.role_code "
            + "WHERE rp.permission_code = #{code} ORDER BY rp.role_code")
    List<String> listRolesOfPermission(@Param("code") String code);

    @Update("UPDATE tbl_oidc_permission SET permission_name = #{permissionName}, "
            + "description = #{description} WHERE permission_code = #{code}")
    int updatePermission(@Param("code") String code,
                         @Param("permissionName") String permissionName,
                         @Param("description") String description);
}
