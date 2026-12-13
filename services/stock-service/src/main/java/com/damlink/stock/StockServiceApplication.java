package com.damlink.stock;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.cloud.openfeign.EnableFeignClients;

/**
 * MS4 stock-service (port 8084, nom Eureka STOCK-SERVICE) : inventaire des produits sanguins,
 * péremptions, commandes des hôpitaux, réservation FEFO, délivrance et seuils critiques.
 * Contrat : docs/contracts/stock-service.md.
 */
@SpringBootApplication
@EnableFeignClients
@ConfigurationPropertiesScan
public class StockServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(StockServiceApplication.class, args);
    }
}
