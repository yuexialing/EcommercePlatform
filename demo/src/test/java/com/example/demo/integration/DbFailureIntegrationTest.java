package com.example.demo.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import com.example.demo.entity.Todo;
import com.example.demo.entity.User;
import com.example.demo.mapper.TodoMapper;
import com.example.demo.mapper.UserMapper;
import com.example.demo.service.TodoService;
import com.example.demo.service.UserService;

/**
 * 可选的真实数据库故障测试:用 MySQL 触发器强制写库失败,验证:
 * 1) 接口/服务抛异常,绝不返回成功;
 * 2) 多写操作在事务中回滚,不留下半成品数据。
 *
 * 默认不运行。执行前:
 *   CREATE DATABASE learn_backend_test ...
 *   $env:RUN_DB_TESTS='true'; $env:DB_PASSWORD='...'
 *   mvn test -Dtest=DbFailureIntegrationTest
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("it")
@Tag("db")
@EnabledIfEnvironmentVariable(named = "RUN_DB_TESTS", matches = "true",
        disabledReason = "默认单测不依赖 MySQL;需要时设置 RUN_DB_TESTS=true 并配置 DB_PASSWORD")
@DisplayName("真实数据库故障与事务回滚")
class DbFailureIntegrationTest {

    private static final List<String> TRIGGERS = List.of(
            "trg_it_users_ins", "trg_it_users_upd", "trg_it_users_del",
            "trg_it_todos_ins", "trg_it_todos_upd", "trg_it_todos_del");

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private UserService userService;

    @Autowired
    private TodoService todoService;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private TodoMapper todoMapper;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void cleanDatabase() {
        dropTriggers();
        jdbc.update("DELETE FROM todos");
        jdbc.update("DELETE FROM users");
    }

    @AfterEach
    void dropTriggersAfterTest() {
        dropTriggers();
    }

    private void dropTriggers() {
        for (String trigger : TRIGGERS) {
            jdbc.execute("DROP TRIGGER IF EXISTS " + trigger);
        }
    }

    private void blockInsert(String table) {
        jdbc.execute("CREATE TRIGGER trg_it_" + table + "_ins BEFORE INSERT ON " + table
                + " FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'forced insert failure'");
    }

    private void blockUpdate(String table) {
        jdbc.execute("CREATE TRIGGER trg_it_" + table + "_upd BEFORE UPDATE ON " + table
                + " FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'forced update failure'");
    }

    private void blockDelete(String table) {
        jdbc.execute("CREATE TRIGGER trg_it_" + table + "_del BEFORE DELETE ON " + table
                + " FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'forced delete failure'");
    }

    private User createUser(String name) {
        userService.register(name, "123456");
        return userMapper.findByName(name);
    }

    private Todo createTodo(User user, String title) {
        Todo todo = new Todo();
        todo.setUserId(user.getId());
        todo.setTitle(title);
        todo.setContent("content");
        todo.setStatus(false);
        todoMapper.insertTodo(todo);
        return todo;
    }

    private int count(String table) {
        Integer value = jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
        return value == null ? 0 : value;
    }

    @Test
    @DisplayName("注册时 INSERT 失败:抛异常,users 表不留数据")
    void registerInsertFailureLeavesNoUser() {
        blockInsert("users");

        assertThatThrownBy(() -> userService.register("it_user", "123456"))
                .isInstanceOf(DataAccessException.class);

        assertThat(count("users")).isZero();
    }

    @Test
    @DisplayName("新增待办时 INSERT 失败:抛异常,todos 表不留数据")
    void addTodoInsertFailureLeavesNoTodo() {
        User user = createUser("it_user");
        blockInsert("todos");

        assertThatThrownBy(() -> todoService.addTodo(user.getId(), "t", "c", null))
                .isInstanceOf(DataAccessException.class);

        assertThat(count("todos")).isZero();
    }

    @Test
    @DisplayName("注销账号时删除用户失败:事务回滚,已删的待办恢复")
    void deleteAccountRollsBackTodoDeletion() {
        User user = createUser("it_user");
        createTodo(user, "keep-me");
        blockDelete("users");

        assertThatThrownBy(() -> userService.deleteAccount(user.getId()))
                .isInstanceOf(DataAccessException.class);

        assertThat(count("users")).isEqualTo(1);
        assertThat(count("todos")).isEqualTo(1);
    }

    @Test
    @DisplayName("改密时 UPDATE 失败:事务回滚,旧密码仍可登录、版本号不变")
    void updatePasswordRollsBackOnFailure() {
        User user = createUser("it_user");
        String hashBefore = user.getPassword();
        int versionBefore = user.getTokenVersion();
        blockUpdate("users");

        assertThatThrownBy(() -> userService.updatePassword(user.getId(), "123456", "654321"))
                .isInstanceOf(DataAccessException.class);

        User reloaded = userMapper.findById(user.getId());
        assertThat(reloaded.getPassword()).isEqualTo(hashBefore);
        assertThat(passwordEncoder.matches("123456", reloaded.getPassword())).isTrue();
        assertThat(passwordEncoder.matches("654321", reloaded.getPassword())).isFalse();
        assertThat(reloaded.getTokenVersion()).isEqualTo(versionBefore);
    }

    @Test
    @DisplayName("改名时 UPDATE 失败:事务回滚,用户名保持原值")
    void updateProfileRollsBackOnFailure() {
        User user = createUser("it_user");
        blockUpdate("users");

        assertThatThrownBy(() -> userService.updateProfile(user.getId(), "it_user_new"))
                .isInstanceOf(DataAccessException.class);

        assertThat(userMapper.findById(user.getId()).getName()).isEqualTo("it_user");
    }

    @Test
    @DisplayName("退出时版本号更新失败:抛异常,版本号不变")
    void logoutFailureLeavesVersionUnchanged() {
        User user = createUser("it_user");
        int versionBefore = user.getTokenVersion();
        blockUpdate("users");

        assertThatThrownBy(() -> userService.logout(user.getId()))
                .isInstanceOf(DataAccessException.class);

        assertThat(userMapper.findById(user.getId()).getTokenVersion()).isEqualTo(versionBefore);
    }

    @Test
    @DisplayName("更新待办失败:抛异常,原数据不变")
    void updateTodoFailureLeavesOriginal() {
        User user = createUser("it_user");
        Todo todo = createTodo(user, "origin");
        blockUpdate("todos");

        assertThatThrownBy(() -> todoService.updateTodo(todo.getId(), user.getId(), "changed", null, null, null, null))
                .isInstanceOf(DataAccessException.class);

        assertThat(todoMapper.findById(todo.getId()).getTitle()).isEqualTo("origin");
    }

    @Test
    @DisplayName("删除待办失败:抛异常,数据仍存在")
    void deleteTodoFailureLeavesRow() {
        User user = createUser("it_user");
        Todo todo = createTodo(user, "keep");
        blockDelete("todos");

        assertThatThrownBy(() -> todoService.deleteTodo(todo.getId(), user.getId()))
                .isInstanceOf(DataAccessException.class);

        assertThat(todoMapper.findById(todo.getId())).isNotNull();
    }
}