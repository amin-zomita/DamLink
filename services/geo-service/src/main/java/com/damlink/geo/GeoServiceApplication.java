package com.damlink.geo;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.cloud.openfeign.EnableFeignClients;

/**
 * MS7 geo-service (port 8087, nom Eureka GEO-SERVICE) : copie locale des positions des donneurs,
 * recherche de proximité et alertes d'urgence sur stock critique (contrat docs/contracts/geo-service.md).
 * Aucun appel Feign en v1 (contrat §8) ; @EnableFeignClients est gardé comme dans le modèle.
 */
@SpringBootApplication
@EnableFeignClients
@ConfigurationPropertiesScan
public class GeoServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(GeoServiceApplication.class, args);
    }
}
