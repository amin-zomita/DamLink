package com.damlink.transfusion.service;

import com.damlink.transfusion.dto.ReactionRequest;
import com.damlink.transfusion.dto.ReactionResponse;
import com.damlink.transfusion.dto.StockUnitResponse;
import com.damlink.transfusion.dto.TransfusionRequest;
import com.damlink.transfusion.dto.TransfusionResponse;
import com.damlink.transfusion.entity.AdverseReaction;
import com.damlink.transfusion.entity.Patient;
import com.damlink.transfusion.entity.Transfusion;
import com.damlink.transfusion.enums.BloodGroup;
import com.damlink.transfusion.enums.ReactionSeverity;
import com.damlink.transfusion.enums.ReactionType;
import com.damlink.transfusion.exception.BusinessException;
import com.damlink.transfusion.feign.StockClientGateway;
import com.damlink.transfusion.messaging.TransfusionEventPublisher;
import com.damlink.transfusion.repository.AdverseReactionRepository;
import com.damlink.transfusion.repository.HospitalRepository;
import com.damlink.transfusion.repository.PatientRepository;
import com.damlink.transfusion.repository.TransfusionRepository;
import com.damlink.transfusion.security.SecurityUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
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
    @Mock private StockClientGateway stockClientGateway;
    @Mock private TransfusionEventPublisher eventPublisher;
    @Mock private SecurityUtils securityUtils;
    @Mock private HospitalService hospitalService;

    @InjectMocks
    private TransfusionService transfusionService;

    private Patient patientHospital1;

    @BeforeEach
    void setUp() {
        patientHospital1 = Patient.builder()
                .id(10L)
                .anonymousCode("PAT-TN-001")
                .bloodGroup(BloodGroup.A_POSITIVE)
                .birthYear(1990)
                .hospitalId(1L)
                .build();
    }

    @Test
    void recordTransfusionShouldSucceedAndPublishEvent() {
        when(securityUtils.getCurrentHospitalId()).thenReturn(1L);
        when(patientRepository.findById(10L)).thenReturn(Optional.of(patientHospital1));
        when(transfusionRepository.existsByUnitCode("UNIT-2026-001")).thenReturn(false);
        when(stockClientGateway.fetchUnitOrThrow("UNIT-2026-001")).thenReturn(
                new StockUnitResponse("UNIT-2026-001", BloodGroup.O_NEGATIVE, "DELIVERED", 1L, LocalDate.now().plusDays(15))
        );
        when(transfusionRepository.save(any(Transfusion.class))).thenAnswer(inv -> {
            Transfusion t = inv.getArgument(0);
            t.setId(50L);
            return t;
        });

        TransfusionResponse response = transfusionService.recordTransfusion(
                new TransfusionRequest(10L, "UNIT-2026-001", "Inf. Sarra", "RAS")
        );

        assertEquals(50L, response.id());
        assertEquals("UNIT-2026-001", response.unitCode());
        verify(eventPublisher, times(1)).publishTransfusionRecorded(any(Transfusion.class));
    }

    @Test
    void recordTransfusionShouldRejectIncompatibleBloodGroupWith409() {
        when(securityUtils.getCurrentHospitalId()).thenReturn(1L);
        when(patientRepository.findById(10L)).thenReturn(Optional.of(patientHospital1));
        when(transfusionRepository.existsByUnitCode("UNIT-2026-002")).thenReturn(false);
        when(stockClientGateway.fetchUnitOrThrow("UNIT-2026-002")).thenReturn(
                new StockUnitResponse("UNIT-2026-002", BloodGroup.B_POSITIVE, "DELIVERED", 1L, LocalDate.now().plusDays(10))
        );

        BusinessException ex = assertThrows(BusinessException.class, () ->
                transfusionService.recordTransfusion(new TransfusionRequest(10L, "UNIT-2026-002", "Inf. Sarra", null))
        );

        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("INCOMPATIBLE_BLOOD_GROUP", ex.getCode());
        verify(transfusionRepository, never()).save(any());
        verify(eventPublisher, never()).publishTransfusionRecorded(any());
    }

    @Test
    void recordTransfusionShouldRejectPatientFromAnotherHospitalWith403() {
        when(securityUtils.getCurrentHospitalId()).thenReturn(2L);
        when(patientRepository.findById(10L)).thenReturn(Optional.of(patientHospital1));

        BusinessException ex = assertThrows(BusinessException.class, () ->
                transfusionService.recordTransfusion(new TransfusionRequest(10L, "UNIT-2026-003", "Inf. Ali", null))
        );

        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
        assertEquals("PATIENT_OTHER_HOSPITAL", ex.getCode());
    }

    @Test
    void recordTransfusionShouldRejectAlreadyTransfusedUnitWith409() {
        when(securityUtils.getCurrentHospitalId()).thenReturn(1L);
        when(patientRepository.findById(10L)).thenReturn(Optional.of(patientHospital1));
        when(transfusionRepository.existsByUnitCode("UNIT-USED")).thenReturn(true);

        BusinessException ex = assertThrows(BusinessException.class, () ->
                transfusionService.recordTransfusion(new TransfusionRequest(10L, "UNIT-USED", "Inf. Sarra", null))
        );

        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("UNIT_ALREADY_TRANSFUSED", ex.getCode());
    }

    @Test
    void reportReactionShouldSucceedAndPublishEvent() {
        ReactionType type = ReactionType.values()[0];
        ReactionSeverity severity = ReactionSeverity.values()[0];

        Transfusion transfusion = Transfusion.builder()
                .id(50L)
                .unitCode("UNIT-2026-001")
                .hospitalId(1L)
                .build();

        when(securityUtils.getCurrentHospitalId()).thenReturn(1L);
        when(transfusionRepository.findById(50L)).thenReturn(Optional.of(transfusion));
        when(reactionRepository.save(any(AdverseReaction.class))).thenAnswer(inv -> {
            AdverseReaction r = inv.getArgument(0);
            r.setId(77L);
            return r;
        });

        ReactionResponse response = transfusionService.reportReaction(
                50L, new ReactionRequest(type, severity, "Fièvre légère 38.2°C")
        );

        assertEquals(77L, response.id());
        assertEquals(type, response.reactionType());
        verify(eventPublisher, times(1)).publishReactionReported(any(AdverseReaction.class));
    }
}