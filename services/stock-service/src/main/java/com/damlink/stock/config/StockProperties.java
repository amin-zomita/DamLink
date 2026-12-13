package com.damlink.stock.config;

import com.damlink.stock.domain.BloodGroup;
import com.damlink.stock.domain.ProductType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.EnumMap;
import java.util.Map;

/**
 * Paramètres métier lus depuis config-repo/stock-service.properties (préfixe damlink.stock,
 * contrat §9). Les valeurs par défaut ci-dessous sont celles du contrat : elles s'appliquent si le
 * Config Server n'est pas joint (import optional:) ou si une clé manque (les maps sont fusionnées).
 */
@ConfigurationProperties(prefix = "damlink.stock")
@Validated
public class StockProperties {

    /** Seuil critique par groupe sanguin (en unités). */
    @NotNull
    private Map<BloodGroup, @NotNull @Positive Integer> criticalThreshold = defaultThresholds();

    /** Cron Spring de la tâche de péremption (toutes les heures par défaut). */
    @NotBlank
    private String expiryCheckCron = "0 0 * * * *";

    /** Centre des commandes et des entrées sans centre. */
    @NotNull
    @Positive
    private Long defaultCenterId = 1L;

    /** Durée de conservation par défaut après collectedAt, par type de produit. */
    @NotNull
    private Map<ProductType, @NotNull @Positive Integer> shelfLifeDays = defaultShelfLife();

    @Valid
    private HospitalVerification hospitalVerification = new HospitalVerification();

    public int thresholdFor(BloodGroup bloodGroup) {
        Integer value = criticalThreshold.get(bloodGroup);
        return value != null ? value : defaultThresholds().get(bloodGroup);
    }

    public int shelfLifeDaysFor(ProductType productType) {
        Integer value = shelfLifeDays.get(productType);
        return value != null ? value : defaultShelfLife().get(productType);
    }

    private static Map<BloodGroup, Integer> defaultThresholds() {
        Map<BloodGroup, Integer> map = new EnumMap<>(BloodGroup.class);
        map.put(BloodGroup.O_POS, 20);
        map.put(BloodGroup.O_NEG, 10);
        map.put(BloodGroup.A_POS, 15);
        map.put(BloodGroup.A_NEG, 5);
        map.put(BloodGroup.B_POS, 10);
        map.put(BloodGroup.B_NEG, 3);
        map.put(BloodGroup.AB_POS, 5);
        map.put(BloodGroup.AB_NEG, 2);
        return map;
    }

    private static Map<ProductType, Integer> defaultShelfLife() {
        Map<ProductType, Integer> map = new EnumMap<>(ProductType.class);
        map.put(ProductType.RED_CELLS, 42);
        map.put(ProductType.PLASMA, 365);
        map.put(ProductType.PLATELETS, 5);
        return map;
    }

    public Map<BloodGroup, Integer> getCriticalThreshold() {
        return criticalThreshold;
    }

    public void setCriticalThreshold(Map<BloodGroup, Integer> criticalThreshold) {
        this.criticalThreshold = criticalThreshold;
    }

    public String getExpiryCheckCron() {
        return expiryCheckCron;
    }

    public void setExpiryCheckCron(String expiryCheckCron) {
        this.expiryCheckCron = expiryCheckCron;
    }

    public Long getDefaultCenterId() {
        return defaultCenterId;
    }

    public void setDefaultCenterId(Long defaultCenterId) {
        this.defaultCenterId = defaultCenterId;
    }

    public Map<ProductType, Integer> getShelfLifeDays() {
        return shelfLifeDays;
    }

    public void setShelfLifeDays(Map<ProductType, Integer> shelfLifeDays) {
        this.shelfLifeDays = shelfLifeDays;
    }

    public HospitalVerification getHospitalVerification() {
        return hospitalVerification;
    }

    public void setHospitalVerification(HospitalVerification hospitalVerification) {
        this.hospitalVerification = hospitalVerification;
    }

    /** Interrupteur de l'appel MS5 à la création d'une commande (contrat §8). */
    public static class HospitalVerification {

        private boolean enabled = false;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }
    }
}
