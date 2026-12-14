package com.dsh.oidc.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * OIDC 令牌/会话 TTL 热配置：DB 优先、非法/越界/缺表回退 yml 默认。
 */
@ExtendWith(MockitoExtension.class)
class OidcTtlProviderTest {

    @Mock
    private JdbcTemplate jdbc;

    private OidcProperties properties;

    @BeforeEach
    void setUp() {
        properties = new OidcProperties();
    }

    private Map<String, Object> row(String code, String value) {
        return Map.of("dict_type_code", code, "dict_value", value);
    }

    @Test
    void nullJdbc_fallsBackToYmlDefaults() {
        OidcTtlProvider provider = new OidcTtlProvider(null, properties);
        provider.refresh();

        assertEquals(3600L, provider.getAccessTokenTtl());
        assertEquals(3600L, provider.getIdTokenTtl());
        assertEquals(2_592_000L, provider.getRefreshTokenTtl());
        assertEquals(300L, provider.getCodeTtl());
        assertEquals(43_200L, provider.getSessionTtl());
    }

    @Test
    void dbValidValues_overrideDefaults() {
        when(jdbc.queryForList(anyString(), any(Object[].class)))
                .thenReturn(List.of(
                        row(OidcTtlProvider.ACCESS_TOKEN, "7200"),
                        row(OidcTtlProvider.CODE, "120")));

        OidcTtlProvider provider = new OidcTtlProvider(jdbc, properties);
        provider.refresh();

        assertEquals(7200L, provider.getAccessTokenTtl());
        assertEquals(120L, provider.getCodeTtl());
        // 未在 DB 配置的项继续使用 yml 默认
        assertEquals(3600L, provider.getIdTokenTtl());
        assertEquals(43_200L, provider.getSessionTtl());
    }

    @Test
    void invalidOrOutOfRangeValues_fallBackToDefault() {
        when(jdbc.queryForList(anyString(), any(Object[].class)))
                .thenReturn(List.of(
                        row(OidcTtlProvider.ACCESS_TOKEN, "not-a-number"),
                        row(OidcTtlProvider.ID_TOKEN, "10"),
                        row(OidcTtlProvider.REFRESH_TOKEN, "999999999"),
                        row(OidcTtlProvider.CODE, "")));

        OidcTtlProvider provider = new OidcTtlProvider(jdbc, properties);
        provider.refresh();

        assertEquals(3600L, provider.getAccessTokenTtl());
        assertEquals(3600L, provider.getIdTokenTtl());
        assertEquals(2_592_000L, provider.getRefreshTokenTtl());
        assertEquals(300L, provider.getCodeTtl());
    }

    @Test
    void dbError_fallsBackWithoutThrowing() {
        when(jdbc.queryForList(anyString(), any(Object[].class)))
                .thenThrow(new RuntimeException("tbl_dict doesn't exist"));

        OidcTtlProvider provider = new OidcTtlProvider(jdbc, properties);
        assertDoesNotThrow(provider::refresh);
        assertEquals(3600L, provider.getAccessTokenTtl());
    }
}
