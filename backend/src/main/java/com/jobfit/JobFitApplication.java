package com.jobfit;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Entry point for the JobFit Employment Agency &amp; Smart Recruitment Platform backend API.
 */
@SpringBootApplication
@EnableScheduling
@EnableAsync
public class JobFitApplication {

    public static void main(String[] args) {
        SpringApplication.run(JobFitApplication.class, args);
    }
}
