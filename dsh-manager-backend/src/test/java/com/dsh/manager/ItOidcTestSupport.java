package com.dsh.manager;

import com.dsh.manager.exception.AuthException;
import com.dsh.manager.service.auth.OidcPrincipal;
import com.dsh.manager.service.auth.OidcTokenVerifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;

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

    /** 集成测试统一使用的 access_token（见各 *IT 的 TOKEN 常量）。 */
    public static final String IT_TOKEN = "it-oidc-access-token";

    @Bean
    @Primary
    public OidcTokenVerifier itOidcTokenVerifier() {
        return new OidcTokenVerifier(null, null, null, null) {
            @Override
            public OidcPrincipal verify(String token) {
                if (!IT_TOKEN.equals(token)) {
                    throw new AuthException("集成测试令牌无效");
                }
                long exp = System.currentTimeMillis() / 1000L + 3600L;
                return new OidcPrincipal("it-user-sub", "it-user", "集成测试用户",
                        "it@localhost", "dsh-manager-console", "openid profile email", exp);
            }
        };
    }
}
