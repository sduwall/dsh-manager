package com.dsh.oidc.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "dsh.oidc")
public class OidcProperties {

    private String issuer = "http://127.0.0.1:9000";
    private String audience = "dsh-manager";
    private long accessTokenTtl = 3600L;
    private long idTokenTtl = 3600L;
    private long refreshTokenTtl = 2_592_000L;
    private long codeTtl = 300L;
    private long sessionTtl = 43_200L;
    private boolean secureCookie = false;
    /**
     * 允许跨域调用标准端点（/token、/userinfo、/jwks、discovery、/end_session）的 RP 来源。
     * SPA 与桌面端都通过 PKCE 直连 IdP，浏览器侧 token 交换需要 CORS；
     * 生产部署把管控端域名加进来即可，无需改代码。
     */
    private String allowedOrigins = "http://127.0.0.1:5173,http://localhost:5173";
    /** RP-Initiated Logout 允许的回跳地址（精确匹配，防止开放重定向）。 */
    private String postLogoutRedirectUris = "http://127.0.0.1:5173/login,http://localhost:5173/login";
    /**
     * 管控端 client_id（逗号分隔，精确匹配）。只有这些客户端允许「管控端专属角色」的账号登录，
     * 其余客户端（桌面客户端 wall-harness-desk 等）只接受普通用户。
     * 与资源服务 security.auth.console-client-ids 保持一致。
     */
    private String consoleClientIds = "dsh-manager-console";
    /**
     * 仅允许在管控端登录的角色编码（逗号分隔，精确匹配）。
     * 持有其中任一角色的账号登录非管控端 client 会被 access_denied 拒绝：
     * 桌面客户端没有管理员概念，只有普通用户才能通过客户端登录使用。
     */
    private String consoleOnlyRoles = "ADMIN";
    private Bootstrap bootstrap = new Bootstrap();

    public static class Bootstrap {
        private boolean enabled = true;
        private String username = "admin";
        private String password = "";
        private String displayName = "";
        private String email = "";

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean v) { this.enabled = v; }
        public String getUsername() { return username; }
        public void setUsername(String v) { this.username = v; }
        public String getPassword() { return password; }
        public void setPassword(String v) { this.password = v; }
        public String getDisplayName() { return displayName; }
        public void setDisplayName(String v) { this.displayName = v; }
        public String getEmail() { return email; }
        public void setEmail(String v) { this.email = v; }
    }

    public String getIssuer() { return issuer; }
    public void setIssuer(String v) { this.issuer = trimTrailingSlash(v); }
    public String getAudience() { return audience; }
    public void setAudience(String v) { this.audience = v; }
    public long getAccessTokenTtl() { return accessTokenTtl; }
    public void setAccessTokenTtl(long v) { this.accessTokenTtl = v; }
    public long getIdTokenTtl() { return idTokenTtl; }
    public void setIdTokenTtl(long v) { this.idTokenTtl = v; }
    public long getRefreshTokenTtl() { return refreshTokenTtl; }
    public void setRefreshTokenTtl(long v) { this.refreshTokenTtl = v; }
    public long getCodeTtl() { return codeTtl; }
    public void setCodeTtl(long v) { this.codeTtl = v; }
    public long getSessionTtl() { return sessionTtl; }
    public void setSessionTtl(long v) { this.sessionTtl = v; }
    public boolean isSecureCookie() { return secureCookie; }
    public void setSecureCookie(boolean v) { this.secureCookie = v; }
    public String getAllowedOrigins() { return allowedOrigins; }
    public void setAllowedOrigins(String v) { this.allowedOrigins = v; }
    public String getPostLogoutRedirectUris() { return postLogoutRedirectUris; }
    public void setPostLogoutRedirectUris(String v) { this.postLogoutRedirectUris = v; }
    public String getConsoleClientIds() { return consoleClientIds; }
    public void setConsoleClientIds(String v) { this.consoleClientIds = v; }
    public String getConsoleOnlyRoles() { return consoleOnlyRoles; }
    public void setConsoleOnlyRoles(String v) { this.consoleOnlyRoles = v; }

    /** 逗号分隔配置的精确匹配（不做前缀/子串匹配）。 */
    public boolean contains(String list, String value) {
        if (list == null || value == null || value.isBlank()) {
            return false;
        }
        for (String entry : list.split(",")) {
            if (entry.trim().equals(value)) {
                return true;
            }
        }
        return false;
    }

    public Bootstrap getBootstrap() { return bootstrap; }
    public void setBootstrap(Bootstrap v) { this.bootstrap = v; }

    private static String trimTrailingSlash(String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }
}
