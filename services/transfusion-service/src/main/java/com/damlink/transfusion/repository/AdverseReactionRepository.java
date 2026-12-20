package com.damlink.transfusion.repository;

import com.damlink.transfusion.entity.AdverseReaction;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface AdverseReactionRepository extends JpaRepository<AdverseReaction, Long> {
    List<AdverseReaction> findByTransfusionIdOrderByReportedAtDesc(Long transfusionId);
}