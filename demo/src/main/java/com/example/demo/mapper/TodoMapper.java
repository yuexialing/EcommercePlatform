package com.example.demo.mapper;

import java.time.LocalDateTime;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.example.demo.entity.Todo;

@Mapper 
public interface TodoMapper {
    //根据id字段查找
    Todo findById(Integer id);
    //新增todo
    int insertTodo(Todo todo);
    //更新todo(动态SQL:只更新传了值的字段,并限定只能改自己的)
    int updateTodo(Todo todo);
    //删除todo(限定只能删自己的)
    int deleteTodo(@Param("id") Integer id, @Param("userId") Integer userId);
    //删除某个用户的全部待办(注销账号时调用)
    int deleteByUserId(Integer userId);
    //按条件查询当前用户的待办(状态/关键字/创建时间/截止时间 + 排序 + 分页)
    List<Todo> findByCondition(@Param("userId") Integer userId,
                               @Param("status") Boolean status,
                               @Param("keyword") String keyword,
                               @Param("createdFrom") LocalDateTime createdFrom,
                               @Param("createdTo") LocalDateTime createdTo,
                               @Param("dueFrom") LocalDateTime dueFrom,
                               @Param("dueTo") LocalDateTime dueTo,
                               @Param("overdue") Boolean overdue,
                               @Param("now") LocalDateTime now,
                               @Param("sort") String sort,
                               @Param("order") String order,
                               @Param("offset") int offset,
                               @Param("limit") int limit);
    //按条件统计总数(条件与 findByCondition 保持一致)
    int countByCondition(@Param("userId") Integer userId,
                         @Param("status") Boolean status,
                         @Param("keyword") String keyword,
                         @Param("createdFrom") LocalDateTime createdFrom,
                         @Param("createdTo") LocalDateTime createdTo,
                         @Param("dueFrom") LocalDateTime dueFrom,
                         @Param("dueTo") LocalDateTime dueTo,
                         @Param("overdue") Boolean overdue,
                         @Param("now") LocalDateTime now);
}