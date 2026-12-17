package com.damlink.collection;

import com.damlink.collection.support.ServiceIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;

import static org.assertj.core.api.Assertions.assertThat;

@ServiceIntegrationTest
class CollectionServiceApplicationTests {

    @Autowired
    private Environment environment;

    /** Preuve que src/main/resources/application.properties est chargé en test (non masqué, guide §13.2). */
    @Test
    void mainConfiguration_isLoadedInTests() {
        assertThat(environment.getProperty("spring.application.name")).isEqualTo("collection-service");
        assertThat(environment.getProperty("server.port")).isEqualTo("8082");
        assertThat(environment.getProperty("spring.cloud.openfeign.circuitbreaker.enabled", Boolean.class)).isTrue();
        assertThat(environment.getActiveProfiles()).containsExactly("test");
        // Surcharges du profil de test
        assertThat(environment.getProperty("spring.datasource.url")).startsWith("jdbc:h2:mem:testdb");
        assertThat(environment.getProperty("spring.cloud.config.enabled", Boolean.class)).isFalse();
        assertThat(environment.getProperty("eureka.client.enabled", Boolean.class)).isFalse();
    }
}
