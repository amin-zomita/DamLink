package com.damlink.stock.service;

import com.damlink.stock.domain.MovementType;
import com.damlink.stock.domain.UnitStatus;
import com.damlink.stock.exception.BusinessRuleException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Automate des unités = matrice du contrat §1.2. */
class UnitStatusPolicyTest {

    private final UnitStatusPolicy policy = new UnitStatusPolicy();

    @ParameterizedTest(name = "{0} -> {1} : {2}")
    @CsvSource({
            "AVAILABLE, RESERVED, RESERVATION",
            "AVAILABLE, QUARANTINED, QUARANTINE",
            "AVAILABLE, EXPIRED, EXPIRY",
            "AVAILABLE, DESTROYED, DESTRUCTION",
            "RESERVED, AVAILABLE, RELEASE",
            "RESERVED, DELIVERED, DELIVERY",
            "RESERVED, QUARANTINED, QUARANTINE",
            "RESERVED, EXPIRED, EXPIRY",
            "DELIVERED, TRANSFUSED, TRANSFUSION",
            "QUARANTINED, AVAILABLE, QUARANTINE_LIFTED",
            "QUARANTINED, RESERVED, QUARANTINE_LIFTED",
            "QUARANTINED, DESTROYED, DESTRUCTION",
            "EXPIRED, DESTROYED, DESTRUCTION"})
    void allowedTransitions_giveContractMovementType(UnitStatus from, UnitStatus to, MovementType expected) {
        assertThat(policy.movementFor(from, to)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} -> {1} refusée")
    @CsvSource({
            "RESERVED, DESTROYED",
            "DELIVERED, QUARANTINED",
            "DELIVERED, AVAILABLE",
            "QUARANTINED, EXPIRED",
            "EXPIRED, AVAILABLE",
            "AVAILABLE, AVAILABLE",
            "AVAILABLE, DELIVERED"})
    void forbiddenTransitions_throwInvalidStatusTransition(UnitStatus from, UnitStatus to) {
        assertThatThrownBy(() -> policy.movementFor(from, to))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("INVALID_STATUS_TRANSITION");
    }

    @ParameterizedTest
    @EnumSource(value = UnitStatus.class, names = {"TRANSFUSED", "DESTROYED"})
    void terminalStatuses_allowNothing(UnitStatus terminal) {
        for (UnitStatus to : UnitStatus.values()) {
            assertThat(policy.isAllowed(terminal, to)).isFalse();
        }
    }

    @Test
    void manualTargets_areQuarantineLiftAndDestruction() {
        assertThat(UnitStatusPolicy.MANUAL_TARGETS)
                .containsExactlyInAnyOrder(UnitStatus.QUARANTINED, UnitStatus.AVAILABLE, UnitStatus.DESTROYED);
    }
}
