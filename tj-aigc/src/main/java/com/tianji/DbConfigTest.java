package com.tianji;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;


@Component
public class DbConfigTest {

    @Value("${spring.datasource.url}")
    private String url;

    @Value("${spring.datasource.username}")
    private String username;


    @PostConstruct
    public void print(){
        System.out.println("数据库地址：" + url);
        System.out.println("数据库用户：" + username);
    }
}