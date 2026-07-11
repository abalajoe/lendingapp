package com.tezza.lending;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class LendingAppApplication {
    public static void main(String[] args) {
        SpringApplication.run(LendingAppApplication.class, args);
    }
}
