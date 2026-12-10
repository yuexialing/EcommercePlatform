package com.example.demo.entity;

import java.time.LocalDateTime;

import com.fasterxml.jackson.annotation.JsonIgnore;

import lombok.Data;
import lombok.ToString;

 @Data 
public class User {
    private Integer id;
    private String name;
    @JsonIgnore          //不序列化给前端
    @ToString.Exclude    //不进日志
    private String password;
    @JsonIgnore          //token 版本号属于内部状态,不暴露
    private Integer tokenVersion;
    private LocalDateTime createdTime;
    private LocalDateTime updatedTime;
}