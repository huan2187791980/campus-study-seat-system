package com.campus.seat;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@MapperScan("com.campus.seat.mapper")
@EnableScheduling
public class CampusSeatApplication {
    public static void main(String[] args) {
        SpringApplication.run(CampusSeatApplication.class, args);
    }
}
