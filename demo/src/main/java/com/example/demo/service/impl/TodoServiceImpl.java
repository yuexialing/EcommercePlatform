package com.example.demo.service.impl;

import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;

import com.example.demo.common.BusinessException;
import com.example.demo.common.PageResult;
import com.example.demo.entity.Todo;
import com.example.demo.mapper.TodoMapper;
import com.example.demo.service.TodoService;

import lombok.extern.slf4j.Slf4j;

@Slf4j 
@Service 
public class TodoServiceImpl implements TodoService {

    //排序字段白名单:只允许这几个值,其他一律回退到 created
    private static final Set<String> SORT_WHITELIST = Set.of("created", "updated", "id", "title", "due");

    private final TodoMapper todoMapper;

    public TodoServiceImpl(TodoMapper todoMapper) {
        this.todoMapper = todoMapper;
    }

    //添加待办事项(标题 + 内容 + 可选截止时间)
    @Override
    public Todo addTodo(Integer userId, String title, String content, LocalDateTime dueAt) {
        //校验标题
        if (title == null || title.isBlank()) {
            throw new BusinessException(400, "标题不能为空");
        }
        String t = title.trim();
        if (t.length() > 100) {
            throw new BusinessException(400, "标题不能超过100个字符");
        }
        //校验内容
        if (content == null || content.isBlank()) {
            throw new BusinessException(400, "内容不能为空");
        }
        String c = content.trim();
        if (c.length() > 1000) {
            throw new BusinessException(400, "内容不能超过1000个字符");
        }
        //添加数据
        Todo todo = new Todo();
        todo.setUserId(userId);
        todo.setTitle(t);
        todo.setContent(c);
        todo.setStatus(false); 
        todo.setDueAt(dueAt);
        int rows = todoMapper.insertTodo(todo);
        //写库失败绝对不能返回成功:影响行数不是 1 就按系统异常处理
        if (rows != 1 || todo.getId() == null) {
            log.error("新增待办失败: 影响行数={}, userId={}", rows, userId);
            throw new BusinessException(500, "创建待办失败，请稍后重试");
        }
        log.info("添加待办事项成功：id={}, userId={}", todo.getId(), userId);
        //回查一次,拿到数据库生成的时间字段
        Todo created = todoMapper.findById(todo.getId());
        if (created == null) {
            log.error("新增待办后回查不到数据: id={}, userId={}", todo.getId(), userId);
            throw new BusinessException(500, "创建待办失败，请稍后重试");
        }
        return created;
    }

    //按条件分页查询待办
    @Override
    public PageResult<Todo> getTodos(Integer userId, Boolean status, String keyword,
                                     String createdFrom, String createdTo,
                                     String dueFrom, String dueTo, Boolean overdue,
                                     String sort, String order, Integer page, Integer size) {
        //页码最小为1,每页最多100条
        int currentPage = (page == null || page < 1) ? 1 : page;
        int pageSize = (size == null || size < 1) ? 20 : Math.min(size, 100);
        //关键字去空白,空串按"不筛"处理
        String kw = (keyword == null || keyword.isBlank()) ? null : keyword.trim();
        //排序字段白名单,方向只认 asc;null 也要安全回退(Set.of 的 contains(null) 会抛 NPE)
        String sortKey = (sort != null && SORT_WHITELIST.contains(sort)) ? sort : "created";
        String orderBy = "asc".equalsIgnoreCase(order) ? "asc" : "desc";
        //时间区间:空串=不筛,格式错=400
        LocalDateTime cFrom = parseDateTime(createdFrom, "createdFrom");
        LocalDateTime cTo = parseDateTime(createdTo, "createdTo");
        LocalDateTime dFrom = parseDateTime(dueFrom, "dueFrom");
        LocalDateTime dTo = parseDateTime(dueTo, "dueTo");
        if (cFrom != null && cTo != null && cFrom.isAfter(cTo)) {
            throw new BusinessException(400, "起始时间不能晚于结束时间");
        }
        if (dFrom != null && dTo != null && dFrom.isAfter(dTo)) {
            throw new BusinessException(400, "起始时间不能晚于结束时间");
        }
        //只看逾期时,把"当前时间"传给 SQL,避免应用与数据库时区不一致
        boolean overdueOnly = Boolean.TRUE.equals(overdue);
        LocalDateTime now = overdueOnly ? LocalDateTime.now() : null;
        int offset = (currentPage - 1) * pageSize;
        log.info("查询待办 userId={}, status={}, keyword={}, createdFrom={}, createdTo={}, dueFrom={}, dueTo={}, overdue={}, sort={}, order={}, page={}, size={}",
                userId, status, kw, cFrom, cTo, dFrom, dTo, overdueOnly, sortKey, orderBy, currentPage, pageSize);
        //先查总数,再查当前页
        long total = todoMapper.countByCondition(userId, status, kw, cFrom, cTo, dFrom, dTo, overdueOnly, now);
        List<Todo> list = (total == 0)
                ? List.of()
                : todoMapper.findByCondition(userId, status, kw, cFrom, cTo, dFrom, dTo,
                        overdueOnly, now, sortKey, orderBy, offset, pageSize);
        return PageResult.of(total, currentPage, pageSize, list);
    }

    //根据id查询单条待办:不存在返回 404,不是自己的返回 403
    @Override
    public Todo getTodoById(Integer id, Integer userId) {
        if (id == null) {
            throw new BusinessException(400, "待办id不能为空");
        }
        Todo todo = todoMapper.findById(id);
        if (todo == null) {
            throw new BusinessException(404, "待办事项不存在");
        }
        //只能查看自己的待办
        if (!todo.getUserId().equals(userId)) {
            throw new BusinessException(403, "无权限查看该待办事项");
        }
        return todo;
    }

    //更新待办:字段可选,但至少要传一个;clearDue=true 表示清空截止时间
    @Override
    public Todo updateTodo(Integer id, Integer userId, String title, String content,
                           Boolean status, LocalDateTime dueAt, Boolean clearDue) {
        if (id == null) {
            throw new BusinessException(400, "待办id不能为空");
        }
        String t = normalize(title, "标题", 100);
        String c = normalize(content, "内容", 1000);
        boolean clear = Boolean.TRUE.equals(clearDue);
        //截止时间和清空标志不能同时生效
        if (clear && dueAt != null) {
            throw new BusinessException(400, "不能同时设置截止时间和清空标志");
        }
        if (t == null && c == null && status == null && dueAt == null && !clear) {
            throw new BusinessException(400, "没有需要更新的字段");
        }
        Todo todo = new Todo();
        todo.setId(id);
        todo.setUserId(userId);
        todo.setTitle(t);
        todo.setContent(c);
        todo.setStatus(status);
        todo.setDueAt(dueAt);
        todo.setClearDue(clear ? Boolean.TRUE : null);
        //动态SQL只更新非空字段,WHERE 里带 user_id,越权时影响行数为 0
        int rows = todoMapper.updateTodo(todo);
        if (rows == 0) {
            throw new BusinessException(404, "待办事项不存在");
        }
        log.info("更新待办事项成功：id={}, userId={}", id, userId);
        Todo updated = todoMapper.findById(id);
        if (updated == null) {
            log.error("更新待办后回查不到数据: id={}, userId={}", id, userId);
            throw new BusinessException(500, "更新待办失败，请稍后重试");
        }
        return updated;
    }

    //删除待办:不存在或不是自己的统一 404
    @Override
    public void deleteTodo(Integer id, Integer userId) {
        if (id == null) {
            throw new BusinessException(400, "待办id不能为空");
        }
        int rows = todoMapper.deleteTodo(id, userId);
        if (rows == 0) {
            throw new BusinessException(404, "待办事项不存在");
        }
        log.info("删除待办事项成功：id={}, userId={}", id, userId);
    }

    //空值放行(表示不改),但是传了就必须合法
    private String normalize(String value, String label, int maxLength) {
        if (value == null) {
            return null;
        }
        String v = value.trim();
        if (v.isEmpty()) {
            throw new BusinessException(400, label + "不能为空");
        }
        if (v.length() > maxLength) {
            throw new BusinessException(400, label + "不能超过" + maxLength + "个字符");
        }
        return v;
    }

    //时间参数
    //解析 ISO 时间(yyyy-MM-ddTHH:mm:ss),空串返回 null,格式错抛 400
    private LocalDateTime parseDateTime(String value, String field) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(value.trim());
        } catch (DateTimeParseException e) {
            log.warn("时间参数格式错误: {}={}", field, value);
            throw new BusinessException(400, "时间格式错误，应为 yyyy-MM-ddTHH:mm:ss");
        }
    }
}