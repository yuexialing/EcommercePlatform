package com.example.demo.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

/**
 * 全局异常处理:真实 HTTP 状态码、统一响应体、错误细节不外泄、异常日志可排查。
 */
@DisplayName("GlobalExceptionHandler 异常契约")
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    @DisplayName("业务异常:HTTP 状态码与 body.code 一一对应")
    void businessExceptionUsesRealStatus() {
        for (int code : List.of(400, 401, 403, 404, 409, 500)) {
            ResponseEntity<Result<?>> response =
                    handler.handleBusinessException(new BusinessException(code, "业务失败"));

            assertThat(response.getStatusCode().value()).isEqualTo(code);
            assertThat(response.getBody()).isNotNull();
            assertThat(response.getBody().getCode()).isEqualTo(code);
            assertThat(response.getBody().getMessage()).isEqualTo("业务失败");
        }
    }

    @Test
    @DisplayName("参数类型错误:400 + 参数名")
    void typeMismatch() {
        MethodArgumentTypeMismatchException ex = new MethodArgumentTypeMismatchException(
                "abc", Integer.class, "id", null, new NumberFormatException("bad"));

        ResponseEntity<Result<?>> response = handler.handleTypeMismatch(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getCode()).isEqualTo(400);
        assertThat(response.getBody().getMessage()).isEqualTo("参数格式错误: id");
    }

    @Test
    @DisplayName("缺少必填参数:400 + 参数名")
    void missingParameter() {
        ResponseEntity<Result<?>> response = handler.handleMissingParameter(
                new MissingServletRequestParameterException("page", "Integer"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getCode()).isEqualTo(400);
        assertThat(response.getBody().getMessage()).isEqualTo("缺少参数: page");
    }

    @Test
    @DisplayName("请求体不可读:400,不回显解析细节")
    void unreadableBody() {
        ResponseEntity<Result<?>> response = handler.handleUnreadableBody(
                new HttpMessageNotReadableException("JSON parse error at line 1", new MockHttpInputMessage(new byte[0])));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getCode()).isEqualTo(400);
        assertThat(response.getBody().getMessage()).isEqualTo("请求体格式错误");
    }

    @Test
    @DisplayName("请求方式错误:405 + Allow 头")
    void methodNotSupported() {
        ResponseEntity<Result<?>> response = handler.handleMethodNotSupported(
                new HttpRequestMethodNotSupportedException("GET", List.of("POST")));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getCode()).isEqualTo(405);
        assertThat(response.getBody().getMessage()).isEqualTo("请求方式错误");
        assertThat(response.getHeaders().getAllow()).contains(HttpMethod.POST);
    }

    @Test
    @DisplayName("Content-Type 不支持:415 + body code 415")
    void mediaTypeNotSupported() {
        ResponseEntity<Result<?>> response = handler.handleMediaTypeNotSupported(
                new HttpMediaTypeNotSupportedException(MediaType.APPLICATION_XML, List.of(MediaType.APPLICATION_JSON)));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getCode()).isEqualTo(415);
        assertThat(response.getBody().getMessage()).startsWith("不支持的 Content-Type");
    }

    @Test
    @DisplayName("接口不存在:404 + 路径")
    void noResourceFound() {
        ResponseEntity<Result<?>> response = handler.handleNoResourceFound(
                new NoResourceFoundException(HttpMethod.GET, "/api/not-exist", "api/not-exist"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getCode()).isEqualTo(404);
        assertThat(response.getBody().getMessage()).isEqualTo("接口不存在: /api/not-exist");
    }

    @Test
    @DisplayName("未预期异常:返回真实 500,不泄露 SQL/密钥/堆栈")
    void unexpectedExceptionDoesNotLeakDetails() {
        ResponseEntity<Result<?>> response = handler.handleException(
                new DataAccessResourceFailureException(
                        "Communications link failure: jdbc:mysql://localhost:3306/learn_backend?password=secret"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getCode()).isEqualTo(500);
        assertThat(response.getBody().getMessage()).isEqualTo("系统繁忙，请稍后再试");
        assertThat(response.getBody().getMessage())
                .doesNotContain("jdbc")
                .doesNotContain("password")
                .doesNotContain("Communications link failure");
    }

    @Test
    @DisplayName("未预期异常:ERROR 日志保留异常对象,便于排查")
    void unexpectedExceptionIsLoggedWithStacktrace() {
        Logger logger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            handler.handleException(new IllegalStateException("root cause for troubleshooting"));
        } finally {
            logger.detachAppender(appender);
        }

        assertThat(appender.list).isNotEmpty();
        ILoggingEvent event = appender.list.get(appender.list.size() - 1);
        assertThat(event.getLevel()).isEqualTo(Level.ERROR);
        assertThat(event.getFormattedMessage()).isEqualTo("系统内部异常");
        assertThat(event.getThrowableProxy()).isNotNull();
        assertThat(event.getThrowableProxy().getMessage()).isEqualTo("root cause for troubleshooting");
    }
}