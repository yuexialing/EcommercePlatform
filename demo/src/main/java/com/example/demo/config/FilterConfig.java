package com.example.demo.config;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.example.demo.filter.CorsFilter;

@Configuration 
public class FilterConfig {
    @Bean 
    public FilterRegistrationBean<CorsFilter> corsFilter() {
        FilterRegistrationBean<CorsFilter> Bean = new FilterRegistrationBean<>();
        Bean.setFilter(new CorsFilter());
        Bean.addUrlPatterns("/*");
        Bean.setOrder(1);//跨域优先
        return Bean;
    }
}
