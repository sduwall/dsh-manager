package com.dsh.manager.repository;

import com.dsh.manager.domain.vo.UserRoleGrantVO;
import com.dsh.manager.domain.vo.UserVO;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/**
 * 用户目录与 RBAC 关联表的 Mapper。
 *
 * <p>与 IdP（dsh-oidc-sso）共用同一个 testdb 的 tbl_oidc_* 表：后端只在这里做业务增删改查，
 * 令牌签发与验签完全不读这张表（验签仍是纯本地 RS256 + claims）。
 *
 * <p>SQL 用注解而非 XML：都是单条静态语句，参数由 Service 归一化后传入（空串 / -1 表示不过滤），
 * 避免动态 SQL 里出现 nullable 参数。keyword 走登录名前缀匹配，命中 uk_oidc_username 索引。
 */
@Mapper
public interface UserMapper {

    String USER_COLUMNS = "sub, username, display_name, email, is_enabled AS enabled, create_time, update_time";

    /** 授权行有效：永久（NULL）或未到期；与 IdP 签发过滤、Service 判定口径一致。 */
    String GRANT_ACTIVE = "(ur.expire_time IS NULL OR ur.expire_time > NOW())";
    /** 授权行已过期：到期时间非空且已到点（与有效条件互补）。 */
    String GRANT_EXPIRED = "(ur.expire_time IS NOT NULL AND ur.expire_time <= NOW())";
    /** 角色匹配：未指定角色时恒真，否则精确匹配（含 MENU_* 菜单角色）。 */
    String GRANT_ROLE_MATCH = "(#{roleCode} = '' OR ur.role_code = #{roleCode})";
    /** 是否存在匹配当前角色筛选的授权行（任意到期状态）。 */
    String EXISTS_ANY_GRANT =
            "EXISTS (SELECT 1 FROM tbl_oidc_user_role ur WHERE ur.sub = u.sub AND " + GRANT_ROLE_MATCH + ")";
    /** 是否存在匹配当前角色筛选的有效授权行。 */
    String EXISTS_ACTIVE_GRANT =
            "EXISTS (SELECT 1 FROM tbl_oidc_user_role ur WHERE ur.sub = u.sub AND "
                    + GRANT_ROLE_MATCH + " AND " + GRANT_ACTIVE + ")";
    /** 是否存在匹配当前角色筛选的过期授权行。 */
    String EXISTS_EXPIRED_GRANT =
            "EXISTS (SELECT 1 FROM tbl_oidc_user_role ur WHERE ur.sub = u.sub AND "
                    + GRANT_ROLE_MATCH + " AND " + GRANT_EXPIRED + ")";

    @Select("SELECT COUNT(*) FROM tbl_oidc_user WHERE username = #{username}")
    long countByUsername(@Param("username") String username);

    @Select("SELECT COUNT(*) FROM tbl_oidc_role WHERE role_code = #{roleCode}")
    long countRole(@Param("roleCode") String roleCode);

    @Select("SELECT " + USER_COLUMNS + " FROM tbl_oidc_user WHERE sub = #{sub}")
    UserVO selectBySub(@Param("sub") String sub);

    @Select("SELECT " + USER_COLUMNS + " FROM tbl_oidc_user WHERE username = #{username}")
    UserVO selectByUsername(@Param("username") String username);

    // 角色用标量子查询 GROUP_CONCAT 一次带出，避免列表页 N+1 次点查。
    @Select("SELECT u.sub, u.username, u.display_name, u.email, u.is_enabled AS enabled, "
            + "u.create_time, u.update_time, "
            + "(SELECT GROUP_CONCAT(ur.role_code ORDER BY ur.role_code SEPARATOR ',') "
            + "   FROM tbl_oidc_user_role ur WHERE ur.sub = u.sub) AS role_codes "
            + "FROM tbl_oidc_user u "
            + "WHERE (#{keyword} = '' OR u.username LIKE CONCAT(#{keyword}, '%')) "
            + "AND (#{enabledFilter} = -1 OR u.is_enabled = #{enabledFilter}) "
            // 授权状态（互斥口径）：
            // all=全部；active/expired=选定角色时该角色有效/过期；
            // active_all=全部有效（至少一条有效且无过期）；partial=有效与过期并存；expired_all=全部过期（有过期且无有效）。
            + "AND ( "
            + "  (#{grantStatus} = 'all' AND (#{roleCode} = '' OR " + EXISTS_ANY_GRANT + ")) "
            + "  OR (#{grantStatus} = 'active' AND " + EXISTS_ACTIVE_GRANT + ") "
            + "  OR (#{grantStatus} = 'expired' AND " + EXISTS_EXPIRED_GRANT + ") "
            + "  OR (#{grantStatus} = 'active_all' AND " + EXISTS_ACTIVE_GRANT
            + "       AND NOT " + EXISTS_EXPIRED_GRANT + ") "
            + "  OR (#{grantStatus} = 'partial' AND " + EXISTS_ACTIVE_GRANT + " AND " + EXISTS_EXPIRED_GRANT + ") "
            + "  OR (#{grantStatus} = 'expired_all' AND " + EXISTS_EXPIRED_GRANT + " AND NOT " + EXISTS_ACTIVE_GRANT + ") "
            + ") "
            + "ORDER BY u.create_time DESC, u.sub LIMIT #{offset}, #{size}")
    List<UserVO> selectPage(@Param("keyword") String keyword,
                            @Param("roleCode") String roleCode,
                            @Param("enabledFilter") int enabledFilter,
                            @Param("grantStatus") String grantStatus,
                            @Param("offset") int offset,
                            @Param("size") int size);

    @Select("SELECT COUNT(*) FROM tbl_oidc_user u "
            + "WHERE (#{keyword} = '' OR u.username LIKE CONCAT(#{keyword}, '%')) "
            + "AND (#{enabledFilter} = -1 OR u.is_enabled = #{enabledFilter}) "
            + "AND ( "
            + "  (#{grantStatus} = 'all' AND (#{roleCode} = '' OR " + EXISTS_ANY_GRANT + ")) "
            + "  OR (#{grantStatus} = 'active' AND " + EXISTS_ACTIVE_GRANT + ") "
            + "  OR (#{grantStatus} = 'expired' AND " + EXISTS_EXPIRED_GRANT + ") "
            + "  OR (#{grantStatus} = 'active_all' AND " + EXISTS_ACTIVE_GRANT
            + "       AND NOT " + EXISTS_EXPIRED_GRANT + ") "
            + "  OR (#{grantStatus} = 'partial' AND " + EXISTS_ACTIVE_GRANT + " AND " + EXISTS_EXPIRED_GRANT + ") "
            + "  OR (#{grantStatus} = 'expired_all' AND " + EXISTS_EXPIRED_GRANT + " AND NOT " + EXISTS_ACTIVE_GRANT + ") "
            + ")")
    long countPage(@Param("keyword") String keyword,
                   @Param("roleCode") String roleCode,
                   @Param("enabledFilter") int enabledFilter,
                   @Param("grantStatus") String grantStatus);

    @Insert("INSERT INTO tbl_oidc_user (sub, username, password_hash, display_name, email, is_enabled) "
            + "VALUES (#{sub}, #{username}, #{passwordHash}, #{displayName}, #{email}, #{enabled})")
    int insertUser(@Param("sub") String sub,
                   @Param("username") String username,
                   @Param("passwordHash") String passwordHash,
                   @Param("displayName") String displayName,
                   @Param("email") String email,
                   @Param("enabled") int enabled);

    /** 全字段覆盖式更新；未修改的字段由 Service 用现值补全，passwordHash 同理。 */
    @Update("UPDATE tbl_oidc_user SET display_name = #{displayName}, email = #{email}, "
            + "password_hash = #{passwordHash}, is_enabled = #{enabled} WHERE sub = #{sub}")
    int updateUser(@Param("sub") String sub,
                   @Param("displayName") String displayName,
                   @Param("email") String email,
                   @Param("passwordHash") String passwordHash,
                   @Param("enabled") int enabled);

    @Select("SELECT password_hash FROM tbl_oidc_user WHERE sub = #{sub}")
    String selectPasswordHash(@Param("sub") String sub);

    @Delete("DELETE FROM tbl_oidc_user WHERE sub = #{sub}")
    int deleteUser(@Param("sub") String sub);

    // ===== 角色 / 权限关联 =====

    @Select("SELECT role_code FROM tbl_oidc_role ORDER BY role_code")
    List<String> listRoleCodes();

    /**
     * 用户当前<b>有效</b>角色（未过期）。用于最后管理员保护、权限计算；
     * 管理端要展示全部授权（含已过期）请用 {@link #listRoleGrantsBySub(String)}。
     */
    @Select("SELECT ur.role_code FROM tbl_oidc_user_role ur "
            + "JOIN tbl_oidc_role r ON r.role_code = ur.role_code "
            + "WHERE ur.sub = #{sub} AND (ur.expire_time IS NULL OR ur.expire_time > NOW()) "
            + "ORDER BY ur.role_code")
    List<String> listRolesBySub(@Param("sub") String sub);

    /** 用户全部角色授权明细（含已过期），管理端编辑/批量合并保留到期时间用。 */
    @Select("SELECT sub, role_code AS roleCode, expire_time AS expireTime "
            + "FROM tbl_oidc_user_role WHERE sub = #{sub} ORDER BY role_code")
    List<UserRoleGrantVO> listRoleGrantsBySub(@Param("sub") String sub);

    /** 批量查询多个用户的全部角色授权明细（列表页避免 N+1）。 */
    @Select("<script>"
            + "SELECT sub, role_code AS roleCode, expire_time AS expireTime "
            + "FROM tbl_oidc_user_role WHERE sub IN "
            + "<foreach collection='subs' item='s' open='(' separator=',' close=')'>#{s}</foreach> "
            + "ORDER BY role_code"
            + "</script>")
    List<UserRoleGrantVO> listRoleGrantsBySubs(@Param("subs") Collection<String> subs);

    @Select("SELECT DISTINCT rp.permission_code FROM tbl_oidc_user_role ur "
            + "JOIN tbl_oidc_role_permission rp ON rp.role_code = ur.role_code "
            + "JOIN tbl_oidc_permission p ON p.permission_code = rp.permission_code "
            + "WHERE ur.sub = #{sub} AND (ur.expire_time IS NULL OR ur.expire_time > NOW()) "
            + "ORDER BY rp.permission_code")
    List<String> listPermissionsBySub(@Param("sub") String sub);

    /**
     * 写入角色授权。expireTime 为 null 表示永久；重复授予同一角色时更新到期时间。
     * 更新流程通常先删后插，ON DUPLICATE KEY UPDATE 仅作并发兜底。
     */
    @Insert("INSERT INTO tbl_oidc_user_role (sub, role_code, expire_time) "
            + "VALUES (#{sub}, #{roleCode}, #{expireTime}) "
            + "ON DUPLICATE KEY UPDATE expire_time = VALUES(expire_time)")
    int insertUserRole(@Param("sub") String sub, @Param("roleCode") String roleCode,
                       @Param("expireTime") LocalDateTime expireTime);

    @Delete("DELETE FROM tbl_oidc_user_role WHERE sub = #{sub}")
    int deleteUserRoles(@Param("sub") String sub);

    /** 启用状态的管理员人数，用于「最后一个管理员」保护。 */
    @Select("SELECT COUNT(DISTINCT u.sub) FROM tbl_oidc_user u "
            + "JOIN tbl_oidc_user_role ur ON ur.sub = u.sub "
            + "WHERE u.is_enabled = 1 AND ur.role_code = 'ADMIN' "
            + "AND (ur.expire_time IS NULL OR ur.expire_time > NOW())")
    long countEnabledAdmins();

    // ===== 删除用户时的级联清理（令牌/会话/授权码）=====

    @Delete("DELETE FROM tbl_oidc_refresh_token WHERE sub = #{sub}")
    int deleteRefreshTokens(@Param("sub") String sub);

    @Delete("DELETE FROM tbl_oidc_login_session WHERE sub = #{sub}")
    int deleteLoginSessions(@Param("sub") String sub);

    @Delete("DELETE FROM tbl_oidc_auth_code WHERE sub = #{sub}")
    int deleteAuthCodes(@Param("sub") String sub);
}
