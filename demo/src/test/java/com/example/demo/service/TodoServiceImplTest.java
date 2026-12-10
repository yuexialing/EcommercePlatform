package com.example.demo.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;

import com.example.demo.common.BusinessException;
import com.example.demo.common.PageResult;
import com.example.demo.entity.Todo;
import com.example.demo.mapper.TodoMapper;
import com.example.demo.service.impl.TodoServiceImpl;

/**
 * Todo 业务规则单元测试:Mapper 全部 Mock,不连数据库。
 * 覆盖增删改查、非法参数、目标不存在、越权、写库失败。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("TodoServiceImpl 业务规则")
class TodoServiceImplTest {

    private static final int USER_ID = 7;

    @Mock
    private TodoMapper todoMapper;

    @InjectMocks
    private TodoServiceImpl todoService;

    private Todo existing(int id, int ownerId) {
        Todo todo = new Todo();
        todo.setId(id);
        todo.setUserId(ownerId);
        todo.setTitle("买菜");
        todo.setContent("西红柿");
        todo.setStatus(false);
        return todo;
    }

    // ---------------- 新增 ----------------

    @Test
    @DisplayName("新增成功:userId 来自登录态,status 强制 false,标题内容去空格")
    void addSuccess() {
        doAnswer(inv -> {
            Todo t = inv.getArgument(0);
            t.setId(10);
            return 1;
        }).when(todoMapper).insertTodo(any(Todo.class));
        when(todoMapper.findById(10)).thenReturn(existing(10, USER_ID));

        Todo result = todoService.addTodo(USER_ID, "  买菜  ", "  西红柿  ", null);

        assertThat(result.getId()).isEqualTo(10);
        ArgumentCaptor<Todo> captor = ArgumentCaptor.forClass(Todo.class);
        verify(todoMapper).insertTodo(captor.capture());
        Todo inserted = captor.getValue();
        assertThat(inserted.getUserId()).isEqualTo(USER_ID);
        assertThat(inserted.getTitle()).isEqualTo("买菜");
        assertThat(inserted.getContent()).isEqualTo("西红柿");
        assertThat(inserted.getStatus()).isFalse();
        assertThat(inserted.getDueAt()).isNull();
    }

    @Test
    @DisplayName("新增:标题/内容为空或超长时拒绝,不写库")
    void addInvalidTitleOrContent() {
        assertThatThrownBy(() -> todoService.addTodo(USER_ID, null, "c", null))
                .isInstanceOf(BusinessException.class)
                .hasMessage("标题不能为空");
        assertThatThrownBy(() -> todoService.addTodo(USER_ID, "   ", "c", null))
                .isInstanceOf(BusinessException.class)
                .hasMessage("标题不能为空");
        assertThatThrownBy(() -> todoService.addTodo(USER_ID, "t".repeat(101), "c", null))
                .isInstanceOf(BusinessException.class)
                .hasMessage("标题不能超过100个字符");
        assertThatThrownBy(() -> todoService.addTodo(USER_ID, "t", null, null))
                .isInstanceOf(BusinessException.class)
                .hasMessage("内容不能为空");
        assertThatThrownBy(() -> todoService.addTodo(USER_ID, "t", "c".repeat(1001), null))
                .isInstanceOf(BusinessException.class)
                .hasMessage("内容不能超过1000个字符");

        verifyNoInteractions(todoMapper);
    }

    @Test
    @DisplayName("新增:数据库影响行数为 0 时必须失败,不能返回成功")
    void addFailsWhenInsertReturnsZero() {
        when(todoMapper.insertTodo(any(Todo.class))).thenReturn(0);

        assertThatThrownBy(() -> todoService.addTodo(USER_ID, "t", "c", null))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(500);

        verify(todoMapper, never()).findById(anyInt());
    }

    @Test
    @DisplayName("新增:insert 抛数据库异常时原样向上抛,不吞异常")
    void addPropagatesDatabaseException() {
        when(todoMapper.insertTodo(any(Todo.class)))
                .thenThrow(new DataAccessResourceFailureException("db down"));

        assertThatThrownBy(() -> todoService.addTodo(USER_ID, "t", "c", null))
                .isInstanceOf(DataAccessResourceFailureException.class)
                .hasMessageContaining("db down");
    }

    @Test
    @DisplayName("新增:回查不到刚写入的数据时失败,不返回 null 成功")
    void addFailsWhenReloadReturnsNull() {
        doAnswer(inv -> {
            Todo t = inv.getArgument(0);
            t.setId(10);
            return 1;
        }).when(todoMapper).insertTodo(any(Todo.class));
        when(todoMapper.findById(10)).thenReturn(null);

        assertThatThrownBy(() -> todoService.addTodo(USER_ID, "t", "c", null))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(500);
    }

    // ---------------- 列表 ----------------

    @Test
    @DisplayName("列表:默认 page=1/size=20,总数为 0 时不再查明细")
    void listDefaultsAndShortCircuit() {
        when(todoMapper.countByCondition(eq(USER_ID), isNull(), isNull(), isNull(), isNull(),
                isNull(), isNull(), eq(false), isNull())).thenReturn(0);

        PageResult<Todo> page = todoService.getTodos(USER_ID, null, null, null, null,
                null, null, null, null, null, null, null);

        assertThat(page.getTotal()).isZero();
        assertThat(page.getPage()).isEqualTo(1);
        assertThat(page.getSize()).isEqualTo(20);
        assertThat(page.getList()).isEmpty();
        verify(todoMapper, never()).findByCondition(anyInt(), any(), any(), any(), any(), any(),
                any(), anyBoolean(), any(), any(), any(), anyInt(), anyInt());
    }

    @Test
    @DisplayName("列表:page<1 归 1,size>100 截断到 100")
    void listClampsPagination() {
        when(todoMapper.countByCondition(eq(USER_ID), isNull(), isNull(), isNull(), isNull(),
                isNull(), isNull(), eq(false), isNull())).thenReturn(1);
        when(todoMapper.findByCondition(eq(USER_ID), isNull(), isNull(), isNull(), isNull(),
                isNull(), isNull(), eq(false), isNull(), eq("created"), eq("desc"), eq(0), eq(100)))
                .thenReturn(List.of(existing(1, USER_ID)));

        PageResult<Todo> page = todoService.getTodos(USER_ID, null, null, null, null,
                null, null, null, null, null, 0, 1000);

        assertThat(page.getPage()).isEqualTo(1);
        assertThat(page.getSize()).isEqualTo(100);
        assertThat(page.getList()).hasSize(1);
    }

    @Test
    @DisplayName("列表:状态/关键字/时间/逾期/排序参数正确落到 SQL 参数")
    void listPassesFilters() {
        LocalDateTime from = LocalDateTime.of(2026, 12, 1, 0, 0);
        LocalDateTime to = LocalDateTime.of(2026, 12, 31, 23, 59);
        when(todoMapper.countByCondition(eq(USER_ID), eq(true), eq("买"), eq(from), eq(to),
                isNull(), isNull(), eq(true), any(LocalDateTime.class))).thenReturn(1);
        when(todoMapper.findByCondition(eq(USER_ID), eq(true), eq("买"), eq(from), eq(to),
                isNull(), isNull(), eq(true), any(LocalDateTime.class), eq("due"), eq("asc"), eq(20), eq(10)))
                .thenReturn(List.of(existing(1, USER_ID)));

        PageResult<Todo> page = todoService.getTodos(USER_ID, true, " 买 ", "2026-12-01T00:00:00",
                "2026-12-31T23:59:00", null, null, true, "due", "asc", 3, 10);

        assertThat(page.getTotal()).isEqualTo(1);
        assertThat(page.getList()).hasSize(1);
        verify(todoMapper).countByCondition(eq(USER_ID), eq(true), eq("买"), eq(from), eq(to),
                isNull(), isNull(), eq(true), any(LocalDateTime.class));
    }

    @Test
    @DisplayName("列表:非法 sort/order 回退 created/desc")
    void listFallsBackOnInvalidSort() {
        when(todoMapper.countByCondition(eq(USER_ID), isNull(), isNull(), isNull(), isNull(),
                isNull(), isNull(), eq(false), isNull())).thenReturn(0);

        todoService.getTodos(USER_ID, null, null, null, null, null, null, null,
                "drop table", "sideways", 1, 20);

        verify(todoMapper).countByCondition(eq(USER_ID), isNull(), isNull(), isNull(), isNull(),
                isNull(), isNull(), eq(false), isNull());
    }

    @Test
    @DisplayName("列表:时间格式错误返回 400")
    void listRejectsBadDateFormat() {
        assertThatThrownBy(() -> todoService.getTodos(USER_ID, null, null, "2026/12/01", null,
                null, null, null, null, null, 1, 20))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("时间格式错误");

        verifyNoInteractions(todoMapper);
    }

    @Test
    @DisplayName("列表:起始时间晚于结束时间返回 400(创建时间与截止时间都校验)")
    void listRejectsReversedRanges() {
        assertThatThrownBy(() -> todoService.getTodos(USER_ID, null, null,
                "2026-12-31T00:00:00", "2026-12-01T00:00:00", null, null, null, null, null, 1, 20))
                .isInstanceOf(BusinessException.class)
                .hasMessage("起始时间不能晚于结束时间");
        assertThatThrownBy(() -> todoService.getTodos(USER_ID, null, null, null, null,
                "2026-12-31T00:00:00", "2026-12-01T00:00:00", null, null, null, 1, 20))
                .isInstanceOf(BusinessException.class)
                .hasMessage("起始时间不能晚于结束时间");

        verifyNoInteractions(todoMapper);
    }

    // ---------------- 详情 ----------------

    @Test
    @DisplayName("详情:自己创建的正常返回")
    void detailOwn() {
        when(todoMapper.findById(1)).thenReturn(existing(1, USER_ID));

        Todo todo = todoService.getTodoById(1, USER_ID);

        assertThat(todo.getId()).isEqualTo(1);
    }

    @Test
    @DisplayName("详情:不存在返回 404")
    void detailNotFound() {
        when(todoMapper.findById(99)).thenReturn(null);

        assertThatThrownBy(() -> todoService.getTodoById(99, USER_ID))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(404);
    }

    @Test
    @DisplayName("详情:访问他人的待办返回 403")
    void detailOtherUser() {
        when(todoMapper.findById(2)).thenReturn(existing(2, 8));

        assertThatThrownBy(() -> todoService.getTodoById(2, USER_ID))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", 403)
                .hasMessage("无权限查看该待办事项");
    }

    @Test
    @DisplayName("详情:id 为 null 返回 400")
    void detailNullId() {
        assertThatThrownBy(() -> todoService.getTodoById(null, USER_ID))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(400);

        verifyNoInteractions(todoMapper);
    }

    // ---------------- 更新 ----------------

    @Test
    @DisplayName("更新:部分字段 + clearDue 正确组装,返回更新后的对象")
    void updateSuccess() {
        when(todoMapper.updateTodo(any(Todo.class))).thenReturn(1);
        Todo updated = existing(1, USER_ID);
        updated.setTitle("买菜（改）");
        updated.setStatus(true);
        when(todoMapper.findById(1)).thenReturn(updated);

        Todo result = todoService.updateTodo(1, USER_ID, " 买菜（改） ", null, true, null, true);

        assertThat(result.getTitle()).isEqualTo("买菜（改）");
        ArgumentCaptor<Todo> captor = ArgumentCaptor.forClass(Todo.class);
        verify(todoMapper).updateTodo(captor.capture());
        Todo toUpdate = captor.getValue();
        assertThat(toUpdate.getId()).isEqualTo(1);
        assertThat(toUpdate.getUserId()).isEqualTo(USER_ID);
        assertThat(toUpdate.getTitle()).isEqualTo("买菜（改）");
        assertThat(toUpdate.getContent()).isNull();
        assertThat(toUpdate.getStatus()).isTrue();
        assertThat(toUpdate.getClearDue()).isTrue();
    }

    @Test
    @DisplayName("更新:没有任何字段返回 400")
    void updateNoFields() {
        assertThatThrownBy(() -> todoService.updateTodo(1, USER_ID, null, null, null, null, null))
                .isInstanceOf(BusinessException.class)
                .hasMessage("没有需要更新的字段");

        verifyNoInteractions(todoMapper);
    }

    @Test
    @DisplayName("更新:clearDue 与 dueAt 同时传返回 400")
    void updateClearDueConflict() {
        assertThatThrownBy(() -> todoService.updateTodo(1, USER_ID, null, null, null,
                LocalDateTime.now(), true))
                .isInstanceOf(BusinessException.class)
                .hasMessage("不能同时设置截止时间和清空标志");

        verifyNoInteractions(todoMapper);
    }

    @Test
    @DisplayName("更新:标题/内容传了空串或超长返回 400")
    void updateInvalidFields() {
        assertThatThrownBy(() -> todoService.updateTodo(1, USER_ID, "   ", null, null, null, null))
                .isInstanceOf(BusinessException.class)
                .hasMessage("标题不能为空");
        assertThatThrownBy(() -> todoService.updateTodo(1, USER_ID, null, "c".repeat(1001), null, null, null))
                .isInstanceOf(BusinessException.class)
                .hasMessage("内容不能超过1000个字符");

        verifyNoInteractions(todoMapper);
    }

    @Test
    @DisplayName("更新:目标不存在或不属于当前用户,影响行数 0 -> 404")
    void updateNotFoundOrForbidden() {
        when(todoMapper.updateTodo(any(Todo.class))).thenReturn(0);

        assertThatThrownBy(() -> todoService.updateTodo(99, USER_ID, "x", null, null, null, null))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", 404)
                .hasMessage("待办事项不存在");
    }

    @Test
    @DisplayName("更新:id 为 null 返回 400")
    void updateNullId() {
        assertThatThrownBy(() -> todoService.updateTodo(null, USER_ID, "x", null, null, null, null))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(400);

        verifyNoInteractions(todoMapper);
    }

    // ---------------- 删除 ----------------

    @Test
    @DisplayName("删除:成功")
    void deleteSuccess() {
        when(todoMapper.deleteTodo(1, USER_ID)).thenReturn(1);

        todoService.deleteTodo(1, USER_ID);

        verify(todoMapper).deleteTodo(1, USER_ID);
    }

    @Test
    @DisplayName("删除:不存在/不属于当前用户,影响行数 0 -> 404")
    void deleteNotFound() {
        when(todoMapper.deleteTodo(99, USER_ID)).thenReturn(0);

        assertThatThrownBy(() -> todoService.deleteTodo(99, USER_ID))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", 404)
                .hasMessage("待办事项不存在");
    }

    @Test
    @DisplayName("删除:id 为 null 返回 400")
    void deleteNullId() {
        assertThatThrownBy(() -> todoService.deleteTodo(null, USER_ID))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(400);

        verifyNoInteractions(todoMapper);
    }
}