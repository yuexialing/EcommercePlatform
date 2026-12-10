package com.example.demo.controller;

import java.util.Map;

import org.springframework.web.bind.annotation.PostMapping;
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
@RequestMapping ("/api/auth")
public class AuthController {
    private final UserService userService;

    public AuthController(UserService userService) {
        this.userService = userService;
    }
    //登录:POST /api/auth/login
    @PostMapping("/login")
    public Result<?> login(@RequestBody Map<String, String> body) {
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
        String token = userService.login(name, password);
        log.info("用户登录成功");
        return Result.success(token);
    }
    //退出登录:POST /api/auth/logout(需要带有效 token)
    @PostMapping("/logout")
    public Result<?> logout() {
        Integer userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException(401, "未登录，请先登录");
        }
        userService.logout(userId);
        log.info("用户退出登录: {}", userId);
        return Result.success(null);
    }
}