package com.damlink.template;

import com.damlink.template.support.ServiceIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;

import static org.assertj.core.api.Assertions.assertThat;

@ServiceIntegrationTest
class TemplateServiceApplicationTests {

    @Autowired
    private Environment environment;

    @Test
    void contextLoads() {
    }

    /** Preuve que src/main/resources/application.properties est bien chargé en test (non masqué). */
    @Test
    void mainConfiguration_isLoadedInTests() {
        assertThat(environment.getProperty("info.app.name")).isEqualTo("Template Service");
        assertThat(environment.getProperty("spring.mvc.problemdetails.enabled", Boolean.class)).isTrue();
        assertThat(environment.getProperty("spring.application.name")).isEqualTo("template-service");
        assertThat(environment.getActiveProfiles()).containsExactly("test");
        assertThat(environment.getProperty("spring.datasource.url")).startsWith("jdbc:h2:mem:testdb");
    }
}
