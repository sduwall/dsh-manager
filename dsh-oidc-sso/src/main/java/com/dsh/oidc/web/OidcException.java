package com.dsh.oidc.web;

/** OAuth 2.0 / OIDC 标准错误响应，error 字段取值遵循 RFC 6749。 */
public class OidcException extends RuntimeException {

    private final String error;
    private final int status;

    public OidcException(String error, String description, int status) {
        super(description);
        this.error = error;
        this.status = status;
    }

    public static OidcException invalidRequest(String description) {
        return new OidcException("invalid_request", description, 400);
    }

    public static OidcException invalidClient(String description) {
        return new OidcException("invalid_client", description, 401);
    }

    public static OidcException invalidGrant(String description) {
        return new OidcException("invalid_grant", description, 400);
    }

    public static OidcException invalidToken(String description) {
        return new OidcException("invalid_token", description, 401);
    }

    public String getError() {
        return error;
    }

    public int getStatus() {
        return status;
    }
}
