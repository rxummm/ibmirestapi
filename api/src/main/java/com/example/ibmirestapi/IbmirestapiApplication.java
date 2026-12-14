package com.example.ibmirestapi;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.sql.init.SqlInitializationAutoConfiguration;

@SpringBootApplication(exclude = SqlInitializationAutoConfiguration.class)
@MapperScan("com.example.ibmirestapi.module")
public class IbmirestapiApplication {

    public static void main(String[] args) {
        SpringApplication.run(IbmirestapiApplication.class, args);
    }
}
