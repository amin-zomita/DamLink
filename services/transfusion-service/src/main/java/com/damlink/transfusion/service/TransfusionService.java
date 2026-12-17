package com.damlink.transfusion.service;

import com.damlink.transfusion.dto.*;
import com.damlink.transfusion.entity.AdverseReaction;
import com.damlink.transfusion.entity.Patient;
import com.damlink.transfusion.entity.Transfusion;
import com.damlink.transfusion.exception.BusinessException;
import com.damlink.transfusion.exception.ErrorCodes;
import com.damlink.transfusion.feign.StockClient;
import com.damlink.transfusion.feign.StockUnitResponse;
import com.damlink.transfusion.messaging.TransfusionEventPublisher;
import com.damlink.transfusion.repository.AdverseReactionRepository;
import com.damlink.transfusion.repository.HospitalRepository;
import com.damlink.transfusion.repository.PatientRepository;
import com.damlink.transfusion.repository.TransfusionRepository;
import com.damlink.transfusion.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

@Service
@RequiredArgsConstructor
public class TransfusionService {

    private final TransfusionRepository transfusionRepository;
    private final PatientRepository patientRepository;
    private final HospitalRepository hospitalRepository;
    private final AdverseReactionRepository reactionRepository;
    private final StockClient stockClient;
    private final TransfusionEventPublisher eventPublisher;
    private final SecurityUtils securityUtils;
    private final HospitalService hospitalService;

    @Transactional
    public TransfusionResponse recordTransfusion(TransfusionRequest request) {
        Long hospitalId = securityUtils.getCurrentHospitalId();

        Patient patient = patientRepository.findById(request.patientId())
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "PATIENT_NOT_FOUND", "Patient introuvable : " + request.patientId()));

        if (!patient.getHospitalId().equals(hospitalId)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, ErrorCodes.FORBIDDEN, "Ce patient n'appartient pas à votre établissement");
        }

        if (transfusionRepository.existsByUnitCode(request.unitCode())) {
            throw new BusinessException(HttpStatus.CONFLICT, "UNIT_ALREADY_TRANSFUSED", "Cette unité sanguine a déjà été transfusée");
        }

        // Appel distant (un seul circuit breaker, celui d'OpenFeign) : 404, 401/403 et panne
        // sont traduits par StockClientFallbackFactory.
        StockUnitResponse unit = stockClient.getUnitByCode(request.unitCode());

        if (!"DELIVERED".equalsIgnoreCase(unit.status()) || !hospitalId.equals(unit.deliveredToHospitalId())) {
            throw new BusinessException(HttpStatus.CONFLICT, "UNIT_NOT_AVAILABLE_FOR_HOSPITAL", "L'unité n'est pas livrée à votre hôpital");
        }
        if (unit.expired() || (unit.expiryDate() != null && unit.expiryDate().isBefore(LocalDate.now()))) {
            throw new BusinessException(HttpStatus.CONFLICT, "UNIT_EXPIRED", "Cette unité sanguine est périmée");
        }

        if (!patient.getBloodGroup().canReceiveFrom(unit.bloodGroup())) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "INCOMPATIBLE_BLOOD_GROUP",
                    "Incompatibilité sanguine : patient " + patient.getBloodGroup() + " ne peut pas recevoir " + unit.bloodGroup()
            );
        }

        Transfusion saved = transfusionRepository.save(Transfusion.builder()
                .patient(patient)
                .unitCode(request.unitCode())
                .hospitalId(hospitalId)
                .nurseName(request.nurseName())
                .notes(request.notes())
                .build());

        eventPublisher.publishTransfusionRecorded(saved);

        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<TransfusionResponse> getPatientTransfusions(Long patientId) {
        Long hospitalId = securityUtils.getCurrentHospitalId();
        Patient patient = patientRepository.findById(patientId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "PATIENT_NOT_FOUND", "Patient introuvable : " + patientId));

        if (!patient.getHospitalId().equals(hospitalId)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, ErrorCodes.FORBIDDEN, "Accès interdit au dossier d'un autre hôpital");
        }

        return transfusionRepository.findByPatientIdOrderByTransfusedAtDesc(patientId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public ReactionResponse reportReaction(Long transfusionId, ReactionRequest request) {
        Long hospitalId = securityUtils.getCurrentHospitalId();
        Transfusion transfusion = transfusionRepository.findById(transfusionId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "TRANSFUSION_NOT_FOUND", "Transfusion introuvable : " + transfusionId));

        if (!transfusion.getHospitalId().equals(hospitalId)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, ErrorCodes.FORBIDDEN, "Cette transfusion appartient à un autre hôpital");
        }

        AdverseReaction reaction = reactionRepository.save(AdverseReaction.builder()
                .transfusion(transfusion)
                .reactionType(request.reactionType())
                .severity(request.severity())
                .description(request.description())
                .build());

        eventPublisher.publishReactionReported(reaction);

        return toReactionResponse(reaction);
    }

    @Transactional(readOnly = true)
    public UnitTraceResponse traceUnit(String unitCode) {
        Transfusion transfusion = transfusionRepository.findByUnitCode(unitCode)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "UNIT_TRACE_NOT_FOUND", "Aucune transfusion enregistrée pour l'unité : " + unitCode));

        HospitalResponse hospitalResp = hospitalRepository.findById(transfusion.getHospitalId())
                .map(hospitalService::toResponse)
                .orElse(null);

        List<ReactionResponse> reactions = transfusion.getReactions().stream()
                .map(this::toReactionResponse)
                .toList();

        return new UnitTraceResponse(
                transfusion.getUnitCode(),
                transfusion.getId(),
                transfusion.getTransfusedAt(),
                transfusion.getNurseName(),
                transfusion.getNotes(),
                hospitalResp,
                transfusion.getPatient().getAnonymousCode(),
                transfusion.getPatient().getBloodGroup(),
                reactions
        );
    }

    private TransfusionResponse toResponse(Transfusion t) {
        List<ReactionResponse> reactions = t.getReactions() == null ? List.of() :
                t.getReactions().stream().map(this::toReactionResponse).toList();
        return new TransfusionResponse(
                t.getId(),
                t.getPatient().getId(),
                t.getPatient().getAnonymousCode(),
                t.getPatient().getBloodGroup(),
                t.getUnitCode(),
                t.getHospitalId(),
                t.getNurseName(),
                t.getNotes(),
                t.getTransfusedAt(),
                reactions
        );
    }

    private ReactionResponse toReactionResponse(AdverseReaction r) {
        return new ReactionResponse(
                r.getId(),
                r.getTransfusion().getId(),
                r.getReactionType(),
                r.getSeverity(),
                r.getDescription(),
                r.getReportedAt()
        );
    }
}