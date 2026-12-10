package com.example.demo.utils;

import java.nio.charset.StandardCharsets;
import java.util.Date;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;

@Slf4j 
@Component
public class JWTUtils {

    //密钥从配置读取,生产环境用环境变量 JWT_SECRET 覆盖
    @Value("${jwt.secret}")
    private String secret;

    //token 有效期(毫秒)
    @Value("${jwt.expiration}")
    private long expiration;

    private SecretKey key;

    @PostConstruct
    public void init() {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("jwt.secret 至少需要 32 字节");
        }
        this.key = new SecretKeySpec(bytes, "HmacSHA256");
    }

    //签发token:带上用户的 token 版本号
    public String generateToken(Integer userId, int tokenVersion) {
        log.info("生成Token: " + userId);
        Date now = new Date();
        return Jwts.builder()
                .setSubject(String.valueOf(userId))
                .claim("ver", tokenVersion)
                .setIssuedAt(now)
                .setExpiration(new Date(now.getTime() + expiration))
                .signWith(SignatureAlgorithm.HS256, key)
                .compact();
    }

    //解析token:验签 + 校验过期,失败(伪造/过期/格式错)一律返回 null
    public TokenPayload parseToken(String token) {
        try
        {
            Claims claims = Jwts.parser()
                    .setSigningKey(key)
                    .parseClaimsJws(token)
                    .getBody();
            Integer userId = Integer.valueOf(claims.getSubject());
            Object ver = claims.get("ver");
            int version = (ver instanceof Number n) ? n.intValue() : 0;
            return new TokenPayload(userId, version);
        } catch (Exception e) {
            log.warn("token解析失败: " + e.getMessage());
            return null;
        }
    }

    //解析结果:用户id + 签发时的版本号
    public record TokenPayload(Integer userId, int version) {}
}