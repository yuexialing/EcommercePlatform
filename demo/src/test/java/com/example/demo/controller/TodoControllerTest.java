package com.example.demo.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.example.demo.common.BusinessException;
import com.example.demo.common.PageResult;
import com.example.demo.entity.Todo;
import com.example.demo.entity.User;
import com.example.demo.mapper.UserMapper;
import com.example.demo.service.TodoService;
import com.example.demo.utils.JWTUtils;

/**
 * Todo 接口层单元测试:只加载 MVC 切片,Service 用 Mock,断言 HTTP + JSON。
 * 业务规则(空值/长度/归属)由 TodoServiceImplTest 覆盖。
 */
@WebMvcTest(controllers = TodoController.class)
@DisplayName("TodoController 接口契约")
class TodoControllerTest {

    private static final String AUTH = "Authorization";
    private static final String TOKEN = "valid-token";
    private static final int USER_ID = 7;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TodoService todoService;

    @MockitoBean
    private JWTUtils jwtUtils;

    @MockitoBean
    private UserMapper userMapper;

    @BeforeEach
    void setUp() {
        //拦截器会用 token 换用户,必须让这条链路通过
        User user = new User();
        user.setId(USER_ID);
        user.setTokenVersion(0);
        lenient().when(jwtUtils.parseToken(TOKEN)).thenReturn(new JWTUtils.TokenPayload(USER_ID, 0));
        lenient().when(userMapper.findById(USER_ID)).thenReturn(user);
    }

    private Todo todo(int id, int ownerId) {
        Todo todo = new Todo();
        todo.setId(id);
        todo.setUserId(ownerId);
        todo.setTitle("买菜");
        todo.setContent("西红柿");
        todo.setStatus(false);
        todo.setDueAt(LocalDateTime.of(2026, 12, 10, 18, 0));
        return todo;
    }

    @Test
    @DisplayName("创建成功:返回服务端生成的数据,且不暴露 userId")
    void createSuccess() throws Exception {
        Todo created = todo(101, USER_ID);
        when(todoService.addTodo(eq(USER_ID), eq("买菜"), eq("西红柿"), isNull())).thenReturn(created);

        mockMvc.perform(post("/api/todos")
                        .header(AUTH, "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"买菜\",\"content\":\"西红柿\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.id").value(101))
                .andExpect(jsonPath("$.data.title").value("买菜"))
                .andExpect(jsonPath("$.data.userId").doesNotExist())
                .andExpect(jsonPath("$.data.clearDue").doesNotExist());

        verify(todoService).addTodo(USER_ID, "买菜", "西红柿", null);
    }

    @Test
    @DisplayName("请求体里的 userId/status 不能覆盖服务端规则")
    void createIgnoresClientControlledFields() throws Exception {
        when(todoService.addTodo(eq(USER_ID), eq("t"), eq("c"), isNull())).thenReturn(todo(1, USER_ID));

        mockMvc.perform(post("/api/todos")
                        .header(AUTH, "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"t\",\"content\":\"c\",\"userId\":999,\"status\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        //Controller 只把 title/content/dueAt 交给 Service,userId 来自 token
        verify(todoService).addTodo(USER_ID, "t", "c", null);
    }

    @Test
    @DisplayName("未带 token 访问受保护接口:HTTP 401 + code 401")
    void createWithoutToken() throws Exception {
        mockMvc.perform(post("/api/todos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"t\",\"content\":\"c\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.message").value("未登录，请先登录"));

        verifyNoInteractions(todoService);
    }

    @Test
    @DisplayName("token 校验失败:HTTP 401 + 登录失效提示")
    void createWithInvalidToken() throws Exception {
        when(jwtUtils.parseToken("bad-token")).thenReturn(null);

        mockMvc.perform(post("/api/todos")
                        .header(AUTH, "Bearer bad-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"t\",\"content\":\"c\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.message").value("登录已失效，请重新登录"));
    }

    @Test
    @DisplayName("请求体不是合法 JSON:code 400")
    void createMalformedJson() throws Exception {
        mockMvc.perform(post("/api/todos")
                        .header(AUTH, "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("请求体格式错误"));

        verifyNoInteractions(todoService);
    }

    @Test
    @DisplayName("标题为空:业务异常按 400 返回,不写库")
    void createBlankTitle() throws Exception {
        when(todoService.addTodo(eq(USER_ID), eq("   "), eq("c"), isNull()))
                .thenThrow(new BusinessException(400, "标题不能为空"));

        mockMvc.perform(post("/api/todos")
                        .header(AUTH, "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"   \",\"content\":\"c\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("标题不能为空"));
    }

    @Test
    @DisplayName("列表:默认分页参数原样传给 Service")
    void listDefaults() throws Exception {
        when(todoService.getTodos(USER_ID, null, null, null, null, null, null, null,
                "created", "desc", 1, 20))
                .thenReturn(PageResult.of(0, 1, 20, java.util.List.of()));

        mockMvc.perform(get("/api/todos").header(AUTH, "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.total").value(0))
                .andExpect(jsonPath("$.data.page").value(1))
                .andExpect(jsonPath("$.data.size").value(20))
                .andExpect(jsonPath("$.data.list").isArray());

        verify(todoService).getTodos(USER_ID, null, null, null, null, null, null, null,
                "created", "desc", 1, 20);
    }

    @Test
    @DisplayName("列表:全部筛选/排序/分页参数正确绑定")
    void listAllFilters() throws Exception {
        when(todoService.getTodos(USER_ID, true, "买", "2026-12-01T00:00:00", "2026-12-31T23:59:59",
                "2026-12-02T00:00:00", "2026-12-30T23:59:59", true, "title", "asc", 2, 50))
                .thenReturn(PageResult.of(1, 2, 50, java.util.List.of(todo(1, USER_ID))));

        mockMvc.perform(get("/api/todos")
                        .header(AUTH, "Bearer " + TOKEN)
                        .param("status", "true")
                        .param("keyword", "买")
                        .param("createdFrom", "2026-12-01T00:00:00")
                        .param("createdTo", "2026-12-31T23:59:59")
                        .param("dueFrom", "2026-12-02T00:00:00")
                        .param("dueTo", "2026-12-30T23:59:59")
                        .param("overdue", "true")
                        .param("sort", "title")
                        .param("order", "asc")
                        .param("page", "2")
                        .param("size", "50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.total").value(1));

        verify(todoService).getTodos(USER_ID, true, "买", "2026-12-01T00:00:00", "2026-12-31T23:59:59",
                "2026-12-02T00:00:00", "2026-12-30T23:59:59", true, "title", "asc", 2, 50);
    }

    @Test
    @DisplayName("列表:status 类型不合法返回 code 400")
    void listInvalidStatusType() throws Exception {
        mockMvc.perform(get("/api/todos").header(AUTH, "Bearer " + TOKEN).param("status", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("参数格式错误: status"));

        verifyNoInteractions(todoService);
    }

    @Test
    @DisplayName("列表:未登录 401")
    void listWithoutToken() throws Exception {
        mockMvc.perform(get("/api/todos"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test
    @DisplayName("详情:查自己的待办成功")
    void detailSuccess() throws Exception {
        when(todoService.getTodoById(1, USER_ID)).thenReturn(todo(1, USER_ID));

        mockMvc.perform(get("/api/todos/1").header(AUTH, "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.id").value(1))
                .andExpect(jsonPath("$.data.userId").doesNotExist());
    }

    @Test
    @DisplayName("详情:不存在返回 404")
    void detailNotFound() throws Exception {
        when(todoService.getTodoById(99, USER_ID))
                .thenThrow(new BusinessException(404, "待办事项不存在"));

        mockMvc.perform(get("/api/todos/99").header(AUTH, "Bearer " + TOKEN))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.message").value("待办事项不存在"));
    }

    @Test
    @DisplayName("详情:访问他人的待办返回 403")
    void detailOtherUserForbidden() throws Exception {
        when(todoService.getTodoById(2, USER_ID))
                .thenThrow(new BusinessException(403, "无权限查看该待办事项"));

        mockMvc.perform(get("/api/todos/2").header(AUTH, "Bearer " + TOKEN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403))
                .andExpect(jsonPath("$.message").value("无权限查看该待办事项"));
    }

    @Test
    @DisplayName("详情:id 不是数字返回 code 400")
    void detailNonNumericId() throws Exception {
        mockMvc.perform(get("/api/todos/abc").header(AUTH, "Bearer " + TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("参数格式错误: id"));

        verifyNoInteractions(todoService);
    }

    @Test
    @DisplayName("更新:clearDue 与 dueAt 正确传给 Service")
    void updateClearDue() throws Exception {
        Todo updated = todo(1, USER_ID);
        updated.setDueAt(null);
        when(todoService.updateTodo(1, USER_ID, null, null, null, null, true)).thenReturn(updated);

        mockMvc.perform(put("/api/todos/1")
                        .header(AUTH, "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clearDue\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.dueAt").doesNotExist())
                .andExpect(jsonPath("$.data.clearDue").doesNotExist());

        verify(todoService).updateTodo(1, USER_ID, null, null, null, null, true);
    }

    @Test
    @DisplayName("更新:没有字段返回 code 400")
    void updateNoFields() throws Exception {
        when(todoService.updateTodo(1, USER_ID, null, null, null, null, null))
                .thenThrow(new BusinessException(400, "没有需要更新的字段"));

        mockMvc.perform(put("/api/todos/1")
                        .header(AUTH, "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("没有需要更新的字段"));
    }

    @Test
    @DisplayName("删除:成功返回 data=null")
    void deleteSuccess() throws Exception {
        mockMvc.perform(delete("/api/todos/1").header(AUTH, "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data").doesNotExist());

        verify(todoService).deleteTodo(1, USER_ID);
    }

    @Test
    @DisplayName("删除:不存在/不是自己的统一 404")
    void deleteNotFound() throws Exception {
        org.mockito.Mockito.doThrow(new BusinessException(404, "待办事项不存在"))
                .when(todoService).deleteTodo(99, USER_ID);

        mockMvc.perform(delete("/api/todos/99").header(AUTH, "Bearer " + TOKEN))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.message").value("待办事项不存在"));
    }

    @Test
    @DisplayName("数据库异常:接口返回失败,不泄露内部细节")
    void databaseFailureReturnsGeneric500() throws Exception {
        when(todoService.addTodo(eq(USER_ID), any(), any(), any()))
                .thenThrow(new DataAccessResourceFailureException("Communications link failure"));

        mockMvc.perform(post("/api/todos")
                        .header(AUTH, "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"t\",\"content\":\"c\"}"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("系统繁忙，请稍后再试"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("Communications link failure"))));
    }

    @Test
    @DisplayName("请求方式错误:code 405")
    void methodNotAllowed() throws Exception {
        mockMvc.perform(post("/api/todos/1").header(AUTH, "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value(405))
                .andExpect(jsonPath("$.message").value("请求方式错误"));
    }

    @Test
    @DisplayName("ThreadLocal 上下文在两次请求之间不串用户")
    void userContextDoesNotLeakBetweenRequests() throws Exception {
        User other = new User();
        other.setId(8);
        other.setTokenVersion(0);
        when(jwtUtils.parseToken("token-8")).thenReturn(new JWTUtils.TokenPayload(8, 0));
        when(userMapper.findById(8)).thenReturn(other);
        when(todoService.getTodoById(1, USER_ID)).thenReturn(todo(1, USER_ID));
        when(todoService.getTodoById(1, 8)).thenReturn(todo(1, 8));

        mockMvc.perform(get("/api/todos/1").header(AUTH, "Bearer " + TOKEN))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/todos/1").header(AUTH, "Bearer token-8"))
                .andExpect(status().isOk());

        verify(todoService).getTodoById(1, USER_ID);
        verify(todoService).getTodoById(1, 8);
        assertThat(com.example.demo.context.UserContext.getUserId()).isNull();
    }
}