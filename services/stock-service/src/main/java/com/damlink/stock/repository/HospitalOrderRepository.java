package com.damlink.stock.repository;

import com.damlink.stock.domain.BloodGroup;
import com.damlink.stock.domain.HospitalOrder;
import com.damlink.stock.domain.OrderStatus;
import com.damlink.stock.domain.Urgency;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface HospitalOrderRepository extends JpaRepository<HospitalOrder, Long> {

    /** Commandes filtrées et paginées (filtres nuls ignorés) ; tri fourni par le Pageable. */
    @Query("""
            select o from HospitalOrder o
            where (:status is null or o.status = :status)
              and (:hospitalId is null or o.hospitalId = :hospitalId)
              and (:bloodGroup is null or o.bloodGroup = :bloodGroup)
              and (:urgency is null or o.urgency = :urgency)""")
    Page<HospitalOrder> search(@Param("status") OrderStatus status, @Param("hospitalId") Long hospitalId,
                               @Param("bloodGroup") BloodGroup bloodGroup, @Param("urgency") Urgency urgency,
                               Pageable pageable);
}
