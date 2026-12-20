package com.damlink.lab.config;

import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Paramètres métier damlink.lab.*. La durée de conservation des concentrés de globules rouges doit
 * rester égale à damlink.stock.shelf-life-days.RED_CELLS (MS4).
 */
@Validated
@ConfigurationProperties(prefix = "damlink.lab")
public record LabProperties(@DefaultValue("42") @Positive int redCellsShelfLifeDays) {
}
