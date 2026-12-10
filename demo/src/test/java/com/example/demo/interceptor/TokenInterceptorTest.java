package com.example.demo.interceptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.method.HandlerMethod;

import com.example.demo.common.BusinessException;
import com.example.demo.context.UserContext;
import com.example.demo.entity.User;
import com.example.demo.mapper.UserMapper;
import com.example.demo.utils.JWTUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 鉴权拦截器单元测试:未登录、伪造/过期 token、退出/改密后的版本号失效。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("TokenInterceptor 鉴权规则")
class TokenInterceptorTest {

    private static final String AUTH = "Authorization";
    private static final int USER_ID = 7;

    @Mock
    private JWTUtils jwtUtils;

    @Mock
    private UserMapper userMapper;

    @Mock
    private HttpServletRequest request;

    @Mock
    private HttpServletResponse response;

    @InjectMocks
    private TokenInterceptor interceptor;

    private final HandlerMethod handler = mock(HandlerMethod.class);

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    private User user(int id, Integer version) {
        User user = new User();
        user.setId(id);
        user.setTokenVersion(version);
        return user;
    }

    @Test
    @DisplayName("非 Controller 方法直接放行")
    void nonHandlerMethodPasses() throws Exception {
        assertThat(interceptor.preHandle(request, response, new Object())).isTrue();
        verifyNoInteractions(jwtUtils, userMapper);
    }

    @Test
    @DisplayName("OPTIONS 预检请求直接放行")
    void optionsPasses() throws Exception {
        when(request.getMethod()).thenReturn("OPTIONS");

        assertThat(interceptor.preHandle(request, response, handler)).isTrue();
        verifyNoInteractions(jwtUtils, userMapper);
    }

    @Test
    @DisplayName("缺少 Authorization:401 未登录")
    void missingHeader() {
        when(request.getMethod()).thenReturn("GET");

        assertThatThrownBy(() -> interceptor.preHandle(request, response, handler))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", 401)
                .hasMessage("未登录，请先登录");
    }

    @Test
    @DisplayName("Authorization 不是 Bearer 格式:401")
    void wrongScheme() {
        when(request.getMethod()).thenReturn("GET");
        when(request.getHeader(AUTH)).thenReturn("Token abc");

        assertThatThrownBy(() -> interceptor.preHandle(request, response, handler))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", 401);
    }

    @Test
    @DisplayName("token 伪造/过期(解析为 null):401 登录已失效")
    void invalidToken() {
        when(request.getMethod()).thenReturn("GET");
        when(request.getHeader(AUTH)).thenReturn("Bearer bad-token");
        when(jwtUtils.parseToken("bad-token")).thenReturn(null);

        assertThatThrownBy(() -> interceptor.preHandle(request, response, handler))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", 401)
                .hasMessage("登录已失效，请重新登录");
    }

    @Test
    @DisplayName("token 对应用户已被删除:401 登录已失效")
    void userDeleted() {
        when(request.getMethod()).thenReturn("GET");
        when(request.getHeader(AUTH)).thenReturn("Bearer token");
        when(jwtUtils.parseToken("token")).thenReturn(new JWTUtils.TokenPayload(USER_ID, 0));
        when(userMapper.findById(USER_ID)).thenReturn(null);

        assertThatThrownBy(() -> interceptor.preHandle(request, response, handler))
                .isInstanceOf(BusinessException.class)
                .hasMessage("登录已失效，请重新登录");
    }

    @Test
    @DisplayName("token 版本号与库里不一致(退出/改密/注销后):401")
    void tokenVersionMismatch() {
        when(request.getMethod()).thenReturn("GET");
        when(request.getHeader(AUTH)).thenReturn("Bearer token");
        when(jwtUtils.parseToken("token")).thenReturn(new JWTUtils.TokenPayload(USER_ID, 0));
        when(userMapper.findById(USER_ID)).thenReturn(user(USER_ID, 1));

        assertThatThrownBy(() -> interceptor.preHandle(request, response, handler))
                .isInstanceOf(BusinessException.class)
                .hasMessage("登录已失效，请重新登录");
    }

    @Test
    @DisplayName("库里 token_version 为 null:视为失效")
    void nullTokenVersion() {
        when(request.getMethod()).thenReturn("GET");
        when(request.getHeader(AUTH)).thenReturn("Bearer token");
        when(jwtUtils.parseToken("token")).thenReturn(new JWTUtils.TokenPayload(USER_ID, 0));
        when(userMapper.findById(USER_ID)).thenReturn(user(USER_ID, null));

        assertThatThrownBy(() -> interceptor.preHandle(request, response, handler))
                .isInstanceOf(BusinessException.class)
                .hasMessage("登录已失效，请重新登录");
    }

    @Test
    @DisplayName("合法 token:放行并写入当前用户上下文")
    void validTokenSetsContext() throws Exception {
        when(request.getMethod()).thenReturn("GET");
        when(request.getHeader(AUTH)).thenReturn("Bearer token");
        when(jwtUtils.parseToken("token")).thenReturn(new JWTUtils.TokenPayload(USER_ID, 2));
        when(userMapper.findById(USER_ID)).thenReturn(user(USER_ID, 2));

        assertThat(interceptor.preHandle(request, response, handler)).isTrue();
        assertThat(UserContext.getUserId()).isEqualTo(USER_ID);
    }

    @Test
    @DisplayName("afterCompletion 清空 ThreadLocal,避免线程复用串用户")
    void afterCompletionClearsContext() throws Exception {
        UserContext.setUserId(USER_ID);

        interceptor.afterCompletion(request, response, handler, null);

        assertThat(UserContext.getUserId()).isNull();
    }
}