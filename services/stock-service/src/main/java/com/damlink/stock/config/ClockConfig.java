package com.damlink.stock.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * Horloge unique du service (UTC) : toutes les dates passent par elle (voir service/StockClock),
 * ce qui permet de tester les péremptions avec une horloge fixe.
 */
@Configuration
public class ClockConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
