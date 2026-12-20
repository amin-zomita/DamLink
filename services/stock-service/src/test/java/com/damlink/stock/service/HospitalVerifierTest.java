package com.damlink.stock.service;

import com.damlink.stock.client.TransfusionClient;
import com.damlink.stock.client.dto.HospitalDto;
import com.damlink.stock.config.StockProperties;
import com.damlink.stock.exception.BusinessRuleException;
import com.damlink.stock.exception.RemoteAccessDeniedException;
import com.damlink.stock.exception.RemoteServiceUnavailableException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Interrupteur damlink.stock.hospital-verification.enabled et réponse de MS5 (contrat §5, §8). */
@ExtendWith(MockitoExtension.class)
class HospitalVerifierTest {

    @Mock
    private TransfusionClient transfusionClient;

    private final StockProperties properties = new StockProperties();

    private HospitalVerifier verifier() {
        return new HospitalVerifier(properties, transfusionClient);
    }

    @Test
    void disabled_acceptsWithoutAnyRemoteCall() {
        properties.getHospitalVerification().setEnabled(false);

        assertThatCode(() -> verifier().verify(1L)).doesNotThrowAnyException();
        verifyNoInteractions(transfusionClient);
    }

    @Test
    void enabled_activeHospital_accepts() {
        properties.getHospitalVerification().setEnabled(true);
        when(transfusionClient.getHospital(1L)).thenReturn(new HospitalDto(1L, "CHU Charles Nicolle", true));

        assertThatCode(() -> verifier().verify(1L)).doesNotThrowAnyException();
        verify(transfusionClient).getHospital(1L);
    }

    @Test
    void enabled_inactiveHospital_refusesWith409HospitalInactive() {
        properties.getHospitalVerification().setEnabled(true);
        when(transfusionClient.getHospital(2L)).thenReturn(new HospitalDto(2L, "Hôpital fermé", false));

        assertThatThrownBy(() -> verifier().verify(2L))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("HOSPITAL_INACTIVE");
    }

    @Test
    void enabled_emptyBody_refusesWith503() {
        properties.getHospitalVerification().setEnabled(true);
        when(transfusionClient.getHospital(1L)).thenReturn(null);

        assertThatThrownBy(() -> verifier().verify(1L)).isInstanceOf(RemoteServiceUnavailableException.class);
    }

    @Test
    void enabled_notFoundFromFallback_isPropagated() {
        properties.getHospitalVerification().setEnabled(true);
        BusinessRuleException notFound = new BusinessRuleException("HOSPITAL_NOT_FOUND", "inconnu");
        when(transfusionClient.getHospital(9L)).thenThrow(notFound);

        assertThatThrownBy(() -> verifier().verify(9L)).isSameAs(notFound);
    }

    @Test
    void enabled_accessDeniedFromFallback_isPropagated() {
        properties.getHospitalVerification().setEnabled(true);
        RemoteAccessDeniedException denied = new RemoteAccessDeniedException(403);
        when(transfusionClient.getHospital(1L)).thenThrow(denied);

        assertThatThrownBy(() -> verifier().verify(1L)).isSameAs(denied);
    }

    @Test
    void enabled_remoteDownFromFallback_isPropagated() {
        properties.getHospitalVerification().setEnabled(true);
        RemoteServiceUnavailableException down = new RemoteServiceUnavailableException("panne");
        when(transfusionClient.getHospital(1L)).thenThrow(down);

        assertThatThrownBy(() -> verifier().verify(1L)).isSameAs(down);
    }
}
