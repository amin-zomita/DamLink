package com.damlink.transfusion.service;

import com.damlink.transfusion.dto.*;
import com.damlink.transfusion.entity.*;
import com.damlink.transfusion.enums.*;
import com.damlink.transfusion.exception.BusinessException;
import com.damlink.transfusion.feign.StockClient;
import com.damlink.transfusion.feign.StockUnitResponse;
import com.damlink.transfusion.messaging.TransfusionEventPublisher;
import com.damlink.transfusion.repository.*;
import com.damlink.transfusion.security.SecurityUtils;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import java.time.LocalDate;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TransfusionServiceTest {
    @Mock private TransfusionRepository transfusionRepository;
    @Mock private PatientRepository patientRepository;
    @Mock private HospitalRepository hospitalRepository;
    @Mock private AdverseReactionRepository reactionRepository;
    @Mock private StockClient stockClient;
    @Mock private TransfusionEventPublisher eventPublisher;
    @Mock private SecurityUtils securityUtils;
    @Mock private HospitalService hospitalService;
    @InjectMocks private TransfusionService transfusionService;
    private Patient patientHospital1;

    @BeforeEach
    void setUp() {
        patientHospital1 = Patient.builder().id(10L).anonymousCode("PAT-TN-001")
                .bloodGroup(BloodGroup.A_POS).birthYear(1990).hospitalId(1L).build();
    }
    @Test
    void recordTransfusionShouldSucceed() {
        when(securityUtils.getCurrentHospitalId()).thenReturn(1L);
        when(patientRepository.findById(10L)).thenReturn(Optional.of(patientHospital1));
        when(transfusionRepository.existsByUnitCode("UNIT-1")).thenReturn(false);
        when(stockClient.getUnitByCode("UNIT-1")).thenReturn(
                unit("UNIT-1", BloodGroup.O_NEG, "DELIVERED", 1L, LocalDate.now().plusDays(10), false));
        when(transfusionRepository.save(any())).thenAnswer(i -> { Transfusion t = i.getArgument(0); t.setId(50L); return t; });

        TransfusionResponse res = transfusionService.recordTransfusion(new TransfusionRequest(10L, "UNIT-1", "Inf. Sarra", "RAS"));
        assertEquals(50L, res.id());
        verify(eventPublisher).publishTransfusionRecorded(any());
    }

    @Test
    void recordTransfusionShouldRejectIncompatibleBloodWith409() {
        when(securityUtils.getCurrentHospitalId()).thenReturn(1L);
        when(patientRepository.findById(10L)).thenReturn(Optional.of(patientHospital1));
        when(transfusionRepository.existsByUnitCode("UNIT-2")).thenReturn(false);
        when(stockClient.getUnitByCode("UNIT-2")).thenReturn(
                unit("UNIT-2", BloodGroup.B_POS, "DELIVERED", 1L, LocalDate.now().plusDays(10), false));

        BusinessException ex = assertThrows(BusinessException.class, () ->
                transfusionService.recordTransfusion(new TransfusionRequest(10L, "UNIT-2", "Inf. Sarra", null)));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
    }
    @Test
    void recordTransfusionShouldRejectOtherHospitalWith403() {
        when(securityUtils.getCurrentHospitalId()).thenReturn(2L);
        when(patientRepository.findById(10L)).thenReturn(Optional.of(patientHospital1));

        BusinessException ex = assertThrows(BusinessException.class, () ->
                transfusionService.recordTransfusion(new TransfusionRequest(10L, "UNIT-3", "Inf. Ali", null)));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
        assertEquals("FORBIDDEN", ex.getCode());
    }

    @Test
    void reportReactionShouldSucceed() {
        Transfusion t = Transfusion.builder().id(50L).unitCode("UNIT-1").hospitalId(1L).build();
        when(securityUtils.getCurrentHospitalId()).thenReturn(1L);
        when(transfusionRepository.findById(50L)).thenReturn(Optional.of(t));
        when(reactionRepository.save(any())).thenAnswer(i -> { AdverseReaction r = i.getArgument(0); r.setId(77L); return r; });

        ReactionResponse res = transfusionService.reportReaction(
                50L, new ReactionRequest(ReactionType.values()[0], ReactionSeverity.values()[0], "Fièvre"));
        assertEquals(77L, res.id());
        verify(eventPublisher).publishReactionReported(any());
    }

    private static StockUnitResponse unit(String code, BloodGroup group, String status, Long deliveredTo,
                                          LocalDate expiry, boolean expired) {
        return new StockUnitResponse(code, group, "RED_CELLS", status, expiry, expired, deliveredTo);
    }

    private BusinessException recordWithUnit(StockUnitResponse unit) {
        when(securityUtils.getCurrentHospitalId()).thenReturn(1L);
        when(patientRepository.findById(10L)).thenReturn(Optional.of(patientHospital1));
        when(transfusionRepository.existsByUnitCode(unit.code())).thenReturn(false);
        when(stockClient.getUnitByCode(unit.code())).thenReturn(unit);
        BusinessException ex = assertThrows(BusinessException.class, () ->
                transfusionService.recordTransfusion(new TransfusionRequest(10L, unit.code(), "Inf. Sarra", null)));
        verify(transfusionRepository, never()).save(any());
        verify(eventPublisher, never()).publishTransfusionRecorded(any());
        return ex;
    }

    @Test
    void recordTransfusionShouldRejectUnitDeliveredToOtherHospitalWith409() {
        BusinessException ex = recordWithUnit(unit("UNIT-4", BloodGroup.O_NEG, "DELIVERED", 2L, LocalDate.now().plusDays(5), false));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("UNIT_NOT_AVAILABLE_FOR_HOSPITAL", ex.getCode());
    }

    @Test
    void recordTransfusionShouldRejectUnitNotDeliveredWith409() {
        BusinessException ex = recordWithUnit(unit("UNIT-5", BloodGroup.O_NEG, "RESERVED", 1L, LocalDate.now().plusDays(5), false));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("UNIT_NOT_AVAILABLE_FOR_HOSPITAL", ex.getCode());
    }

    @Test
    void recordTransfusionShouldRejectUnitWithoutDeliveryHospitalWith409() {
        BusinessException ex = recordWithUnit(unit("UNIT-6", BloodGroup.O_NEG, "DELIVERED", null, LocalDate.now().plusDays(5), false));
        assertEquals("UNIT_NOT_AVAILABLE_FOR_HOSPITAL", ex.getCode());
    }

    @Test
    void recordTransfusionShouldRejectExpiredFlagWith409() {
        BusinessException ex = recordWithUnit(unit("UNIT-7", BloodGroup.O_NEG, "DELIVERED", 1L, LocalDate.now().plusDays(5), true));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("UNIT_EXPIRED", ex.getCode());
    }

    @Test
    void recordTransfusionShouldRejectPastExpiryDateWith409() {
        BusinessException ex = recordWithUnit(unit("UNIT-8", BloodGroup.O_NEG, "DELIVERED", 1L, LocalDate.now().minusDays(1), false));
        assertEquals("UNIT_EXPIRED", ex.getCode());
    }

    @Test
    void recordTransfusionShouldNotCallStockWhenUnitAlreadyTransfused() {
        when(securityUtils.getCurrentHospitalId()).thenReturn(1L);
        when(patientRepository.findById(10L)).thenReturn(Optional.of(patientHospital1));
        when(transfusionRepository.existsByUnitCode("UNIT-9")).thenReturn(true);
        BusinessException ex = assertThrows(BusinessException.class, () ->
                transfusionService.recordTransfusion(new TransfusionRequest(10L, "UNIT-9", "Inf. Sarra", null)));
        assertEquals("UNIT_ALREADY_TRANSFUSED", ex.getCode());
        verifyNoInteractions(stockClient);
    }
}
