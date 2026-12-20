package com.damlink.transfusion.support;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guide §13.2 : le profil de test SURCHARGE src/main/resources/application.properties au lieu de le
 * remplacer. Si un application.properties revenait dans src/test, ces propriétés disparaîtraient.
 */
@ServiceIntegrationTest
class MainConfigurationLoadedTest {

    @Autowired
    private Environment environment;

    @Test
    void mainApplicationPropertiesAreLoaded() {
        assertThat(environment.getProperty("spring.application.name")).isEqualTo("transfusion-service");
        assertThat(environment.getProperty("info.app.name")).isEqualTo("transfusion-service");
        assertThat(environment.getProperty("spring.mvc.problemdetails.enabled", Boolean.class)).isTrue();
    }

    @Test
    void testProfileOverridesInfrastructure() {
        assertThat(environment.getActiveProfiles()).contains("test");
        assertThat(environment.getProperty("spring.cloud.config.enabled", Boolean.class)).isFalse();
        assertThat(environment.getProperty("eureka.client.enabled", Boolean.class)).isFalse();
        assertThat(environment.getProperty("spring.datasource.url")).startsWith("jdbc:h2:mem:");
    }
}
