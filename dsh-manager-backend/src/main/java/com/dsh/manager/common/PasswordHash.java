package com.dsh.manager.common;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 用户口令哈希：PBKDF2-HMAC-SHA256，格式 {@code pbkdf2$iterations$salt$hash}。
 *
 * <p><b>契约</b>：本类与 IdP 的 {@code com.dsh.oidc.support.Passwords} 必须保持完全一致，
 * 因为 dsh-manager-backend 与 dsh-oidc-sso 共用 {@code testdb.tbl_oidc_user}，
 * 后端注册/改密的口令要能被 IdP 的登录流程直接校验。修改迭代次数、盐长度或格式时，
 * 两个模块必须同步修改，并在 IdP 侧考虑旧格式的兼容校验。
 *
 * <p>两个模块是独立 Maven 工程、没有共享 common 包，故此处保留一份等价实现，
 * 不做反射调用或跨服务 HTTP 调用（注册是匿名接口，也无法借用 IdP 的鉴权）。
 */
public final class PasswordHash {

    private static final int ITERATIONS = 120_000;
    private static final int SALT_BYTES = 16;
    private static final int KEY_BITS = 256;
    private static final SecureRandom RANDOM = new SecureRandom();

    private PasswordHash() {
    }

    public static String hash(String plain) throws GeneralSecurityException {
        byte[] salt = new byte[SALT_BYTES];
        RANDOM.nextBytes(salt);
        byte[] derived = pbkdf2(plain, salt, ITERATIONS);
        return "pbkdf2$" + ITERATIONS + "$" + b64(salt) + "$" + b64(derived);
    }

    public static boolean matches(String plain, String stored) {
        if (plain == null || stored == null) {
            return false;
        }
        String[] parts = stored.split("\\$", -1);
        if (parts.length != 4 || !"pbkdf2".equals(parts[0])) {
            return false;
        }
        try {
            int iterations = Integer.parseInt(parts[1]);
            byte[] salt = Base64.getDecoder().decode(parts[2]);
            byte[] expected = Base64.getDecoder().decode(parts[3]);
            return MessageDigest.isEqual(expected, pbkdf2(plain, salt, iterations));
        } catch (Exception error) {
            return false;
        }
    }

    private static byte[] pbkdf2(String plain, byte[] salt, int iterations) throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(plain.toCharArray(), salt, iterations, KEY_BITS);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
    }

    private static String b64(byte[] raw) {
        return Base64.getEncoder().encodeToString(raw);
    }
}
