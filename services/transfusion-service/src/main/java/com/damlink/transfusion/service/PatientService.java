package com.damlink.transfusion.service;

import com.damlink.transfusion.dto.PatientRequest;
import com.damlink.transfusion.dto.PatientResponse;
import com.damlink.transfusion.entity.Patient;
import com.damlink.transfusion.exception.BusinessException;
import com.damlink.transfusion.repository.PatientRepository;
import com.damlink.transfusion.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PatientService {

    private final PatientRepository patientRepository;
    private final SecurityUtils securityUtils;

    @Transactional
    public PatientResponse createPatient(PatientRequest request) {
        Long hospitalId = securityUtils.getCurrentHospitalId();
        if (patientRepository.existsByAnonymousCode(request.anonymousCode())) {
            throw new BusinessException(HttpStatus.CONFLICT, "PATIENT_CODE_EXISTS", "Un patient avec ce code anonyme existe déjà");
        }
        Patient saved = patientRepository.save(Patient.builder()
                .anonymousCode(request.anonymousCode())
                .bloodGroup(request.bloodGroup())
                .birthYear(request.birthYear())
                .hospitalId(hospitalId)
                .build());
        return new PatientResponse(saved.getId(), saved.getAnonymousCode(), saved.getBloodGroup(), saved.getBirthYear(), saved.getHospitalId(), saved.getCreatedAt());
    }
}