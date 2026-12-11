package com.damlink.donor;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class DonorServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(DonorServiceApplication.class, args);
    }
}