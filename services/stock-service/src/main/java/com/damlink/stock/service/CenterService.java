package com.damlink.stock.service;

import com.damlink.stock.dto.CenterResponse;
import com.damlink.stock.mapper.CenterMapper;
import com.damlink.stock.repository.StorageCenterRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Centres de stockage (quelques lignes : pas de pagination). */
@Service
public class CenterService {

    private final StorageCenterRepository centerRepository;

    public CenterService(StorageCenterRepository centerRepository) {
        this.centerRepository = centerRepository;
    }

    @Transactional(readOnly = true)
    public List<CenterResponse> findAll() {
        return centerRepository.findAllByOrderByIdAsc().stream().map(CenterMapper::toResponse).toList();
    }
}
