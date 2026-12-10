package com.damlink.stock.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Active les tâches planifiées (job/UnitExpiryJob). Désactivable par
 * damlink.stock.scheduling.enabled=false (profil de test : la péremption y est testée par appel direct).
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "damlink.stock.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {
}
