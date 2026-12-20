package com.damlink.collection.repository;

import com.damlink.collection.entity.Slot;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface SlotRepository extends JpaRepository<Slot, Long> {

    List<Slot> findBySiteIdAndSlotDateOrderByStartTimeAsc(Long siteId, LocalDate slotDate);
}