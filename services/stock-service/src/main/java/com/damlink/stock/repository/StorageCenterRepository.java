package com.damlink.stock.repository;

import com.damlink.stock.domain.StorageCenter;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StorageCenterRepository extends JpaRepository<StorageCenter, Long> {

    List<StorageCenter> findAllByOrderByIdAsc();

    List<StorageCenter> findByActiveTrueOrderByIdAsc();
}
