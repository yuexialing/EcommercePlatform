package com.example.demo.controller;

import java.util.Map;


import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.demo.common.BusinessException;
import com.example.demo.common.Result;
import com.example.demo.context.UserContext;
import com.example.demo.service.UserService;

import lombok.extern.slf4j.Slf4j;

@Slf4j 
@RestController 
@RequestMapping ("/api/users")

public class UserController {
    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }
    //从上下文取当前登录用户id
    private Integer currentUserId() {
        Integer userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException(401, "未登录，请先登录");
        }
        return userId;
    }
    //注册:POST /api/users(RESTful:向用户集合提交,即创建用户)
    @PostMapping
    public Result<?> register(@RequestBody Map<String, String> body) {
        String name = body.get("name");
        String password = body.get("password");
        //校验参数
        if (name == null || name.isBlank()) {
            throw new BusinessException(400, "用户名不能为空");
        }
        name = name.trim();
        if (name.length() > 50) {
            throw new BusinessException(400, "用户名不能超过50个字符");
        }
        if (password == null || password.isBlank()) {
            throw new BusinessException(400, "密码不能为空");
        }
        if (password.length() < 6) {
            throw new BusinessException(400, "密码长度不能小于6位");
        }
        if (password.length() > 64) {
            throw new BusinessException(400, "密码长度不能超过64位");
        }
        userService.register(name, password);
        log.info("用户注册成功");
        return Result.success(null);
    }
    //当前登录用户信息:GET /api/users/me
    @GetMapping("/me")
    public Result<?> me() {
        return Result.success(userService.findById(currentUserId()));
    }
    //按id查用户:GET /api/users/{id},只能查自己
    @GetMapping("/{id}")
    public Result<?> getById(@PathVariable Integer id) {
        Integer userId = currentUserId();
        if (!userId.equals(id)) {
            throw new BusinessException(403, "只能查看自己的信息");
        }
        return Result.success(userService.findById(id));
    }
    //修改用户名:PUT /api/users/me
    @PutMapping("/me")
    public Result<?> updateProfile(@RequestBody Map<String, String> body) {
        String name = body.get("name");
        if (name == null || name.isBlank()) {
            throw new BusinessException(400, "用户名不能为空");
        }
        name = name.trim();
        if (name.length() > 50) {
            throw new BusinessException(400, "用户名不能超过50个字符");
        }
        return Result.success(userService.updateProfile(currentUserId(), name));
    }
    //修改密码:PUT /api/users/me/password,改完旧 token 立即失效
    @PutMapping("/me/password")
    public Result<?> updatePassword(@RequestBody Map<String, String> body) {
        String oldPassword = body.get("oldPassword");
        String newPassword = body.get("newPassword");
        if (oldPassword == null || oldPassword.isBlank()) {
            throw new BusinessException(400, "旧密码不能为空");
        }
        if (newPassword == null || newPassword.isBlank()) {
            throw new BusinessException(400, "新密码不能为空");
        }
        if (newPassword.length() < 6 || newPassword.length() > 64) {
            throw new BusinessException(400, "新密码长度需在6-64位之间");
        }
        userService.updatePassword(currentUserId(), oldPassword, newPassword);
        return Result.success(null);
    }
    //注销账号:DELETE /api/users/me
    @DeleteMapping("/me")
    public Result<?> deleteAccount() {
        Integer userId = currentUserId();
        userService.deleteAccount(userId);
        log.info("用户注销账号: {}", userId);
        return Result.success(null);
    }
}