package com.dsh.oidc.store;

import com.dsh.oidc.support.JwtSigner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Repository
public class OidcRepository {

    public record SsoUser(String sub, String username, String passwordHash, String name, String email, boolean enabled) {}
    public record SsoClient(String clientId, String redirectUris, String scopes, boolean pkceRequired) {}
    public record AuthCode(String code, String clientId, String sub, String redirectUri, String scope,
                           String nonce, String codeChallenge, long expiresAt, long authTime) {}
    public record RefreshRecord(String hash, String sub, String clientId, String scope, long expiresAt, boolean revoked) {}
    public record LoginSession(String id, String sub, long authTime, long expiresAt) {}
    public record KeyRecord(String kid, String privateDer, String publicDer, boolean active, long createdAt) {}
    /** 菜单树节点：menuPath 为物化路径，用于一次 LIKE 展开子树。 */
    public record MenuRow(String menuCode, String menuName, String parentCode, String menuPath,
                          String routePath, String permissionCode, int sortOrder) {}

    private static final RowMapper<SsoUser> USER_MAPPER = (rs, row) -> new SsoUser(
            rs.getString("sub"), rs.getString("username"), rs.getString("password_hash"),
            rs.getString("display_name"), rs.getString("email"), rs.getInt("is_enabled") == 1);

    private static final RowMapper<SsoClient> CLIENT_MAPPER = (rs, row) -> new SsoClient(
            rs.getString("client_id"), rs.getString("redirect_uris"), rs.getString("scopes"),
            rs.getInt("is_pkce_required") == 1);

    private static final RowMapper<AuthCode> CODE_MAPPER = (rs, row) -> new AuthCode(
            rs.getString("code"), rs.getString("client_id"), rs.getString("sub"),
            rs.getString("redirect_uri"), rs.getString("scope"), rs.getString("nonce"),
            rs.getString("code_challenge"), rs.getLong("expires_at"), rs.getLong("auth_time"));

    private static final RowMapper<RefreshRecord> REFRESH_MAPPER = (rs, row) -> new RefreshRecord(
            rs.getString("token_hash"), rs.getString("sub"), rs.getString("client_id"),
            rs.getString("scope"), rs.getLong("expires_at"), rs.getInt("is_revoked") == 1);

    private static final RowMapper<LoginSession> SESSION_MAPPER = (rs, row) -> new LoginSession(
            rs.getString("session_id"), rs.getString("sub"), rs.getLong("auth_time"), rs.getLong("expires_at"));

    private static final RowMapper<KeyRecord> KEY_MAPPER = (rs, row) -> new KeyRecord(
            rs.getString("kid"), rs.getString("private_der"), rs.getString("public_der"),
            rs.getInt("is_active") == 1, rs.getLong("created_at"));

    private final JdbcTemplate jdbc;

    public OidcRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<SsoUser> findUserByUsername(String username) {
        List<SsoUser> rows = jdbc.query(
                "SELECT sub, username, password_hash, display_name, email, is_enabled FROM tbl_oidc_user WHERE username = ?",
                USER_MAPPER, username);
        return rows.stream().findFirst();
    }

    public Optional<SsoUser> findUserBySub(String sub) {
        List<SsoUser> rows = jdbc.query(
                "SELECT sub, username, password_hash, display_name, email, is_enabled FROM tbl_oidc_user WHERE sub = ?",
                USER_MAPPER, sub);
        return rows.stream().findFirst();
    }

    public int insertUserIfAbsent(SsoUser user) {
        return jdbc.update(
                "INSERT IGNORE INTO tbl_oidc_user (sub, username, password_hash, display_name, email, is_enabled) VALUES (?, ?, ?, ?, ?, ?)",
                user.sub(), user.username(), user.passwordHash(), user.name(), user.email(), user.enabled() ? 1 : 0);
    }

    // ===== RBAC：用户 -> 角色 -> 权限 =====

    /** 用户直接持有的角色编码（多角色取并集）。 */
    public List<String> listRolesBySub(String sub) {
        return jdbc.queryForList(
                "SELECT ur.role_code FROM tbl_oidc_user_role ur " +
                        "JOIN tbl_oidc_role r ON r.role_code = ur.role_code " +
                        "WHERE ur.sub = ? AND (ur.expire_time IS NULL OR ur.expire_time > NOW()) " +
                        "ORDER BY ur.role_code", String.class, sub);
    }

    /**
     * 用户的有效权限点 = 其所有角色所授权限的并集。
     * 结果写入 access_token / id_token 的 permissions claim，资源服务据此本地判定，
     * 不回查 IdP、不读权限表。
     */
    public List<String> listPermissionsBySub(String sub) {
        return jdbc.queryForList(
                "SELECT DISTINCT rp.permission_code FROM tbl_oidc_user_role ur " +
                        "JOIN tbl_oidc_role_permission rp ON rp.role_code = ur.role_code " +
                        "JOIN tbl_oidc_permission p ON p.permission_code = rp.permission_code " +
                        "WHERE ur.sub = ? AND (ur.expire_time IS NULL OR ur.expire_time > NOW()) " +
                        "ORDER BY rp.permission_code", String.class, sub);
    }

    /**
     * 用户的有效权限点 = 角色直接授权 ∪ 角色关联菜单展开出的权限点。
     *
     * <p>菜单继承规则（树状、有方向）：
     * <ul>
     *   <li>拥有父菜单 ⇒ 拥有其全部后代菜单（父路径 LIKE '父路径/%' 一次展开）；</li>
     *   <li>只拥有子菜单 ⇒ 仅拥有该子菜单自身的权限点，看不到同级其他菜单。</li>
     * </ul>
     * 分组本身没有权限点（permission_code 为空），因此「绑定分组」等价于
     * 「绑定该分组下所有叶子菜单」，不会额外授予任何权限。
     *
     * <p>菜单展开出的权限点与角色直接授权的权限点取并集：
     * 直接授权保留原有的精细授权能力，菜单关联提供树状的可见性继承。
     */
    public List<String> listPermissionsBySubWithMenus(String sub) {
        return jdbc.queryForList(
                "SELECT DISTINCT perm.permission_code FROM (" +
                        "  SELECT rp.permission_code FROM tbl_oidc_user_role ur " +
                        "  JOIN tbl_oidc_role_permission rp ON rp.role_code = ur.role_code " +
                        "  JOIN tbl_oidc_permission p ON p.permission_code = rp.permission_code " +
                        "  WHERE ur.sub = ? AND (ur.expire_time IS NULL OR ur.expire_time > NOW())" +
                        "  UNION " +
                        "  SELECT m.permission_code FROM tbl_oidc_user_role ur " +
                        "  JOIN tbl_oidc_role_menu rm ON rm.role_code = ur.role_code " +
                        "  JOIN tbl_oidc_menu m ON m.menu_path = (" +
                        "    SELECT m2.menu_path FROM tbl_oidc_menu m2 WHERE m2.menu_code = rm.menu_code" +
                        "  ) OR m.menu_path LIKE CONCAT((" +
                        "    SELECT m3.menu_path FROM tbl_oidc_menu m3 WHERE m3.menu_code = rm.menu_code" +
                        "  ), '/%') " +
                        "  JOIN tbl_oidc_permission mp ON mp.permission_code = m.permission_code " +
                        "  WHERE ur.sub = ? AND (ur.expire_time IS NULL OR ur.expire_time > NOW())" +
                        ") perm JOIN tbl_oidc_permission p ON p.permission_code = perm.permission_code " +
                        "ORDER BY perm.permission_code", String.class, sub, sub);
    }

    /** 全部菜单（按物化路径排序，保证父在前、子在后）。 */
    public List<MenuRow> listMenus() {
        return jdbc.query(
                "SELECT menu_code, menu_name, parent_code, menu_path, route_path, permission_code, sort_order " +
                        "FROM tbl_oidc_menu ORDER BY menu_path",
                (rs, row) -> new MenuRow(rs.getString("menu_code"), rs.getString("menu_name"),
                        rs.getString("parent_code"), rs.getString("menu_path"), rs.getString("route_path"),
                        rs.getString("permission_code"), rs.getInt("sort_order")));
    }

    /** 某角色直接关联的菜单编码。 */
    public List<String> listMenuCodesByRole(String roleCode) {
        return jdbc.queryForList(
                "SELECT menu_code FROM tbl_oidc_role_menu WHERE role_code = ? ORDER BY menu_code",
                String.class, roleCode);
    }

    /** 直接关联某菜单的角色编码。 */
    public List<String> listRoleCodesByMenu(String menuCode) {
        return jdbc.queryForList(
                "SELECT role_code FROM tbl_oidc_role_menu WHERE menu_code = ? ORDER BY role_code",
                String.class, menuCode);
    }

    /** 覆盖式写入角色↔菜单关联：先删后插。 */
    public void replaceRoleMenus(String roleCode, List<String> menuCodes) {
        jdbc.update("DELETE FROM tbl_oidc_role_menu WHERE role_code = ?", roleCode);
        for (String menuCode : menuCodes) {
            jdbc.update("INSERT IGNORE INTO tbl_oidc_role_menu (role_code, menu_code) VALUES (?, ?)",
                    roleCode, menuCode);
        }
    }

    public int insertRoleMenuIfAbsent(String roleCode, String menuCode) {
        return jdbc.update("INSERT IGNORE INTO tbl_oidc_role_menu (role_code, menu_code) VALUES (?, ?)",
                roleCode, menuCode);
    }

    public int deleteRoleMenus(String roleCode) {
        return jdbc.update("DELETE FROM tbl_oidc_role_menu WHERE role_code = ?", roleCode);
    }

    public long countRoleMenus(String roleCode) {
        Long count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM tbl_oidc_role_menu WHERE role_code = ?", Long.class, roleCode);
        return count == null ? 0L : count;
    }

    public long countMenu(String menuCode) {
        Long count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM tbl_oidc_menu WHERE menu_code = ?", Long.class, menuCode);
        return count == null ? 0L : count;
    }

    public List<String> listRoleCodes() {
        return jdbc.queryForList("SELECT role_code FROM tbl_oidc_role ORDER BY role_code", String.class);
    }

    public List<String> listPermissionCodes() {
        return jdbc.queryForList(
                "SELECT permission_code FROM tbl_oidc_permission ORDER BY permission_code", String.class);
    }

    public long countRolePermissions(String roleCode) {
        Long count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM tbl_oidc_role_permission WHERE role_code = ?", Long.class, roleCode);
        return count == null ? 0L : count;
    }

    /** 仅在角色尚无任何权限时初始化；已配置过的角色不会被启动重跑覆盖。 */
    public int insertRolePermissionIfAbsent(String roleCode, String permissionCode) {
        return jdbc.update(
                "INSERT IGNORE INTO tbl_oidc_role_permission (role_code, permission_code) VALUES (?, ?)",
                roleCode, permissionCode);
    }

    /**
     * 随菜单授权自动授予的权限点（tbl_oidc_menu_permission.auto_grant = 1）。
     *
     * <p>给菜单角色补权限用：勾了菜单就该能真正进入页面调用接口，
     * 剩下的「页面内动作权限」（auto_grant = 0）仍需单独功能授权。
     */
    public List<String> listAutoGrantPermissions(String menuCode) {
        return jdbc.queryForList(
                "SELECT permission_code FROM tbl_oidc_menu_permission "
                        + "WHERE menu_code = ? AND auto_grant = 1 ORDER BY permission_code",
                String.class, menuCode);
    }

    public int insertUserRoleIfAbsent(String sub, String roleCode) {
        return jdbc.update(
                "INSERT IGNORE INTO tbl_oidc_user_role (sub, role_code) VALUES (?, ?)", sub, roleCode);
    }

    /** 列出持有指定角色的用户：用于给存量管理员补授发版轨迹等内置角色。 */
    public List<String> listSubsByRole(String roleCode) {
        return jdbc.queryForList(
                "SELECT sub FROM tbl_oidc_user_role WHERE role_code = ?", String.class, roleCode);
    }

    /**
     * 完全没有任何角色的账号（升级到 RBAC 后的兜底）。
     * 只查「无角色」的 sub，不能对所有账号无条件补 USER，否则会覆盖管理员手工调整的角色配置。
     */
    public List<String> listSubsWithoutRoles() {
        return jdbc.queryForList(
                "SELECT u.sub FROM tbl_oidc_user u LEFT JOIN tbl_oidc_user_role ur ON ur.sub = u.sub " +
                        "WHERE ur.sub IS NULL", String.class);
    }

    public Optional<SsoClient> findClient(String clientId) {
        List<SsoClient> rows = jdbc.query(
                "SELECT client_id, redirect_uris, scopes, is_pkce_required FROM tbl_oidc_client WHERE client_id = ?",
                CLIENT_MAPPER, clientId);
        return rows.stream().findFirst();
    }

    public void insertCode(AuthCode code) {
        jdbc.update(
                "INSERT INTO tbl_oidc_auth_code (code, client_id, sub, redirect_uri, scope, nonce, code_challenge, expires_at, auth_time, is_used) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 0)",
                code.code(), code.clientId(), code.sub(), code.redirectUri(), code.scope(),
                code.nonce(), code.codeChallenge(), code.expiresAt(), code.authTime());
    }

    /** 授权码严格一次性：行锁 + 条件更新，并发下只有第一个请求能成功。 */
    @Transactional
    public Optional<AuthCode> consumeCode(String code) {
        List<AuthCode> rows = jdbc.query(
                "SELECT code, client_id, sub, redirect_uri, scope, nonce, code_challenge, expires_at, auth_time " +
                        "FROM tbl_oidc_auth_code WHERE code = ? AND is_used = 0 FOR UPDATE",
                CODE_MAPPER, code);
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        AuthCode found = rows.get(0);
        if (found.expiresAt() <= JwtSigner.nowSeconds()) {
            return Optional.empty();
        }
        int updated = jdbc.update(
                "UPDATE tbl_oidc_auth_code SET is_used = 1 WHERE code = ? AND is_used = 0", code);
        return updated == 1 ? Optional.of(found) : Optional.empty();
    }

    public void insertRefresh(RefreshRecord record) {
        jdbc.update(
                "INSERT INTO tbl_oidc_refresh_token (token_hash, sub, client_id, scope, expires_at, is_revoked) VALUES (?, ?, ?, ?, ?, 0)",
                record.hash(), record.sub(), record.clientId(), record.scope(), record.expiresAt());
    }

    public Optional<RefreshRecord> findRefresh(String hash) {
        List<RefreshRecord> rows = jdbc.query(
                "SELECT token_hash, sub, client_id, scope, expires_at, is_revoked FROM tbl_oidc_refresh_token WHERE token_hash = ?",
                REFRESH_MAPPER, hash);
        return rows.stream().findFirst();
    }

    /** 刷新令牌轮换：旧令牌只能被撤销一次。 */
    @Transactional
    public boolean revokeRefresh(String hash) {
        return jdbc.update(
                "UPDATE tbl_oidc_refresh_token SET is_revoked = 1 WHERE token_hash = ? AND is_revoked = 0",
                hash) == 1;
    }

    public void insertSession(LoginSession session) {
        jdbc.update(
                "INSERT INTO tbl_oidc_login_session (session_id, sub, auth_time, expires_at) VALUES (?, ?, ?, ?)",
                session.id(), session.sub(), session.authTime(), session.expiresAt());
    }

    public Optional<LoginSession> findSession(String id) {
        List<LoginSession> rows = jdbc.query(
                "SELECT session_id, sub, auth_time, expires_at FROM tbl_oidc_login_session WHERE session_id = ?",
                SESSION_MAPPER, id);
        if (rows.isEmpty() || rows.get(0).expiresAt() <= JwtSigner.nowSeconds()) {
            return Optional.empty();
        }
        return Optional.of(rows.get(0));
    }

    public void deleteSession(String id) {
        jdbc.update("DELETE FROM tbl_oidc_login_session WHERE session_id = ?", id);
    }

    public int deleteExpiredSessions() {
        return jdbc.update("DELETE FROM tbl_oidc_login_session WHERE expires_at <= ?", JwtSigner.nowSeconds());
    }

    public Optional<KeyRecord> findActiveKey() {
        List<KeyRecord> rows = jdbc.query(
                "SELECT kid, private_der, public_der, is_active, created_at FROM tbl_oidc_signing_key WHERE is_active = 1 ORDER BY created_at DESC LIMIT 1",
                KEY_MAPPER);
        return rows.stream().findFirst();
    }

    public Optional<KeyRecord> findKey(String kid) {
        List<KeyRecord> rows = jdbc.query(
                "SELECT kid, private_der, public_der, is_active, created_at FROM tbl_oidc_signing_key WHERE kid = ?",
                KEY_MAPPER, kid);
        return rows.stream().findFirst();
    }

    public List<KeyRecord> listKeys() {
        return jdbc.query(
                "SELECT kid, private_der, public_der, is_active, created_at FROM tbl_oidc_signing_key ORDER BY created_at DESC",
                KEY_MAPPER);
    }

    public void insertKey(KeyRecord key) {
        jdbc.update(
                "INSERT INTO tbl_oidc_signing_key (kid, private_der, public_der, is_active, created_at) VALUES (?, ?, ?, ?, ?)",
                key.kid(), key.privateDer(), key.publicDer(), key.active() ? 1 : 0, key.createdAt());
    }
}
