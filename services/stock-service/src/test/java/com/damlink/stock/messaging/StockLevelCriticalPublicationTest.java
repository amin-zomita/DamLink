package com.damlink.stock.messaging;

import com.damlink.stock.domain.BloodGroup;
import com.damlink.stock.domain.BloodUnit;
import com.damlink.stock.domain.HospitalOrder;
import com.damlink.stock.domain.StorageCenter;
import com.damlink.stock.dto.UnitStatusUpdateRequest;
import com.damlink.stock.domain.UnitStatus;
import com.damlink.stock.messaging.event.EventEnvelope;
import com.damlink.stock.messaging.event.StockLevelCriticalPayload;
import com.damlink.stock.repository.StockLevelAlertStateRepository;
import com.damlink.stock.service.StockLevelMonitor;
import com.damlink.stock.service.UnitService;
import com.damlink.stock.support.DbFixture;
import com.damlink.stock.support.ServiceIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;

import static com.damlink.stock.support.TestJwt.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Production de stock.level.critical (contrat §6, guide §12.4) : RabbitTemplate est le mock de
 * @ServiceIntegrationTest ; l'envoi n'a lieu qu'après le commit, une fois par franchissement.
 */
@ServiceIntegrationTest
class StockLevelCriticalPublicationTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ApplicationContext context;
    @Autowired
    private RabbitTemplate rabbitTemplate;
    @Autowired
    private StockLevelMonitor stockLevelMonitor;
    @Autowired
    private StockLevelAlertStateRepository alertStateRepository;
    @Autowired
    private UnitService unitService;
    @Autowired
    private TransactionTemplate transactionTemplate;

    private DbFixture db;
    private StorageCenter center;
    private final List<BloodUnit> units = new ArrayList<>();

    @BeforeEach
    void setUp() {
        db = new DbFixture(context);
        db.clear();
        units.clear();
        center = db.center("CNTS-TUNIS", true);
        for (int i = 0; i < 11; i++) {                 // seuil O_NEG = 10 : 11 = seuil + 1
            units.add(db.available(center, BloodGroup.O_NEG, 5 + i));
        }
        stockLevelMonitor.initialize();               // état initial au-dessus du seuil, sans publication
    }

    @Test
    void twoReservationsBelowThreshold_publishOnceAfterCommit_withContractPayload() throws Exception {
        HospitalOrder first = db.pendingOrder(center, 1, BloodGroup.O_NEG, 2);
        HospitalOrder second = db.pendingOrder(center, 1, BloodGroup.O_NEG, 1);

        reserve(first);    // 11 -> 9 : franchissement
        reserve(second);   // 9 -> 8 : déjà sous le seuil, pas de nouvelle publication

        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(rabbitTemplate, times(1)).convertAndSend(eq("damlink.events"), eq("stock.level.critical"), captor.capture());
        EventEnvelope<?> envelope = (EventEnvelope<?>) captor.getValue();
        assertThat(envelope.eventId()).isNotNull();
        assertThat(envelope.type()).isEqualTo("stock.level.critical");
        assertThat(envelope.version()).isEqualTo(1);
        assertThat(envelope.source()).isEqualTo("stock-service");
        StockLevelCriticalPayload payload = (StockLevelCriticalPayload) envelope.payload();
        assertThat(payload.centerId()).isEqualTo(center.getId());
        assertThat(payload.centerName()).isEqualTo(center.getName());
        assertThat(payload.latitude()).isEqualTo(36.8065);
        assertThat(payload.longitude()).isEqualTo(10.1815);
        assertThat(payload.bloodGroup()).isEqualTo(BloodGroup.O_NEG);
        assertThat(payload.availableUnits()).isEqualTo(9);
        assertThat(payload.threshold()).isEqualTo(10);
        assertThat(payload.detectedAt()).isNotNull();
        assertThat(envelope.occurredAt()).isEqualTo(payload.detectedAt());
        verify(rabbitTemplate, times(1)).convertAndSend(anyString(), anyString(), any(Object.class));
    }

    @Test
    void transactionRolledBack_publishesNothing_andAlertStateUnchanged() {
        transactionTemplate.executeWithoutResult(status -> {
            unitService.changeStatus(units.get(0).getCode(), new UnitStatusUpdateRequest(UnitStatus.QUARANTINED, "Test"));
            unitService.changeStatus(units.get(1).getCode(), new UnitStatusUpdateRequest(UnitStatus.QUARANTINED, "Test"));
            status.setRollbackOnly();                 // 9 < 10 dans la transaction, puis annulation
        });

        verify(rabbitTemplate, never()).convertAndSend(anyString(), anyString(), any(Object.class));
        assertThat(alertStateRepository.findByCenterIdAndBloodGroup(center.getId(), BloodGroup.O_NEG))
                .hasValueSatisfying(s -> assertThat(s.isBelowThreshold()).isFalse());
    }

    @Test
    void reservationFailingInsufficientStock_publishesNothing() throws Exception {
        HospitalOrder tooBig = db.pendingOrder(center, 1, BloodGroup.O_NEG, 12);

        mvc.perform(patch("/api/v1/orders/" + tooBig.getId() + "/status").with(as("STOCK_MANAGER"))
                        .contentType(APPLICATION_JSON).content("{\"status\":\"RESERVED\"}"))
                .andExpect(status().isConflict());

        verify(rabbitTemplate, never()).convertAndSend(anyString(), anyString(), any(Object.class));
    }

    private void reserve(HospitalOrder order) throws Exception {
        mvc.perform(patch("/api/v1/orders/" + order.getId() + "/status").with(as("STOCK_MANAGER"))
                        .contentType(APPLICATION_JSON).content("{\"status\":\"RESERVED\"}"))
                .andExpect(status().isOk());
    }
}
