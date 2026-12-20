package com.damlink.stock;

import com.damlink.stock.config.SchedulingConfig;
import com.damlink.stock.config.StockProperties;
import com.damlink.stock.domain.BloodGroup;
import com.damlink.stock.domain.ProductType;
import com.damlink.stock.support.ServiceIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;

import static org.assertj.core.api.Assertions.assertThat;

@ServiceIntegrationTest
class StockServiceApplicationTests {

    @Autowired
    private Environment environment;
    @Autowired
    private StockProperties properties;
    @Autowired
    private ApplicationContext context;

    @Test
    void contextLoads() {
    }

    /** Preuve que src/main/resources/application.properties est bien chargé en test (non masqué). */
    @Test
    void mainConfiguration_isLoadedInTests() {
        assertThat(environment.getProperty("info.app.name")).isEqualTo("Stock Service");
        assertThat(environment.getProperty("spring.mvc.problemdetails.enabled", Boolean.class)).isTrue();
        assertThat(environment.getProperty("spring.application.name")).isEqualTo("stock-service");
        assertThat(environment.getProperty("server.port")).isEqualTo("8084");
        assertThat(environment.getActiveProfiles()).containsExactly("test");
        assertThat(environment.getProperty("spring.datasource.url")).startsWith("jdbc:h2:mem:testdb");
    }

    /** Sans Config Server, les valeurs par défaut du contrat §9 s'appliquent. */
    @Test
    void stockProperties_haveSafeDefaultsWithoutConfigServer() {
        assertThat(properties.thresholdFor(BloodGroup.O_NEG)).isEqualTo(10);
        assertThat(properties.thresholdFor(BloodGroup.O_POS)).isEqualTo(20);
        assertThat(properties.shelfLifeDaysFor(ProductType.RED_CELLS)).isEqualTo(42);
        assertThat(properties.shelfLifeDaysFor(ProductType.PLATELETS)).isEqualTo(5);
        assertThat(properties.getDefaultCenterId()).isEqualTo(1L);
        assertThat(properties.getExpiryCheckCron()).isEqualTo("0 0 * * * *");
        assertThat(properties.getHospitalVerification().isEnabled()).isFalse();
    }

    /** damlink.stock.scheduling.enabled=false en test : aucune tâche planifiée. */
    @Test
    void scheduling_isDisabledInTests() {
        assertThat(context.getBeanNamesForType(SchedulingConfig.class)).isEmpty();
    }
}
