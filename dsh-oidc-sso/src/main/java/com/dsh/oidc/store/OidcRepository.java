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
