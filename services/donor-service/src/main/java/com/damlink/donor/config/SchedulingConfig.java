package com.damlink.donor.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Active les tâches planifiées, sauf dans les tests. */
@Configuration
@EnableScheduling
@Profile("!test")
public class SchedulingConfig {
}
