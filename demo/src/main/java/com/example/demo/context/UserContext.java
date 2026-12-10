package com.example.demo.context;
//用户上下文 基于ThreadLocal实现线程隔离
public class UserContext {
    //创建一个ThreadLocal对象，用于存储当前线程的用户ID 泛型里装的是用户信息对象
    private static final ThreadLocal<Integer> userIdThreadLocal = new ThreadLocal<>();
    //存入当前登录用户的ID
    public static void setUserId(Integer userId) {
        userIdThreadLocal.set(userId);
    }
    //获取当前登录用户的ID(在Controller/Service中调用)
    public static Integer getUserId() {
        return userIdThreadLocal.get();
    }
    //清除当前线程的用户ID(在拦截器的afterCompletion方法中调用)
    public static void clear() {
        userIdThreadLocal.remove();
    }
}
