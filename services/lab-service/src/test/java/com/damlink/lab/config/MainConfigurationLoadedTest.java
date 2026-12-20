package com.damlink.lab.config;

import com.damlink.lab.support.ServiceIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guide §13.2 : le profil de test SURCHARGE src/main/resources/application.properties sans le
 * remplacer. Ces valeurs n'existent que dans la configuration principale.
 */
@ServiceIntegrationTest
class MainConfigurationLoadedTest {

    @Autowired Environment environment;

    @Test
    void mainApplicationProperties_areLoaded() {
        assertThat(environment.getProperty("info.app.name")).isEqualTo("Lab Service");
        assertThat(environment.getProperty("spring.mvc.problemdetails.enabled")).isEqualTo("true");
        assertThat(environment.getProperty("spring.application.name")).isEqualTo("lab-service");
    }

    @Test
    void testProfile_overridesInfrastructure() {
        assertThat(environment.getActiveProfiles()).containsExactly("test");
        assertThat(environment.getProperty("spring.datasource.url")).startsWith("jdbc:h2:mem:");
        assertThat(environment.getProperty("eureka.client.enabled")).isEqualTo("false");
        assertThat(environment.getProperty("spring.cloud.config.enabled")).isEqualTo("false");
    }
}
