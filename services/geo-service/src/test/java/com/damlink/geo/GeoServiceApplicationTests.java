package com.damlink.geo;

import com.damlink.geo.config.GeoProperties;
import com.damlink.geo.support.ServiceIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;

import static org.assertj.core.api.Assertions.assertThat;

@ServiceIntegrationTest
class GeoServiceApplicationTests {

    @Autowired
    private Environment environment;
    @Autowired
    private GeoProperties geoProperties;

    @Test
    void contextLoads() {
    }

    /** Preuve que src/main/resources/application.properties est bien chargé en test (non masqué). */
    @Test
    void mainConfiguration_isLoadedInTests() {
        assertThat(environment.getProperty("info.app.name")).isEqualTo("Geo Service");
        assertThat(environment.getProperty("spring.application.name")).isEqualTo("geo-service");
        assertThat(environment.getProperty("server.port")).isEqualTo("8087");
        assertThat(environment.getProperty("spring.mvc.problemdetails.enabled", Boolean.class)).isTrue();
        assertThat(environment.getActiveProfiles()).containsExactly("test");
        assertThat(environment.getProperty("spring.datasource.url")).startsWith("jdbc:h2:mem:testdb");
        assertThat(environment.getProperty("spring.sql.init.mode")).isEqualTo("never");
    }

    /** Valeurs par défaut du code, identiques à config-repo/geo-service.properties (contrat §9). */
    @Test
    void geoProperties_defaults() {
        assertThat(geoProperties.defaultRadiusKm()).isEqualTo(10.0);
        assertThat(geoProperties.maxRadiusKm()).isEqualTo(100.0);
        assertThat(geoProperties.maxRecipients()).isEqualTo(50);
    }
}
