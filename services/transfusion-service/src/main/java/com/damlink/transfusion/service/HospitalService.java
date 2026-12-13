package com.damlink.transfusion.service;

import com.damlink.transfusion.dto.HospitalRequest;
import com.damlink.transfusion.dto.HospitalResponse;
import com.damlink.transfusion.entity.Hospital;
import com.damlink.transfusion.exception.BusinessException;
import com.damlink.transfusion.repository.HospitalRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class HospitalService {

    private final HospitalRepository hospitalRepository;

    @Transactional
    public HospitalResponse createHospital(HospitalRequest request) {
        if (hospitalRepository.existsByNameIgnoreCase(request.name())) {
            throw new BusinessException(HttpStatus.CONFLICT, "HOSPITAL_ALREADY_EXISTS", "Un hôpital portant ce nom existe déjà");
        }
        Hospital saved = hospitalRepository.save(Hospital.builder()
                .name(request.name())
                .city(request.city())
                .address(request.address())
                .phone(request.phone())
                .build());
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public HospitalResponse getHospitalById(Long id) {
        Hospital hospital = hospitalRepository.findById(id)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "HOSPITAL_NOT_FOUND", "Hôpital introuvable : " + id));
        return toResponse(hospital);
    }

    public HospitalResponse toResponse(Hospital h) {
        return new HospitalResponse(h.getId(), h.getName(), h.getCity(), h.getAddress(), h.getPhone(), h.getCreatedAt());
    }
}