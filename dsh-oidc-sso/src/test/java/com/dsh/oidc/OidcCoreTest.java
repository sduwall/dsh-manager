package com.dsh.oidc;

import com.dsh.oidc.config.OidcProperties;
import com.dsh.oidc.config.OidcTtlProvider;
import com.dsh.oidc.store.KeyManager;
import com.dsh.oidc.store.OidcRepository;
import com.dsh.oidc.support.JwtSigner;
import com.dsh.oidc.support.Passwords;
import com.dsh.oidc.web.DiscoveryController;
import com.dsh.oidc.web.OidcSupport;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class OidcCoreTest {

    @Test
    void pkceMatchesRfc7636Vector() throws Exception {
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
                JwtSigner.pkceS256("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"));
    }

    @Test
    void passwordHashRoundTrip() throws Exception {
        String hash = Passwords.hash("UnitTestFixture-NotARealSecret#2026");
        assertNotEquals("UnitTestFixture-NotARealSecret#2026", hash);
        assertTrue(hash.startsWith("pbkdf2$"));
        assertTrue(Passwords.matches("UnitTestFixture-NotARealSecret#2026", hash));
        assertFalse(Passwords.matches("wrong-password", hash));
        assertFalse(Passwords.matches("UnitTestFixture-NotARealSecret#2026", "pbkdf2$broken"));
        assertFalse(Passwords.matches(null, hash));
    }

    @Test
    void jwtSignVerifyAndRejectTampering() throws Exception {
        JwtSigner.SigningKey key = JwtSigner.generate();
        JwtSigner signer = new JwtSigner();
        Map<String, Object> header = new LinkedHashMap<>();
        header.put("alg", "RS256");
        header.put("typ", "JWT");
        header.put("kid", key.kid());
        long now = JwtSigner.nowSeconds();
        Map<String, Object> claims = baseClaims(now, now + 600);
        String jwt = signer.sign(header, claims, key.privateKey());

        assertEquals(3, jwt.split("\\.", -1).length);
        assertEquals(key.kid(), signer.kid(jwt));
        assertEquals("u-test", signer.verify(jwt, key.publicKey(), OidcSupportTestValues.ISSUER, "dsh-manager").get("sub"));
        assertThrows(Exception.class, () -> signer.verify(jwt, key.publicKey(), "https://evil.example", "dsh-manager"));
        assertThrows(Exception.class, () -> signer.verify(jwt, key.publicKey(), OidcSupportTestValues.ISSUER, "other-audience"));

        String tampered = jwt.substring(0, jwt.length() - 2) + "AA";
        assertThrows(Exception.class, () -> signer.verify(tampered, key.publicKey(), OidcSupportTestValues.ISSUER, "dsh-manager"));

        Map<String, Object> expired = baseClaims(now, now - 10);
        String expiredJwt = signer.sign(header, expired, key.privateKey());
        assertThrows(Exception.class, () -> signer.verify(expiredJwt, key.publicKey(), OidcSupportTestValues.ISSUER, "dsh-manager"));
    }

    @Test
    void jwkExposesRsaComponents() throws Exception {
        JwtSigner.SigningKey key = JwtSigner.generate();
        Map<String, Object> jwk = JwtSigner.jwk(key);
        assertEquals("RSA", jwk.get("kty"));
        assertEquals("sig", jwk.get("use"));
        assertEquals("RS256", jwk.get("alg"));
        assertEquals(key.kid(), jwk.get("kid"));
        assertNotNull(jwk.get("n"));
        assertEquals("AQAB", jwk.get("e"));
        assertEquals(key.publicKey(), JwtSigner.decodePublic(JwtSigner.encodePublic(key.publicKey())));
    }

    @Test
    void loopbackRedirectAllowsDynamicPortButNothingElse() {
        OidcProperties coreProps = new OidcProperties();
        OidcSupport support = new OidcSupport(coreProps,
                mock(OidcRepository.class), mock(KeyManager.class),
                new OidcTtlProvider(null, coreProps));
        OidcRepository.SsoClient desk = new OidcRepository.SsoClient(
                "wall-harness-desk", "http://127.0.0.1:{port}/oauth/callback", "openid", true);
        assertTrue(support.redirectAllowed(desk, "http://127.0.0.1:51234/oauth/callback"));
        assertFalse(support.redirectAllowed(desk, "http://127.0.0.1:51234/evil"));
        assertFalse(support.redirectAllowed(desk, "http://evil.example:51234/oauth/callback"));

        OidcRepository.SsoClient console = new OidcRepository.SsoClient(
                "dsh-manager-console",
                "http://127.0.0.1:5173/oidc/callback,http://localhost:5173/oidc/callback", "openid", true);
        assertTrue(support.redirectAllowed(console, "http://127.0.0.1:5173/oidc/callback"));
        assertTrue(support.redirectAllowed(console, "http://localhost:5173/oidc/callback"));
        assertFalse(support.redirectAllowed(console, "http://127.0.0.1:5173/oidc/callback?next=/admin"));
        assertFalse(support.redirectAllowed(console, "http://localhost.evil.example/oidc/callback"));
    }

    @Test
    void discoveryDerivesEndpointsFromIssuer() {
        OidcProperties properties = new OidcProperties();
        properties.setIssuer("https://sso.example.com/");
        Map<String, Object> document = new DiscoveryController(properties).discovery();
        assertEquals("https://sso.example.com", document.get("issuer"));
        assertEquals("https://sso.example.com/authorize", document.get("authorization_endpoint"));
        assertEquals("https://sso.example.com/token", document.get("token_endpoint"));
        assertEquals("https://sso.example.com/jwks", document.get("jwks_uri"));
        assertEquals("https://sso.example.com/userinfo", document.get("userinfo_endpoint"));
        assertTrue(((List<?>) document.get("code_challenge_methods_supported")).contains("S256"));
    }

    private static Map<String, Object> baseClaims(long now, long exp) {
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("iss", OidcSupportTestValues.ISSUER);
        claims.put("sub", "u-test");
        claims.put("aud", "dsh-manager");
        claims.put("iat", now);
        claims.put("exp", exp);
        return claims;
    }

    private static final class OidcSupportTestValues {
        static final String ISSUER = "http://127.0.0.1:9000";
    }
}
