package com.example.demo.interceptor;

import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import com.example.demo.common.BusinessException;
import com.example.demo.context.UserContext;
import com.example.demo.entity.User;
import com.example.demo.mapper.UserMapper;
import com.example.demo.utils.JWTUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Component
public class TokenInterceptor implements HandlerInterceptor{

    private final JWTUtils jwtUtils;
    private final UserMapper userMapper;

    public TokenInterceptor(JWTUtils jwtUtils, UserMapper userMapper) {
        this.jwtUtils = jwtUtils;
        this.userMapper = userMapper;
    }

    @Override 
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception { 
        //如果不是Controller方法,直接放行(比如静态资源)
        if(!(handler instanceof HandlerMethod)) {
           return true; 
       }
       //放行options预检请求
         if(request.getMethod().equalsIgnoreCase("OPTIONS")) {
              return true; 
         }
        //获取请求头中的token
        String token = request.getHeader("Authorization");
        if(token == null || !token.startsWith("Bearer ")) {
        //抛异常给全局异常处理器
           throw new BusinessException(401, "未登录，请先登录"); 
        }
        //解析token(验签 + 过期校验)
        JWTUtils.TokenPayload payload = jwtUtils.parseToken(token.replace("Bearer ", "").trim());
        if(payload == null) {
           throw new BusinessException(401, "登录已失效，请重新登录");
        }
        //校验用户是否存在,以及 token 版本号是否已被作废(退出/改密/删号)
        User user = userMapper.findById(payload.userId());
        if(user == null || user.getTokenVersion() == null || user.getTokenVersion() != payload.version()) {
           throw new BusinessException(401, "登录已失效，请重新登录");
        }
        //存入上下文
        UserContext.setUserId(payload.userId());
        return true;
    }
    @Override 
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) throws Exception { 
        //清空上下文
        UserContext.clear();
    }
}