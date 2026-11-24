package com.sky.ferry.security;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

public final class FerryCredentials {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String PASSWORD_PREFIX = "pbkdf2-sha256";
    private static final int ITERATIONS = 600_000;

    private FerryCredentials() {
    }

    public static String hashPassword(String password) {
        byte[] salt = randomBytes(16);
        return PASSWORD_PREFIX + "$" + Base64.getEncoder().encodeToString(salt)
                + "$" + Base64.getEncoder().encodeToString(derive(password, salt));
    }

    public static boolean matchesPassword(String password, String stored) {
        if (password == null || password.length() > 128 || stored == null) {
            return false;
        }
        String[] fields = stored.split("\\$", -1);
        if (fields.length != 3 || !PASSWORD_PREFIX.equals(fields[0])) {
            return false;
        }
        try {
            byte[] salt = Base64.getDecoder().decode(fields[1]);
            byte[] expected = Base64.getDecoder().decode(fields[2]);
            return MessageDigest.isEqual(expected, derive(password, salt));
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    public static String newToken() {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes(32));
    }

    public static String hashToken(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII));
            char[] hex = "0123456789abcdef".toCharArray();
            char[] result = new char[digest.length * 2];
            for (int i = 0; i < digest.length; i++) {
                int value = digest[i] & 0xff;
                result[i * 2] = hex[value >>> 4];
                result[i * 2 + 1] = hex[value & 0xf];
            }
            return new String(result);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("无法计算会话令牌摘要", ex);
        }
    }

    private static byte[] randomBytes(int size) {
        byte[] bytes = new byte[size];
        RANDOM.nextBytes(bytes);
        return bytes;
    }

    private static byte[] derive(String password, byte[] salt) {
        PBEKeySpec key = new PBEKeySpec(password.toCharArray(), salt, ITERATIONS, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(key).getEncoded();
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("无法计算密码摘要", ex);
        } finally {
            key.clearPassword();
        }
    }
}
