package com.damlink.geo.service;

import com.damlink.geo.config.GeoProperties;
import com.damlink.geo.domain.AlertStatus;
import com.damlink.geo.domain.BloodGroup;
import com.damlink.geo.domain.EmergencyAlert;
import com.damlink.geo.dto.AlertResponse;
import com.damlink.geo.dto.AlertStatusUpdateRequest;
import com.damlink.geo.dto.NearbyDonorResponse;
import com.damlink.geo.exception.BusinessRuleException;
import com.damlink.geo.exception.ResourceNotFoundException;
import com.damlink.geo.repository.AlertRecipientRepository;
import com.damlink.geo.repository.EmergencyAlertRepository;
import com.damlink.geo.security.CurrentUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.damlink.geo.support.TestData.NOW;
import static com.damlink.geo.support.TestData.TUNIS_LAT;
import static com.damlink.geo.support.TestData.TUNIS_LON;
import static com.damlink.geo.support.TestData.alert;
import static com.damlink.geo.support.TestData.critical;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AlertServiceTest {

    @Mock
    private EmergencyAlertRepository alerts;
    @Mock
    private AlertRecipientRepository recipients;
    @Mock
    private NearbyDonorService nearbyDonorService;
    @Mock
    private CurrentUser currentUser;

    private AlertService service;

    @BeforeEach
    void setUp() {
        service = new AlertService(alerts, recipients, nearbyDonorService, new GeoProperties(10, 100, 50),
                Clock.fixed(NOW, ZoneOffset.UTC), currentUser);
    }

    @Test
    void onStockCritical_createsOpenAlertWithRecipients() {
        UUID eventId = UUID.randomUUID();
        when(alerts.existsByCenterIdAndBloodGroupAndStatus(1L, BloodGroup.A_POS, AlertStatus.OPEN)).thenReturn(false);
        when(nearbyDonorService.findCompatibleDonors(TUNIS_LAT, TUNIS_LON, 10.0, BloodGroup.A_POS)).thenReturn(List.of(
                new NearbyDonorResponse(1L, "donor1", BloodGroup.O_NEG, 3.01, null),
                new NearbyDonorResponse(2L, "donor2", BloodGroup.A_POS, 6.01, null)));
        when(alerts.save(any(EmergencyAlert.class))).thenAnswer(inv -> inv.getArgument(0));

        Optional<EmergencyAlert> created = service.onStockCritical(eventId, critical(BloodGroup.A_POS));

        assertThat(created).isPresent();
        EmergencyAlert a = created.get();
        assertThat(a.getStatus()).isEqualTo(AlertStatus.OPEN);
        assertThat(a.getSourceEventId()).isEqualTo(eventId);
        assertThat(a.getRadiusKm()).isEqualTo(10.0);
        assertThat(a.getCreatedAt()).isEqualTo(NOW);
        assertThat(a.getCompatibleGroups()).containsExactlyInAnyOrder(
                BloodGroup.A_POS, BloodGroup.A_NEG, BloodGroup.O_POS, BloodGroup.O_NEG);
        assertThat(a.getRecipients()).extracting("donorId").containsExactly(1L, 2L);
        assertThat(a.getRecipients()).allSatisfy(r -> {
            assertThat(r.getNotifiedAt()).isEqualTo(NOW);
            assertThat(r.getAlert()).isSameAs(a);
        });
    }

    @Test
    void onStockCritical_existingOpenAlert_createsNothing() {
        when(alerts.existsByCenterIdAndBloodGroupAndStatus(1L, BloodGroup.O_NEG, AlertStatus.OPEN)).thenReturn(true);

        Optional<EmergencyAlert> created = service.onStockCritical(UUID.randomUUID(), critical(BloodGroup.O_NEG));

        assertThat(created).isEmpty();
        verify(alerts, never()).save(any());
        verifyNoInteractions(nearbyDonorService);
    }

    @Test
    void onStockCritical_noDonor_stillCreatesAlert() {
        when(nearbyDonorService.findCompatibleDonors(anyDouble(), anyDouble(), anyDouble(), any())).thenReturn(List.of());
        when(alerts.save(any(EmergencyAlert.class))).thenAnswer(inv -> inv.getArgument(0));

        Optional<EmergencyAlert> created = service.onStockCritical(UUID.randomUUID(), critical(BloodGroup.O_NEG));

        assertThat(created).isPresent();
        assertThat(created.get().getRecipients()).isEmpty();
        verify(alerts).save(any(EmergencyAlert.class));
    }

    @Test
    void onStockCritical_missingField_throwsInvalidEventPayload() {
        var payload = new com.damlink.geo.messaging.event.StockLevelCriticalPayload(1L, "CNTS Tunis", TUNIS_LAT,
                TUNIS_LON, null, 4, 10, NOW);

        assertThatThrownBy(() -> service.onStockCritical(UUID.randomUUID(), payload))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("INVALID_EVENT_PAYLOAD");
        verifyNoInteractions(alerts);
    }

    @Test
    void updateStatus_openToClosed_setsClosedAtAndReason() {
        EmergencyAlert open = alert(3L, AlertStatus.OPEN);
        when(alerts.findById(3L)).thenReturn(Optional.of(open));
        when(alerts.saveAndFlush(any(EmergencyAlert.class))).thenAnswer(inv -> inv.getArgument(0));

        AlertResponse response = service.updateStatus(3L, new AlertStatusUpdateRequest(AlertStatus.CLOSED, "stock reconstitue"));

        assertThat(response.status()).isEqualTo(AlertStatus.CLOSED);
        assertThat(response.closedAt()).isEqualTo(NOW);
        ArgumentCaptor<EmergencyAlert> saved = ArgumentCaptor.forClass(EmergencyAlert.class);
        verify(alerts).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getClosedReason()).isEqualTo("stock reconstitue");
    }

    @Test
    void updateStatus_alreadyClosed_throws409InvalidStatusTransition() {
        when(alerts.findById(3L)).thenReturn(Optional.of(alert(3L, AlertStatus.CLOSED)));

        assertThatThrownBy(() -> service.updateStatus(3L, new AlertStatusUpdateRequest(AlertStatus.CLOSED, null)))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("INVALID_STATUS_TRANSITION");
        verify(alerts, never()).saveAndFlush(any());
    }

    @Test
    void updateStatus_targetOpen_throws409InvalidStatusTransition() {
        when(alerts.findById(3L)).thenReturn(Optional.of(alert(3L, AlertStatus.OPEN)));

        assertThatThrownBy(() -> service.updateStatus(3L, new AlertStatusUpdateRequest(AlertStatus.OPEN, null)))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("INVALID_STATUS_TRANSITION");
    }

    @Test
    void get_unknown_throwsNotFound() {
        when(alerts.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(99L)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void myAlerts_withoutUsernameClaim_returnsEmptyList() {
        when(currentUser.username()).thenReturn(null);

        assertThat(service.myAlerts()).isEmpty();
        verifyNoInteractions(recipients);
    }

    @Test
    void myAlerts_returnsOwnDistanceFromTokenUsername() {
        EmergencyAlert open = alert(3L, AlertStatus.OPEN);
        when(currentUser.username()).thenReturn("donor1");
        when(recipients.findByUsernameAndAlertStatus("donor1", AlertStatus.OPEN)).thenReturn(open.getRecipients());

        assertThat(service.myAlerts()).singleElement().satisfies(m -> {
            assertThat(m.alertId()).isEqualTo(3L);
            assertThat(m.distanceKm()).isEqualTo(3.01);
        });
    }

    @Test
    void myAlerts_neverReturnsClosedAlert() {
        EmergencyAlert closed = alert(4L, AlertStatus.CLOSED);
        when(currentUser.username()).thenReturn("donor1");
        when(recipients.findByUsernameAndAlertStatus("donor1", AlertStatus.OPEN)).thenReturn(closed.getRecipients());

        assertThat(service.myAlerts()).isEmpty();
    }
}
