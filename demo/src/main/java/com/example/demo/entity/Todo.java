package com.example.demo.entity;

import java.time.LocalDateTime;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

import lombok.Data;

@Data
public class Todo {
    private Integer id;
    @JsonIgnore          //内部字段,不返回给前端
    private Integer userId;
    private String title;
    private String content;
    private Boolean status;
    private LocalDateTime dueAt;   //截止时间,可为空
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private Boolean clearDue;      //仅用于请求:true 表示清空截止时间,不会出现在响应里
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    
}