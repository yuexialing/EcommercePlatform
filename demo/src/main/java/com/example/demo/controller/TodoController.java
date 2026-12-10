package com.example.demo.controller;


import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.demo.common.BusinessException;
import com.example.demo.common.Result;
import com.example.demo.context.UserContext;
import com.example.demo.entity.Todo;
import com.example.demo.service.TodoService;

@RestController
@RequestMapping ("/api/todos")
public class TodoController {
    private final TodoService todoService;

    public TodoController(TodoService todoService) {
        this.todoService = todoService;
    }
    //当前登录用户id:由 TokenInterceptor 写入 UserContext
    private Integer getCurrentUserId() {
        Integer userId = UserContext.getUserId();
        if (userId == null) {
            //兜底:拦截器未生效时也不让 null 继续往下传
            throw new BusinessException(401, "未登录，请先登录");
        }
        return userId;
    }
    //创建待办:POST /api/todos,可带 dueAt(截止时间)
    @PostMapping
    public Result<?> addTodo(@RequestBody Todo todo) {
        Integer userId = getCurrentUserId();
        Todo created = todoService.addTodo(userId, todo.getTitle(), todo.getContent(), todo.getDueAt());
        return Result.success(created);
    }
    //查询待办列表:GET /api/todos?status=&keyword=&createdFrom=&createdTo=&dueFrom=&dueTo=&overdue=&sort=&order=&page=&size=
    @GetMapping
    public Result<?> getTodoList(
            @RequestParam(required = false) Boolean status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String createdFrom,
            @RequestParam(required = false) String createdTo,
            @RequestParam(required = false) String dueFrom,
            @RequestParam(required = false) String dueTo,
            @RequestParam(required = false) Boolean overdue,
            @RequestParam(required = false, defaultValue = "created") String sort,
            @RequestParam(required = false, defaultValue = "desc") String order,
            @RequestParam(required = false, defaultValue = "1") Integer page,
            @RequestParam(required = false, defaultValue = "20") Integer size) {
        Integer userId = getCurrentUserId();
        return Result.success(todoService.getTodos(userId, status, keyword,
                createdFrom, createdTo, dueFrom, dueTo, overdue,
                sort, order, page, size));
    }
    //查询单条待办:GET /api/todos/{id}
    @GetMapping("/{id}")
    public Result<?> getTodo(@PathVariable Integer id) {
        Integer userId = getCurrentUserId();
        return Result.success(todoService.getTodoById(id, userId));
    }
    //更新待办:PUT /api/todos/{id};标题/内容/状态/截止时间都可选,clearDue=true 清空截止时间
    @PutMapping("/{id}")
    public Result<?> updateTodo(@PathVariable Integer id, @RequestBody Todo todo) {
        Integer userId = getCurrentUserId();
        Todo updated = todoService.updateTodo(id, userId,
                todo.getTitle(), todo.getContent(), todo.getStatus(),
                todo.getDueAt(), todo.getClearDue());
        return Result.success(updated);
    }
    //删除待办:DELETE /api/todos/{id}
    @DeleteMapping("/{id}")
    public Result<?> deleteTodo(@PathVariable Integer id) {
        Integer userId = getCurrentUserId();
        todoService.deleteTodo(id, userId);
        return Result.success(null);
    }
}