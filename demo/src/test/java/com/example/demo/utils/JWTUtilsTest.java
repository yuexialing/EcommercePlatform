package com.example.demo.utils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * JWT 签发/解析的边界:正常、过期、篡改、换密钥、密钥过短。
 */
@DisplayName("JWTUtils 签发与校验")
class JWTUtilsTest {

    private static final String SECRET = "0123456789abcdef0123456789abcdef";

    private JWTUtils jwtUtils;

    @BeforeEach
    void setUp() {
        jwtUtils = new JWTUtils();
        ReflectionTestUtils.setField(jwtUtils, "secret", SECRET);
        ReflectionTestUtils.setField(jwtUtils, "expiration", 60_000L);
        jwtUtils.init();
    }

    @Test
    @DisplayName("正常签发后能解析出 userId 和 version")
    void roundTrip() {
        String token = jwtUtils.generateToken(42, 3);

        JWTUtils.TokenPayload payload = jwtUtils.parseToken(token);

        assertThat(payload).isNotNull();
        assertThat(payload.userId()).isEqualTo(42);
        assertThat(payload.version()).isEqualTo(3);
    }

    @Test
    @DisplayName("token 只包含 userId/版本号,不包含密码等凭据")
    void tokenDoesNotContainPassword() {
        String token = jwtUtils.generateToken(42, 0);

        assertThat(token).doesNotContain("password").doesNotContain("123456");
    }

    @Test
    @DisplayName("过期 token 解析失败返回 null")
    void expiredToken() {
        ReflectionTestUtils.setField(jwtUtils, "expiration", -1_000L);
        String expired = jwtUtils.generateToken(42, 0);

        assertThat(jwtUtils.parseToken(expired)).isNull();
    }

    @Test
    @DisplayName("篡改 token 解析失败返回 null")
    void tamperedToken() {
        String token = jwtUtils.generateToken(42, 0);

        assertThat(jwtUtils.parseToken(token + "x")).isNull();
        assertThat(jwtUtils.parseToken(token.substring(0, token.length() - 2) + "aa")).isNull();
    }

    @Test
    @DisplayName("换密钥签发的 token 验签失败")
    void tokenSignedWithAnotherSecret() {
        JWTUtils other = new JWTUtils();
        ReflectionTestUtils.setField(other, "secret", "ffffffffffffffffffffffffffffffff");
        ReflectionTestUtils.setField(other, "expiration", 60_000L);
        other.init();

        String token = other.generateToken(42, 0);

        assertThat(jwtUtils.parseToken(token)).isNull();
    }

    @Test
    @DisplayName("空/乱码 token 解析失败返回 null,不抛异常")
    void garbageToken() {
        assertThat(jwtUtils.parseToken(null)).isNull();
        assertThat(jwtUtils.parseToken("")).isNull();
        assertThat(jwtUtils.parseToken("not-a-jwt")).isNull();
    }

    @Test
    @DisplayName("密钥不足 32 字节时启动即失败")
    void shortSecretRejected() {
        JWTUtils shortKey = new JWTUtils();
        ReflectionTestUtils.setField(shortKey, "secret", "too-short");
        ReflectionTestUtils.setField(shortKey, "expiration", 60_000L);

        assertThatThrownBy(shortKey::init)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32");
    }
}