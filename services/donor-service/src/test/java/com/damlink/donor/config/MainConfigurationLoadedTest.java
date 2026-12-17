package com.damlink.donor.config;

import com.damlink.donor.support.ServiceIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.PropertySource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Audit M7 (guide §13.2) : le contexte de test charge bien src/main/resources/application.properties,
 * simplement surchargé par application-test.properties, et DonorProperties est lié.
 */
@ServiceIntegrationTest
class MainConfigurationLoadedTest {

    @Autowired
    private ConfigurableEnvironment environment;

    @Autowired
    private DonorProperties donorProperties;

    @Test
    void mainApplicationProperties_areLoaded() {
        assertThat(environment.getProperty("spring.application.name")).isEqualTo("donor-service");
        assertThat(environment.getProperty("server.port")).isEqualTo("8081");
        assertThat(environment.getProperty("info.app.name")).isEqualTo("Donor Service");
        assertThat(environment.getProperty("info.app.owner")).isEqualTo("MS1");
        assertThat(environment.getProperty("spring.mvc.problemdetails.enabled")).isEqualTo("true");
        assertThat(environment.getProperty("spring.rabbitmq.listener.simple.retry.max-attempts")).isEqualTo("3");
        assertThat(environment.getProperty("spring.rabbitmq.listener.simple.default-requeue-rejected"))
                .isEqualTo("false");
        assertThat(environment.getProperty("damlink.donor.eligibility-refresh.fixed-delay", Duration.class))
                .isEqualTo(Duration.ofHours(1));
    }

    // info.app.name vient du fichier principal du classpath, pas d'un fichier de test
    @Test
    void infoAppName_comesFromMainApplicationProperties() {
        PropertySource<?> source = environment.getPropertySources().stream()
                // "configurationProperties" est l'adaptateur de Spring Boot qui agrège toutes les sources
                .filter(ps -> !"configurationProperties".equals(ps.getName()))
                .filter(ps -> ps.containsProperty("info.app.name"))
                .findFirst().orElseThrow();

        assertThat(source.getName()).contains("application.properties").doesNotContain("application-test");
    }

    // Le profil de test surcharge sans remplacer
    @Test
    void testProfile_overridesInfrastructure() {
        assertThat(environment.getActiveProfiles()).contains("test");
        assertThat(environment.getProperty("eureka.client.enabled")).isEqualTo("false");
        assertThat(environment.getProperty("spring.cloud.config.enabled")).isEqualTo("false");
        assertThat(environment.getProperty("spring.rabbitmq.listener.simple.auto-startup")).isEqualTo("false");
        assertThat(environment.getProperty("spring.datasource.url")).startsWith("jdbc:h2:mem:");
    }

    // Ni Config Server ni config-repo : les valeurs par défaut du contrat §5 s'appliquent
    @Test
    void donorProperties_areBound() {
        assertThat(donorProperties).isEqualTo(new DonorProperties(56, 180));
    }

    // Garde-fou du guide §13.2 : ce fichier masquerait la configuration principale
    @Test
    void noTestApplicationProperties() {
        assertThat(Files.exists(Path.of("src/test/resources/application.properties"))).isFalse();
        assertThat(getClass().getResource("/application-test.properties")).isNotNull();
    }
}
