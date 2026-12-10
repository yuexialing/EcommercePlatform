package com.example.demo.common;

import java.util.List;

import lombok.Data;

/**
 * 分页响应包装
 */
@Data
public class PageResult<T> {
    private long total;   //总条数
    private int page;     //当前页码
    private int size;     //每页条数
    private List<T> list; //当前页数据

    public static <T> PageResult<T> of(long total, int page, int size, List<T> list) {
        PageResult<T> result = new PageResult<>();
        result.setTotal(total);
        result.setPage(page);
        result.setSize(size);
        result.setList(list);
        return result;
    }
}