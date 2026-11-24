package com.sky;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication(scanBasePackages = {"com.sky.ferry", "com.sky.handler"})
@EnableScheduling
public class FerryTerminalApplication {
    public static void main(String[] args) {
        SpringApplication.run(FerryTerminalApplication.class, args);
    }
}
