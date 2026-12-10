package com.example.demo.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;

import com.example.demo.controller.AuthController;
import com.example.demo.entity.Todo;
import com.example.demo.entity.User;
import com.example.demo.service.UserService;
import com.fasterxml.jackson.databind.ObjectMapper;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

/**
 * 安全契约:响应不泄密、日志不落密码/token、配置示例不含真实密钥。
 */
@DisplayName("安全与日志契约")
class SecurityContractTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("User 序列化不包含 password / tokenVersion")
    void userJsonHidesSecrets() throws Exception {
        User user = new User();
        user.setId(1);
        user.setName("alice");
        user.setPassword("$2a$10$super-secret-hash");
        user.setTokenVersion(3);

        String json = objectMapper.writeValueAsString(user);

        assertThat(json).contains("\"name\":\"alice\"");
        assertThat(json).doesNotContain("password");
        assertThat(json).doesNotContain("tokenVersion");
        assertThat(json).doesNotContain("super-secret-hash");
    }

    @Test
    @DisplayName("Todo 序列化不包含内部 userId / 请求字段 clearDue")
    void todoJsonHidesInternalFields() throws Exception {
        Todo todo = new Todo();
        todo.setId(1);
        todo.setUserId(7);
        todo.setTitle("t");
        todo.setContent("c");
        todo.setStatus(false);
        todo.setClearDue(true);

        String json = objectMapper.writeValueAsString(todo);

        assertThat(json).contains("\"title\":\"t\"");
        assertThat(json).doesNotContain("userId");
        assertThat(json).doesNotContain("clearDue");
    }

    @Test
    @DisplayName("User.toString 不含密码,避免日志打印实体时泄露")
    void userToStringExcludesPassword() {
        User user = new User();
        user.setId(1);
        user.setName("alice");
        user.setPassword("PlaintextPassword!123");

        assertThat(user.toString()).doesNotContain("PlaintextPassword!123");
    }

    @Test
    @DisplayName("登录成功日志不包含密码或 token")
    void loginLogDoesNotLeakCredentials() {
        UserService userService = mock(UserService.class);
        when(userService.login("alice", "S3cret!")).thenReturn("header.payload.signature");
        AuthController controller = new AuthController(userService);

        Logger logger = (Logger) LoggerFactory.getLogger(AuthController.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            controller.login(Map.of("name", "alice", "password", "S3cret!"));
        } finally {
            logger.detachAppender(appender);
        }

        List<String> messages = appender.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
        assertThat(messages).isNotEmpty();
        assertThat(messages).noneMatch(m -> m.contains("S3cret!"));
        assertThat(messages).noneMatch(m -> m.contains("header.payload.signature"));
    }

    @Test
    @DisplayName("application.yml 使用环境变量占位符,不写死数据库密码/真实密钥")
    void configUsesPlaceholders() throws Exception {
        String yml = new String(new ClassPathResource("application.yml")
                .getInputStream().readAllBytes(), StandardCharsets.UTF_8);

        assertThat(yml).containsPattern("(?m)^\\s*password:\\s*\\$\\{DB_PASSWORD(?::[^}]*)?}");
        assertThat(yml).containsPattern("(?m)^\\s*username:\\s*\\$\\{DB_USERNAME(?::[^}]*)?}");
        assertThat(yml).containsPattern("(?m)^\\s*secret:\\s*\\$\\{JWT_SECRET");
        // 不能再出现 "password: 明文" 这类配置
        assertThat(yml).doesNotMatch("(?m)^\\s*password:\\s*(?!\\$\\{)[^\\s#]+");
    }

    @Test
    @DisplayName("配置指向正确的小写 mapper 目录,并开启空库建表")
    void configUsesCorrectMapperPathAndSchemaInit() throws Exception {
        String yml = new String(new ClassPathResource("application.yml")
                .getInputStream().readAllBytes(), StandardCharsets.UTF_8);

        assertThat(yml).contains("mapper-locations: classpath:mapper/*.xml");
        assertThat(yml).containsPattern("(?m)^\\s*mode:\\s*always");
        assertThat(yml).doesNotMatch("(?m)^\\s*log-impl:\\s*org\\.apache\\.ibatis\\.logging\\.stdout\\.StdOutImpl");
        assertThat(yml).containsPattern("(?m)^\\s*com\\.example\\.demo\\.mapper:\\s*info");
    }
}