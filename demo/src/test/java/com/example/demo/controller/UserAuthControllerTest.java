package com.example.demo.controller;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.example.demo.common.BusinessException;
import com.example.demo.entity.User;
import com.example.demo.mapper.UserMapper;
import com.example.demo.service.UserService;
import com.example.demo.utils.JWTUtils;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 注册/登录/退出/个人信息/改密 的接口层测试。
 * Service 用 Mock,重点断言 HTTP 状态、业务码、提示文案、敏感字段不返回。
 */
@WebMvcTest(controllers = { AuthController.class, UserController.class })
@DisplayName("认证与用户接口契约")
class UserAuthControllerTest {

    private static final String AUTH = "Authorization";
    private static final String TOKEN = "valid-token";
    private static final int USER_ID = 7;

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @MockitoBean
    private UserService userService;

    @MockitoBean
    private JWTUtils jwtUtils;

    @MockitoBean
    private UserMapper userMapper;

    private User user;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(USER_ID);
        user.setName("alice");
        user.setPassword("$2a$10$not-a-real-hash-but-must-not-leak");
        user.setTokenVersion(0);

        lenient().when(jwtUtils.parseToken(TOKEN)).thenReturn(new JWTUtils.TokenPayload(USER_ID, 0));
        lenient().when(userMapper.findById(USER_ID)).thenReturn(user);
    }

    private String body(Object... kv) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            map.put((String) kv[i], kv[i + 1]);
        }
        try {
            return objectMapper.writeValueAsString(map);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    // ---------------- 注册 ----------------

    @Test
    @DisplayName("注册成功:code 200 且调用 Service")
    void registerSuccess() throws Exception {
        doNothing().when(userService).register("alice", "123456");

        mockMvc.perform(post("/api/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("name", "alice", "password", "123456")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.message").value("成功"))
                .andExpect(jsonPath("$.data").doesNotExist());

        verify(userService).register("alice", "123456");
    }

    @Test
    @DisplayName("重复注册:code 409")
    void registerDuplicate() throws Exception {
        doThrow(new BusinessException(409, "用户名已存在"))
                .when(userService).register("alice", "123456");

        mockMvc.perform(post("/api/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("name", "alice", "password", "123456")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.message").value("用户名已存在"));
    }

    @Test
    @DisplayName("注册非法参数:空用户名/超长用户名/空密码/密码过短/密码过长")
    void registerInvalidParams() throws Exception {
        assertBadRequest("/api/users", body("name", "", "password", "123456"), "用户名不能为空");
        assertBadRequest("/api/users", body("name", "   ", "password", "123456"), "用户名不能为空");
        assertBadRequest("/api/users", body("name", "a".repeat(51), "password", "123456"),
                "用户名不能超过50个字符");
        assertBadRequest("/api/users", body("name", "alice", "password", ""), "密码不能为空");
        assertBadRequest("/api/users", body("name", "alice", "password", "12345"), "密码长度不能小于6位");
        assertBadRequest("/api/users", body("name", "alice", "password", "p".repeat(65)),
                "密码长度不能超过64位");

        verifyNoInteractions(userService);
    }

    @Test
    @DisplayName("注册请求体不是合法 JSON:code 400")
    void registerMalformedJson() throws Exception {
        mockMvc.perform(post("/api/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("请求体格式错误"));

        verifyNoInteractions(userService);
    }

    // ---------------- 登录 ----------------

    @Test
    @DisplayName("登录成功:返回 token,不返回密码字段")
    void loginSuccess() throws Exception {
        when(userService.login("alice", "123456")).thenReturn("aaa.bbb.ccc");

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("name", "alice", "password", "123456")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data").value("aaa.bbb.ccc"))
                .andExpect(jsonPath("$.data.password").doesNotExist());

        verify(userService).login("alice", "123456");
    }

    @Test
    @DisplayName("密码错误:HTTP 401 + code 401")
    void loginWrongPassword() throws Exception {
        when(userService.login("alice", "wrong"))
                .thenThrow(new BusinessException(401, "用户名或密码错误"));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("name", "alice", "password", "wrong")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.message").value("用户名或密码错误"));
    }

    @Test
    @DisplayName("用户不存在:HTTP 401 + code 401")
    void loginUnknownUser() throws Exception {
        when(userService.login("nobody", "123456"))
                .thenThrow(new BusinessException(401, "用户不存在"));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("name", "nobody", "password", "123456")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.message").value("用户不存在"));
    }

    @Test
    @DisplayName("登录非法参数:空用户名/超长用户名/空密码")
    void loginInvalidParams() throws Exception {
        assertBadRequest("/api/auth/login", body("name", "", "password", "123456"), "用户名不能为空");
        assertBadRequest("/api/auth/login", body("name", "a".repeat(51), "password", "123456"),
                "用户名不能超过50个字符");
        assertBadRequest("/api/auth/login", body("name", "alice"), "密码不能为空");

        verifyNoInteractions(userService);
    }

    @Test
    @DisplayName("登录请求体为空:code 400")
    void loginEmptyBody() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    // ---------------- 退出 / token 失效 ----------------

    @Test
    @DisplayName("退出成功:调用 logout 并清空当前上下文")
    void logoutSuccess() throws Exception {
        mockMvc.perform(post("/api/auth/logout").header(AUTH, "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        verify(userService).logout(USER_ID);
        org.assertj.core.api.Assertions.assertThat(com.example.demo.context.UserContext.getUserId()).isNull();
    }

    @Test
    @DisplayName("未登录退出:HTTP 401")
    void logoutWithoutToken() throws Exception {
        mockMvc.perform(post("/api/auth/logout"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.message").value("未登录，请先登录"));

        verify(userService, never()).logout(org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    @DisplayName("退出后旧 token 再访问受保护接口:HTTP 401")
    void oldTokenInvalidAfterLogout() throws Exception {
        // 退出前:token 版本 0,校验通过
        mockMvc.perform(post("/api/auth/logout").header(AUTH, "Bearer " + TOKEN))
                .andExpect(status().isOk());

        // 模拟 logout 把 token_version +1
        User bumped = new User();
        bumped.setId(USER_ID);
        bumped.setName("alice");
        bumped.setTokenVersion(1);
        when(userMapper.findById(USER_ID)).thenReturn(bumped);

        mockMvc.perform(get("/api/users/me").header(AUTH, "Bearer " + TOKEN))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.message").value("登录已失效，请重新登录"));

        verify(userService, never()).findById(USER_ID);
    }

    @Test
    @DisplayName("token 被伪造/过期:HTTP 401")
    void invalidTokenRejected() throws Exception {
        when(jwtUtils.parseToken("bad-token")).thenReturn(null);

        mockMvc.perform(get("/api/users/me").header(AUTH, "Bearer bad-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.message").value("登录已失效，请重新登录"));
    }

    // ---------------- 个人信息 ----------------

    @Test
    @DisplayName("查看个人信息:不返回 password / tokenVersion")
    void meHidesSensitiveFields() throws Exception {
        when(userService.findById(USER_ID)).thenReturn(user);

        mockMvc.perform(get("/api/users/me").header(AUTH, "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.id").value(USER_ID))
                .andExpect(jsonPath("$.data.name").value("alice"))
                .andExpect(jsonPath("$.data.password").doesNotExist())
                .andExpect(jsonPath("$.data.tokenVersion").doesNotExist());
    }

    @Test
    @DisplayName("按 id 查自己:成功")
    void getUserByIdSelf() throws Exception {
        when(userService.findById(USER_ID)).thenReturn(user);

        mockMvc.perform(get("/api/users/" + USER_ID).header(AUTH, "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.name").value("alice"));
    }

    @Test
    @DisplayName("按 id 查别人:code 403,不调用 Service")
    void getUserByIdOther() throws Exception {
        mockMvc.perform(get("/api/users/8").header(AUTH, "Bearer " + TOKEN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403))
                .andExpect(jsonPath("$.message").value("只能查看自己的信息"));

        verify(userService, never()).findById(8);
    }

    @Test
    @DisplayName("按 id 查用户:id 非数字 code 400")
    void getUserByIdNonNumeric() throws Exception {
        mockMvc.perform(get("/api/users/abc").header(AUTH, "Bearer " + TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("参数格式错误: id"));
    }

    @Test
    @DisplayName("未登录访问个人信息:HTTP 401")
    void meWithoutToken() throws Exception {
        mockMvc.perform(get("/api/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.message").value("未登录，请先登录"));

        verifyNoInteractions(userService);
    }

    // ---------------- 修改用户名 ----------------

    @Test
    @DisplayName("修改用户名成功:返回新名字")
    void updateProfileSuccess() throws Exception {
        User renamed = new User();
        renamed.setId(USER_ID);
        renamed.setName("alice2");
        renamed.setTokenVersion(0);
        when(userService.updateProfile(USER_ID, "alice2")).thenReturn(renamed);

        mockMvc.perform(put("/api/users/me")
                        .header(AUTH, "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("name", "alice2")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.name").value("alice2"))
                .andExpect(jsonPath("$.data.password").doesNotExist());

        verify(userService).updateProfile(USER_ID, "alice2");
    }

    @Test
    @DisplayName("改名为已存在的用户名:code 409")
    void updateProfileDuplicate() throws Exception {
        when(userService.updateProfile(USER_ID, "bob"))
                .thenThrow(new BusinessException(409, "用户名已存在"));

        mockMvc.perform(put("/api/users/me")
                        .header(AUTH, "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("name", "bob")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.message").value("用户名已存在"));
    }

    @Test
    @DisplayName("改名为空/超长:code 400")
    void updateProfileInvalidName() throws Exception {
        assertBadRequest("/api/users/me", body("name", ""), "用户名不能为空", true);
        assertBadRequest("/api/users/me", body("name", "a".repeat(51)), "用户名不能超过50个字符", true);

        verify(userService, never()).updateProfile(org.mockito.ArgumentMatchers.anyInt(), anyString());
    }

    // ---------------- 修改密码 ----------------

    @Test
    @DisplayName("修改密码成功:调用 Service,返回 code 200")
    void updatePasswordSuccess() throws Exception {
        mockMvc.perform(put("/api/users/me/password")
                        .header(AUTH, "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("oldPassword", "123456", "newPassword", "654321")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        verify(userService).updatePassword(USER_ID, "123456", "654321");
    }

    @Test
    @DisplayName("旧密码错误:code 400,不泄露哪个字段错")
    void updatePasswordWrongOld() throws Exception {
        doThrow(new BusinessException(400, "旧密码错误"))
                .when(userService).updatePassword(USER_ID, "wrong", "654321");

        mockMvc.perform(put("/api/users/me/password")
                        .header(AUTH, "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("oldPassword", "wrong", "newPassword", "654321")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("旧密码错误"));
    }

    @Test
    @DisplayName("改密参数非法:旧/新密码为空、新密码过短/过长")
    void updatePasswordInvalidParams() throws Exception {
        assertBadRequest("/api/users/me/password",
                body("oldPassword", "", "newPassword", "654321"), "旧密码不能为空", true);
        assertBadRequest("/api/users/me/password",
                body("oldPassword", "123456", "newPassword", ""), "新密码不能为空", true);
        assertBadRequest("/api/users/me/password",
                body("oldPassword", "123456", "newPassword", "12345"), "新密码长度需在6-64位之间", true);
        assertBadRequest("/api/users/me/password",
                body("oldPassword", "123456", "newPassword", "p".repeat(65)), "新密码长度需在6-64位之间", true);

        verifyNoInteractions(userService);
    }

    // ---------------- 注销账号 ----------------

    @Test
    @DisplayName("注销账号成功:调用 Service")
    void deleteAccountSuccess() throws Exception {
        mockMvc.perform(delete("/api/users/me").header(AUTH, "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        verify(userService).deleteAccount(USER_ID);
    }

    @Test
    @DisplayName("未登录注销:HTTP 401")
    void deleteAccountWithoutToken() throws Exception {
        mockMvc.perform(delete("/api/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));

        verify(userService, never()).deleteAccount(org.mockito.ArgumentMatchers.anyInt());
    }

    private void assertBadRequest(String path, String json, String message) throws Exception {
        assertBadRequest(path, json, message, false);
    }

    private void assertBadRequest(String path, String json, String message, boolean withToken) throws Exception {
        var request = post(path);
        if (withToken) {
            request = put(path).header(AUTH, "Bearer " + TOKEN);
        } else {
            request = post(path);
        }
        mockMvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value(message));
    }
}