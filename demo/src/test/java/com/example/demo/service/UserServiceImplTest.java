package com.example.demo.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.core.annotation.AnnotatedElementUtils;

import com.example.demo.common.BusinessException;
import com.example.demo.entity.User;
import com.example.demo.mapper.TodoMapper;
import com.example.demo.mapper.UserMapper;
import com.example.demo.service.impl.UserServiceImpl;
import com.example.demo.utils.JWTUtils;

/**
 * 用户业务规则单元测试:Mapper 与 JWT 用 Mock,BCrypt 用真实实现验证“密文落库”。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("UserServiceImpl 业务规则")
class UserServiceImplTest {

    private static final int USER_ID = 7;
    private static final String RAW_PASSWORD = "123456";

    @Mock
    private UserMapper userMapper;

    @Mock
    private TodoMapper todoMapper;

    @Mock
    private JWTUtils jwtUtils;

    private PasswordEncoder passwordEncoder;
    private UserServiceImpl userService;

    @BeforeEach
    void setUp() {
        //强度 4 仅用于测试提速,生产使用默认 10
        passwordEncoder = new BCryptPasswordEncoder(4);
        userService = new UserServiceImpl(userMapper, todoMapper, passwordEncoder, jwtUtils);
    }

    private User user(int id, String name, String rawPassword, int tokenVersion) {
        User user = new User();
        user.setId(id);
        user.setName(name);
        user.setPassword(passwordEncoder.encode(rawPassword));
        user.setTokenVersion(tokenVersion);
        return user;
    }

    // ---------------- 注册 ----------------

    @Test
    @DisplayName("注册成功:库里只存 BCrypt 密文,不存明文")
    void registerStoresBcryptHash() {
        when(userMapper.findByName("alice")).thenReturn(null);
        when(userMapper.insertUser(any(User.class))).thenReturn(1);

        userService.register("alice", RAW_PASSWORD);

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userMapper).insertUser(captor.capture());
        User saved = captor.getValue();
        assertThat(saved.getName()).isEqualTo("alice");
        assertThat(saved.getPassword()).isNotEqualTo(RAW_PASSWORD);
        assertThat(saved.getPassword()).startsWith("$2");
        assertThat(passwordEncoder.matches(RAW_PASSWORD, saved.getPassword())).isTrue();
    }

    @Test
    @DisplayName("重复注册:先查重命中,返回 409,不写库")
    void registerDuplicateByPreCheck() {
        when(userMapper.findByName("alice")).thenReturn(user(1, "alice", RAW_PASSWORD, 0));

        assertThatThrownBy(() -> userService.register("alice", RAW_PASSWORD))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", 409)
                .hasMessage("用户名已存在");

        verify(userMapper, never()).insertUser(any());
    }

    @Test
    @DisplayName("并发重复注册:唯一键冲突转 409")
    void registerDuplicateByUniqueConstraint() {
        when(userMapper.findByName("alice")).thenReturn(null);
        when(userMapper.insertUser(any(User.class))).thenThrow(new DuplicateKeyException("uk_username"));

        assertThatThrownBy(() -> userService.register("alice", RAW_PASSWORD))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", 409)
                .hasMessage("用户名已存在");
    }

    @Test
    @DisplayName("注册写库影响行数为 0:必须失败,不能返回成功")
    void registerFailsWhenInsertReturnsZero() {
        when(userMapper.findByName("alice")).thenReturn(null);
        when(userMapper.insertUser(any(User.class))).thenReturn(0);

        assertThatThrownBy(() -> userService.register("alice", RAW_PASSWORD))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", 500)
                .hasMessage("注册失败，请稍后重试");
    }

    @Test
    @DisplayName("注册时数据库异常:原样向上抛,不吞异常")
    void registerPropagatesDatabaseException() {
        when(userMapper.findByName("alice")).thenReturn(null);
        when(userMapper.insertUser(any(User.class)))
                .thenThrow(new DataAccessResourceFailureException("db down"));

        assertThatThrownBy(() -> userService.register("alice", RAW_PASSWORD))
                .isInstanceOf(DataAccessResourceFailureException.class)
                .hasMessageContaining("db down");
    }

    // ---------------- 登录 ----------------

    @Test
    @DisplayName("登录成功:签发 token 时带上库里 token_version")
    void loginSuccess() {
        User user = user(USER_ID, "alice", RAW_PASSWORD, 3);
        when(userMapper.findByName("alice")).thenReturn(user);
        when(jwtUtils.generateToken(USER_ID, 3)).thenReturn("jwt-token");

        String token = userService.login("alice", RAW_PASSWORD);

        assertThat(token).isEqualTo("jwt-token");
        verify(jwtUtils).generateToken(USER_ID, 3);
    }

    @Test
    @DisplayName("用户不存在:返回 401,不签发 token")
    void loginUnknownUser() {
        when(userMapper.findByName("nobody")).thenReturn(null);

        assertThatThrownBy(() -> userService.login("nobody", RAW_PASSWORD))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", 401)
                .hasMessage("用户不存在");

        verifyNoInteractions(jwtUtils);
    }

    @Test
    @DisplayName("密码错误:返回 401,不签发 token")
    void loginWrongPassword() {
        when(userMapper.findByName("alice")).thenReturn(user(USER_ID, "alice", RAW_PASSWORD, 0));

        assertThatThrownBy(() -> userService.login("alice", "wrong-password"))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", 401)
                .hasMessage("用户名或密码错误");

        verifyNoInteractions(jwtUtils);
    }

    @Test
    @DisplayName("token_version 为 null 时按 0 签发")
    void loginNullTokenVersionTreatedAsZero() {
        User user = user(USER_ID, "alice", RAW_PASSWORD, 0);
        user.setTokenVersion(null);
        when(userMapper.findByName("alice")).thenReturn(user);
        when(jwtUtils.generateToken(USER_ID, 0)).thenReturn("jwt-token");

        assertThat(userService.login("alice", RAW_PASSWORD)).isEqualTo("jwt-token");
    }

    // ---------------- 退出 ----------------

    @Test
    @DisplayName("退出成功:token_version +1")
    void logoutSuccess() {
        when(userMapper.bumpTokenVersion(USER_ID)).thenReturn(1);

        userService.logout(USER_ID);

        verify(userMapper).bumpTokenVersion(USER_ID);
    }

    @Test
    @DisplayName("退出时用户不存在:返回 404,不能假装成功")
    void logoutUserMissing() {
        when(userMapper.bumpTokenVersion(USER_ID)).thenReturn(0);

        assertThatThrownBy(() -> userService.logout(USER_ID))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", 404);
    }

    // ---------------- 查询 ----------------

    @Test
    @DisplayName("按 id 查用户:不存在返回 404")
    void findByIdMissing() {
        when(userMapper.findById(99)).thenReturn(null);

        assertThatThrownBy(() -> userService.findById(99))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", 404);
    }

    // ---------------- 修改用户名 ----------------

    @Test
    @DisplayName("改名成功:返回新名字,旧 token 仍有效")
    void updateProfileSuccess() {
        User before = user(USER_ID, "alice", RAW_PASSWORD, 0);
        User after = user(USER_ID, "alice2", RAW_PASSWORD, 0);
        when(userMapper.findById(USER_ID)).thenReturn(before, after);
        when(userMapper.findByName("alice2")).thenReturn(null);
        when(userMapper.updateName(USER_ID, "alice2")).thenReturn(1);

        User result = userService.updateProfile(USER_ID, "alice2");

        assertThat(result.getName()).isEqualTo("alice2");
        verify(userMapper).updateName(USER_ID, "alice2");
    }

    @Test
    @DisplayName("改名:改成别人的名字返回 409")
    void updateProfileDuplicate() {
        when(userMapper.findById(USER_ID)).thenReturn(user(USER_ID, "alice", RAW_PASSWORD, 0));
        when(userMapper.findByName("bob")).thenReturn(user(8, "bob", RAW_PASSWORD, 0));

        assertThatThrownBy(() -> userService.updateProfile(USER_ID, "bob"))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", 409);

        verify(userMapper, never()).updateName(anyInt(), anyString());
    }

    @Test
    @DisplayName("改名:改成自己原来的名字允许")
    void updateProfileSameNameAllowed() {
        User before = user(USER_ID, "alice", RAW_PASSWORD, 0);
        when(userMapper.findById(USER_ID)).thenReturn(before, before);
        when(userMapper.findByName("alice")).thenReturn(before);
        when(userMapper.updateName(USER_ID, "alice")).thenReturn(1);

        assertThat(userService.updateProfile(USER_ID, "alice").getName()).isEqualTo("alice");
    }

    @Test
    @DisplayName("改名:数据库影响行数 0 返回 404")
    void updateProfileMissing() {
        when(userMapper.findById(USER_ID)).thenReturn(user(USER_ID, "alice", RAW_PASSWORD, 0));
        when(userMapper.findByName("alice2")).thenReturn(null);
        when(userMapper.updateName(USER_ID, "alice2")).thenReturn(0);

        assertThatThrownBy(() -> userService.updateProfile(USER_ID, "alice2"))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", 404);
    }

    @Test
    @DisplayName("改名并发撞唯一键:409")
    void updateProfileDuplicateKeyRace() {
        when(userMapper.findById(USER_ID)).thenReturn(user(USER_ID, "alice", RAW_PASSWORD, 0));
        when(userMapper.findByName("bob")).thenReturn(null);
        when(userMapper.updateName(USER_ID, "bob")).thenThrow(new DuplicateKeyException("uk_username"));

        assertThatThrownBy(() -> userService.updateProfile(USER_ID, "bob"))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", 409);
    }

    // ---------------- 修改密码 ----------------

    @Test
    @DisplayName("改密成功:新密码重新 BCrypt,且 token_version +1")
    void updatePasswordSuccess() {
        User user = user(USER_ID, "alice", RAW_PASSWORD, 0);
        when(userMapper.findById(USER_ID)).thenReturn(user);
        when(userMapper.updateUser(any(User.class))).thenReturn(1);
        when(userMapper.bumpTokenVersion(USER_ID)).thenReturn(1);

        userService.updatePassword(USER_ID, RAW_PASSWORD, "654321");

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userMapper).updateUser(captor.capture());
        String stored = captor.getValue().getPassword();
        assertThat(stored).isNotEqualTo("654321");
        assertThat(passwordEncoder.matches("654321", stored)).isTrue();
        assertThat(passwordEncoder.matches(RAW_PASSWORD, stored)).isFalse();
        verify(userMapper).bumpTokenVersion(USER_ID);
    }

    @Test
    @DisplayName("旧密码错误:400,不更新密码")
    void updatePasswordWrongOld() {
        when(userMapper.findById(USER_ID)).thenReturn(user(USER_ID, "alice", RAW_PASSWORD, 0));

        assertThatThrownBy(() -> userService.updatePassword(USER_ID, "wrong", "654321"))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", 400)
                .hasMessage("旧密码错误");

        verify(userMapper, never()).updateUser(any());
        verify(userMapper, never()).bumpTokenVersion(anyInt());
    }

    @Test
    @DisplayName("新密码长度不合法:400")
    void updatePasswordInvalidLength() {
        when(userMapper.findById(USER_ID)).thenReturn(user(USER_ID, "alice", RAW_PASSWORD, 0));

        assertThatThrownBy(() -> userService.updatePassword(USER_ID, RAW_PASSWORD, "12345"))
                .isInstanceOf(BusinessException.class)
                .hasMessage("新密码长度不能小于6位");
        assertThatThrownBy(() -> userService.updatePassword(USER_ID, RAW_PASSWORD, "p".repeat(65)))
                .isInstanceOf(BusinessException.class)
                .hasMessage("新密码长度不能超过64位");

        verify(userMapper, never()).updateUser(any());
    }

    @Test
    @DisplayName("改密写库影响行数 0:失败,不能返回成功")
    void updatePasswordUpdateFailure() {
        when(userMapper.findById(USER_ID)).thenReturn(user(USER_ID, "alice", RAW_PASSWORD, 0));
        when(userMapper.updateUser(any(User.class))).thenReturn(0);

        assertThatThrownBy(() -> userService.updatePassword(USER_ID, RAW_PASSWORD, "654321"))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", 500);

        verify(userMapper, never()).bumpTokenVersion(anyInt());
    }

    @Test
    @DisplayName("改密后 token_version 更新失败:必须抛异常,靠事务回滚密码")
    void updatePasswordBumpFailure() {
        when(userMapper.findById(USER_ID)).thenReturn(user(USER_ID, "alice", RAW_PASSWORD, 0));
        when(userMapper.updateUser(any(User.class))).thenReturn(1);
        when(userMapper.bumpTokenVersion(USER_ID)).thenReturn(0);

        assertThatThrownBy(() -> userService.updatePassword(USER_ID, RAW_PASSWORD, "654321"))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", 500);
    }

    @Test
    @DisplayName("改密时数据库异常:向上抛,不吞异常")
    void updatePasswordDatabaseException() {
        when(userMapper.findById(USER_ID)).thenReturn(user(USER_ID, "alice", RAW_PASSWORD, 0));
        when(userMapper.updateUser(any(User.class)))
                .thenThrow(new DataAccessResourceFailureException("db down"));

        assertThatThrownBy(() -> userService.updatePassword(USER_ID, RAW_PASSWORD, "654321"))
                .isInstanceOf(DataAccessResourceFailureException.class);
    }

    // ---------------- 注销 ----------------

    @Test
    @DisplayName("注销:先删该用户待办,再删用户")
    void deleteAccountSuccess() {
        when(userMapper.findById(USER_ID)).thenReturn(user(USER_ID, "alice", RAW_PASSWORD, 0));
        when(userMapper.deleteUser(USER_ID)).thenReturn(1);

        userService.deleteAccount(USER_ID);

        verify(todoMapper).deleteByUserId(USER_ID);
        verify(userMapper).deleteUser(USER_ID);
    }

    @Test
    @DisplayName("注销:删用户失败抛异常,事务应回滚已删的待办")
    void deleteAccountFailure() {
        when(userMapper.findById(USER_ID)).thenReturn(user(USER_ID, "alice", RAW_PASSWORD, 0));
        when(userMapper.deleteUser(USER_ID)).thenReturn(0);

        assertThatThrownBy(() -> userService.deleteAccount(USER_ID))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", 500);

        verify(todoMapper).deleteByUserId(USER_ID);
    }

    @Test
    @DisplayName("注销:删待办时数据库异常,不会继续删用户")
    void deleteAccountTodoFailure() {
        when(userMapper.findById(USER_ID)).thenReturn(user(USER_ID, "alice", RAW_PASSWORD, 0));
        when(todoMapper.deleteByUserId(USER_ID))
                .thenThrow(new DataAccessResourceFailureException("db down"));

        assertThatThrownBy(() -> userService.deleteAccount(USER_ID))
                .isInstanceOf(DataAccessResourceFailureException.class);

        verify(userMapper, never()).deleteUser(anyInt());
    }

    @Test
    @DisplayName("多写操作必须声明 @Transactional,否则失败时无法回滚")
    void multiWriteMethodsAreTransactional() throws Exception {
        assertThat(AnnotatedElementUtils.hasAnnotation(
                UserServiceImpl.class.getMethod("updatePassword", Integer.class, String.class, String.class),
                Transactional.class)).isTrue();
        assertThat(AnnotatedElementUtils.hasAnnotation(
                UserServiceImpl.class.getMethod("deleteAccount", Integer.class),
                Transactional.class)).isTrue();
        assertThat(AnnotatedElementUtils.hasAnnotation(
                UserServiceImpl.class.getMethod("updateProfile", Integer.class, String.class),
                Transactional.class)).isTrue();
    }
}