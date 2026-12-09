package com.damlink.template;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.cloud.openfeign.EnableFeignClients;

/**
 * Modèle de microservice DamLink (port 8099, nom Eureka TEMPLATE-SERVICE).
 * À copier pour créer un service : voir README.md, section « Copier ce modèle ».
 */
@SpringBootApplication
@EnableFeignClients
@ConfigurationPropertiesScan
public class TemplateServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(TemplateServiceApplication.class, args);
    }
}
