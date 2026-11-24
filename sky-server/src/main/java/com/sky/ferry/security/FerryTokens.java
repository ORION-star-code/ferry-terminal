package com.sky.ferry.security;

import com.sky.utils.JwtUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

@Component
public class FerryTokens {
    private static final String ISSUER = "ferry-terminal";
    private final byte[] key;

    public FerryTokens(@Value("${ferry.jwt.secret}") String encodedKey) {
        try {
            key = Base64.getDecoder().decode(encodedKey);
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("FERRY_JWT_SECRET 必须为 Base64 格式", ex);
        }
        if (key.length < 32) {
            throw new IllegalStateException("FERRY_JWT_SECRET 解码后至少需要 32 字节");
        }
    }

    public String issue(long userId, Instant expiresAt) {
        return JwtUtil.issue(key, ISSUER, Long.toString(userId), UUID.randomUUID().toString(), expiresAt);
    }

    public long subject(String token) {
        if (token.length() > 2048 || !token.matches("[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+")) {
            throw new IllegalArgumentException("令牌格式无效");
        }
        return Long.parseLong(JwtUtil.verify(key, ISSUER, token).getSubject());
    }
}
