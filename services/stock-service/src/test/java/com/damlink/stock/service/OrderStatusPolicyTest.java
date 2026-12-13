package com.damlink.stock.service;

import com.damlink.stock.domain.OrderStatus;
import com.damlink.stock.exception.BusinessRuleException;
import com.damlink.stock.service.OrderStatusPolicy.Actor;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Automate des commandes = tableau du contrat §1.3. */
class OrderStatusPolicyTest {

    private final OrderStatusPolicy policy = new OrderStatusPolicy();

    @ParameterizedTest(name = "{0} -> {1} : {2}, motif obligatoire {3}")
    @CsvSource({
            "PENDING, RESERVED, STOCK_MANAGER, false",
            "RESERVED, DELIVERED, STOCK_MANAGER, false",
            "RESERVED, PENDING, STOCK_MANAGER, true",
            "PENDING, REJECTED, STOCK_MANAGER, true",
            "RESERVED, REJECTED, STOCK_MANAGER, true",
            "PENDING, CANCELLED, HOSPITAL_OWNER, false",
            "RESERVED, CANCELLED, HOSPITAL_OWNER, false"})
    void allowedTransitions_haveActorAndReasonRule(OrderStatus from, OrderStatus to, Actor actor, boolean reasonRequired) {
        assertThat(policy.ruleFor(from, to)).isEqualTo(new OrderStatusPolicy.Rule(actor, reasonRequired));
    }

    @ParameterizedTest(name = "{0} -> {1} refusée")
    @CsvSource({
            "PENDING, PENDING",
            "PENDING, DELIVERED",
            "RESERVED, RESERVED",
            "DELIVERED, CANCELLED",
            "REJECTED, PENDING",
            "CANCELLED, RESERVED"})
    void forbiddenTransitions_throwInvalidStatusTransition(OrderStatus from, OrderStatus to) {
        assertThatThrownBy(() -> policy.ruleFor(from, to))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("INVALID_STATUS_TRANSITION");
    }

    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = {"DELIVERED", "REJECTED", "CANCELLED"})
    void terminalStatuses_allowNothing(OrderStatus terminal) {
        for (OrderStatus to : OrderStatus.values()) {
            assertThatThrownBy(() -> policy.ruleFor(terminal, to)).isInstanceOf(BusinessRuleException.class);
        }
    }
}
