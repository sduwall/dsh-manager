package com.dsh.oidc.support;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 仅用 JDK 标准库实现 OIDC 所需的 RS256 JWT 签发/验签、JWKS 输出、PKCE S256。
 * 不依赖 nimbus-jose-jwt 等第三方库，便于离线构建与开源替换。
 */
public final class JwtSigner {

    private static final Base64.Encoder URL_ENC = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder URL_DEC = Base64.getUrlDecoder();
    private static final ObjectMapper MAPPER = new ObjectMapper();

    public record SigningKey(String kid, PrivateKey privateKey, PublicKey publicKey, long createdAt) {}

    public JwtSigner() {
    }

    public static long nowSeconds() {
        return System.currentTimeMillis() / 1000L;
    }

    public static SigningKey generate() throws GeneralSecurityException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();
        long now = nowSeconds();
        String kid = "k" + Long.toUnsignedString(now, 36) + "-" + randomToken(6);
        return new SigningKey(kid, pair.getPrivate(), pair.getPublic(), now);
    }

    public static String encodePrivate(PrivateKey key) {
        return Base64.getEncoder().encodeToString(key.getEncoded());
    }

    public static String encodePublic(PublicKey key) {
        return Base64.getEncoder().encodeToString(key.getEncoded());
    }

    public static PrivateKey decodePrivate(String der) throws GeneralSecurityException {
        return KeyFactory.getInstance("RSA")
                .generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(der)));
    }

    public static PublicKey decodePublic(String der) throws GeneralSecurityException {
        return KeyFactory.getInstance("RSA")
                .generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(der)));
    }

    public static String randomToken(int bytes) {
        byte[] buffer = new byte[bytes];
        new SecureRandom().nextBytes(buffer);
        return URL_ENC.encodeToString(buffer);
    }

    public static String b64url(byte[] raw) {
        return URL_ENC.encodeToString(raw);
    }

    public static String pkceS256(String verifier) throws GeneralSecurityException {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        return b64url(digest.digest(verifier.getBytes(StandardCharsets.US_ASCII)));
    }

    public static String sha256Hex(String value) throws GeneralSecurityException {
        byte[] raw = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        StringBuilder text = new StringBuilder(raw.length * 2);
        for (byte item : raw) {
            text.append(String.format("%02x", item & 0xff));
        }
        return text.toString();
    }

    public static Map<String, Object> jwk(SigningKey key) {
        RSAPublicKey rsa = (RSAPublicKey) key.publicKey();
        Map<String, Object> jwk = new LinkedHashMap<>();
        jwk.put("kty", "RSA");
        jwk.put("use", "sig");
        jwk.put("alg", "RS256");
        jwk.put("kid", key.kid());
        jwk.put("n", b64url(unsigned(rsa.getModulus())));
        jwk.put("e", b64url(unsigned(rsa.getPublicExponent())));
        return jwk;
    }

    private static byte[] unsigned(BigInteger value) {
        byte[] raw = value.toByteArray();
        if (raw.length > 1 && raw[0] == 0) {
            return Arrays.copyOfRange(raw, 1, raw.length);
        }
        return raw;
    }

    public String sign(Map<String, Object> header, Map<String, Object> claims, PrivateKey key) throws Exception {
        String encodedHeader = b64url(MAPPER.writeValueAsBytes(header));
        String encodedPayload = b64url(MAPPER.writeValueAsBytes(claims));
        String input = encodedHeader + "." + encodedPayload;
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(key);
        signature.update(input.getBytes(StandardCharsets.US_ASCII));
        return input + "." + b64url(signature.sign());
    }

    public Map<String, Object> verify(String jwt, PublicKey key, String issuer, String audience) throws Exception {
        String[] parts = jwt.split("\\.", -1);
        if (parts.length != 3) {
            throw new SecurityException("malformed jwt");
        }
        Map<String, Object> header = MAPPER.readValue(URL_DEC.decode(parts[0]), Map.class);
        if (!"RS256".equals(header.get("alg"))) {
            throw new SecurityException("unexpected alg");
        }
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initVerify(key);
        signature.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
        if (!signature.verify(URL_DEC.decode(parts[2]))) {
            throw new SecurityException("invalid signature");
        }
        Map<String, Object> claims = MAPPER.readValue(URL_DEC.decode(parts[1]), Map.class);
        Object exp = claims.get("exp");
        if (exp == null || ((Number) exp).longValue() <= nowSeconds()) {
            throw new SecurityException("token expired");
        }
        Object nbf = claims.get("nbf");
        if (nbf != null && ((Number) nbf).longValue() > nowSeconds()) {
            throw new SecurityException("token not active");
        }
        if (issuer != null && !issuer.equals(claims.get("iss"))) {
            throw new SecurityException("issuer mismatch");
        }
        if (audience != null && !audienceMatches(claims.get("aud"), audience)) {
            throw new SecurityException("audience mismatch");
        }
        return claims;
    }

    public String kid(String jwt) {
        try {
            String[] parts = jwt.split("\\.", -1);
            if (parts.length != 3) {
                return null;
            }
            Map<String, Object> header = MAPPER.readValue(URL_DEC.decode(parts[0]), Map.class);
            Object kid = header.get("kid");
            return kid == null ? null : kid.toString();
        } catch (Exception error) {
            return null;
        }
    }

    private static boolean audienceMatches(Object aud, String expected) {
        if (aud instanceof String value) {
            return expected.equals(value);
        }
        if (aud instanceof Collection<?> values) {
            for (Object item : values) {
                if (expected.equals(item)) {
                    return true;
                }
            }
        }
        return false;
    }
}
