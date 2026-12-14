package com.example.ibmirestapi;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.sql.init.SqlInitializationAutoConfiguration;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication(exclude = SqlInitializationAutoConfiguration.class)
@EnableScheduling
@MapperScan("com.example.ibmirestapi.module")
public class IbmirestapiApplication {

    public static void main(String[] args) {
        SpringApplication.run(IbmirestapiApplication.class, args);
    }
}
