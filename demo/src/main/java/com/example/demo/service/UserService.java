package com.example.demo.service;

import com.example.demo.entity.User;

public  interface UserService {
    //注册
    void register(String name, String password);
    //登录
    String login(String name, String password);
    //退出登录(让该用户已签发的 token 全部失效)
    void logout(Integer userId);
    //根据id查找用户(前端展示用户信息)
    User findById(Integer id);
    //修改用户名
    User updateProfile(Integer id, String name);
    //修改密码
    void updatePassword(Integer id, String oldPassword, String newPassword);
    //注销账号(删除该用户的待办和用户本身)
    void deleteAccount(Integer id);
}