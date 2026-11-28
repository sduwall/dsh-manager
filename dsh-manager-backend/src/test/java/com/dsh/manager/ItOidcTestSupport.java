package com.dsh.manager;

import com.dsh.manager.exception.AuthException;
import com.dsh.manager.service.auth.OidcPrincipal;
import com.dsh.manager.service.auth.OidcTokenVerifier;
import com.dsh.manager.service.auth.Permission;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;

import java.util.List;

/**
 * 集成测试（{@code it} profile）专用的 OIDC 验签桩。
 *
 * <p>目的：让 {@code *IT} 集成测试无需真的启动 IdP，也能走完整的
 * {@code AuthFilter -> TokenAuthProvider -> OidcPrincipal -> AuthContext} 链路，
 * 从而覆盖「真实用户写入操作人/下载记录」等新逻辑。
 *
 * <p>只在 src/test 且 {@code @Profile("it")} 生效，生产代码与正常运行完全不含该桩；
 * 生产仍由 {@link OidcTokenVerifier} 做 RS256 + JWKS 本地验签。
 * 这不是认证后门——它不参与打包，也不接受任意字符串，仅接受固定的测试令牌。
 */
@Configuration
@Profile("it")
public class ItOidcTestSupport {

    /** 集成测试统一使用的 access_token（无 RBAC 权限，见各 *IT 的 TOKEN 常量）。 */
    public static final String IT_TOKEN = "it-oidc-access-token";

    /** 携带全部权限点的测试令牌，供用户/角色/权限管理接口的集成测试使用。 */
    public static final String IT_ADMIN_TOKEN = "it-oidc-admin-token";

    private static final List<String> ALL_PERMISSIONS = List.of(
            Permission.USER_REGISTER, Permission.USER_READ_SELF, Permission.USER_UPDATE_SELF,
            Permission.USER_LIST, Permission.USER_READ_ANY, Permission.USER_UPDATE_ANY,
            Permission.USER_DELETE, Permission.ROLE_LIST, Permission.ROLE_MANAGE,
            Permission.PERMISSION_LIST, Permission.PERMISSION_MANAGE,
            Permission.FEEDBACK_MANAGE,
            // 发版记录管理：SettingsModuleIT 的 release/create 需该权限，缺了会 40301
            Permission.RELEASE_RECORD_MANAGE);

    @Bean
    @Primary
    public OidcTokenVerifier itOidcTokenVerifier() {
        return new OidcTokenVerifier(null, null, null, null) {
            @Override
            public OidcPrincipal verify(String token) {
                long exp = System.currentTimeMillis() / 1000L + 3600L;
                if (IT_TOKEN.equals(token)) {
                    return new OidcPrincipal("it-user-sub", "it-user", "集成测试用户",
                            "it@localhost", "dsh-manager-console", "openid profile email", exp);
                }
                if (IT_ADMIN_TOKEN.equals(token)) {
                    return new OidcPrincipal("it-admin-sub", "it-admin", "集成测试管理员",
                            "admin@localhost", "dsh-manager-console", "openid profile email", exp,
                            List.of(Permission.ROLE_ADMIN), ALL_PERMISSIONS);
                }
                throw new AuthException("集成测试令牌无效");
            }
        };
    }
}
