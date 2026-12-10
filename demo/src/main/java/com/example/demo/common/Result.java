package com.example.demo.common;

import lombok.Data;

@Data
public class Result<T> {
    private Integer code;
    private String message; 
    private T data;
    //成功时封装方法
    public static <T> Result<T> success(T data) {
        Result<T> result = new Result<>();
        result.setCode(200);
        result.setMessage("成功");
        result.setData(data);
        return result;
    }
    //失败时封装方法(允许自定义错误码和错误信息)
    public static <T> Result<T> error(Integer code, String message) {
        Result<T> result = new Result<>();
        result.setCode(code);
        result.setMessage(message);
        return result;
    }
}

