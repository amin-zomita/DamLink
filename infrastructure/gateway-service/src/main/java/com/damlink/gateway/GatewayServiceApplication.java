package com.damlink.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Point d'entrée unique de DamLink : http://localhost:8090/api/v1/...
 * Route vers les microservices par leur nom Eureka (lb://) et valide le jeton Keycloak.
 */
@SpringBootApplication
public class GatewayServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(GatewayServiceApplication.class, args);
    }
}
