package com.sky.utils;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import java.time.Instant;
import java.util.Date;

public class JwtUtil {
    public static String issue(byte[] key, String issuer, String subject, String id, Instant expiresAt) {
        return Jwts.builder()
                .setIssuer(issuer)
                .setSubject(subject)
                .setId(id)
                .setIssuedAt(new Date())
                .setExpiration(Date.from(expiresAt))
                .signWith(SignatureAlgorithm.HS256, key)
                .compact();
    }

    public static Claims verify(byte[] key, String issuer, String token) {
        Jws<Claims> signed = Jwts.parser().requireIssuer(issuer).setSigningKey(key).parseClaimsJws(token);
        if (!"HS256".equals(signed.getHeader().getAlgorithm()) || signed.getBody().getExpiration() == null) {
            throw new IllegalArgumentException("令牌签名算法或有效期无效");
        }
        return signed.getBody();
    }
}
