package com.example.demo.service;

import java.time.LocalDateTime;

import com.example.demo.common.PageResult;
import com.example.demo.entity.Todo;

public interface TodoService {
    //添加待办事项(标题 + 内容 + 可选截止时间),返回创建好的待办
    Todo addTodo(Integer userId, String title, String content, LocalDateTime dueAt);
    //按条件分页查询待办(状态/关键字/创建时间/截止时间区间可选,支持排序与分页)
    PageResult<Todo> getTodos(Integer userId, Boolean status, String keyword,
                              String createdFrom, String createdTo,
                              String dueFrom, String dueTo, Boolean overdue,
                              String sort, String order, Integer page, Integer size);
    //根据id查询单条待办(只能查自己的)
    Todo getTodoById(Integer id, Integer userId);
    //更新待办(字段可选),clearDue=true 时清空截止时间
    Todo updateTodo(Integer id, Integer userId, String title, String content,
                    Boolean status, LocalDateTime dueAt, Boolean clearDue);
    //删除待办(只能删自己的)
    void deleteTodo(Integer id, Integer userId);
}