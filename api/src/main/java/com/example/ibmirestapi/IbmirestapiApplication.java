package com.example.ibmirestapi;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@MapperScan("com.example.ibmirestapi.module")
public class IbmirestapiApplication {

    public static void main(String[] args) {
        SpringApplication.run(IbmirestapiApplication.class, args);
    }
}
