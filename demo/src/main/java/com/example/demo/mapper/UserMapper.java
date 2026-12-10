package com.example.demo.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.example.demo.entity.User;

@Mapper 
public interface UserMapper {
    //根据name字段查找
    User findByName(String name);
    //根据id字段查找
    User findById(Integer id);
    //查询所有用户
    List<User> findAll();
    //新增用户
    int insertUser(User user);
    //更新用户
    int updateUser(User user);
    //只更新用户名
    int updateName(@Param("id") Integer id, @Param("name") String name);
    //删除用户
    int deleteUser(Integer id);
    //token 版本号 +1(退出登录、修改密码时调用)
    int bumpTokenVersion(Integer id);
}