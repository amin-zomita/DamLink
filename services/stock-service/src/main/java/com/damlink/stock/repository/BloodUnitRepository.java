package com.damlink.stock.repository;

import com.damlink.stock.domain.BloodGroup;
import com.damlink.stock.domain.BloodUnit;
import com.damlink.stock.domain.ProductType;
import com.damlink.stock.domain.UnitStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Requêtes des unités. « Disponible » = AVAILABLE et non périmée (expiryDate &gt;= aujourd'hui,
 * date passée par l'appelant, voir StockClock) : même définition pour la réservation FEFO,
 * le contrôle de création, le niveau de stock et /units/summary (contrat §3 et §6).
 */
public interface BloodUnitRepository extends JpaRepository<BloodUnit, Long> {

    @Query("select u from BloodUnit u join fetch u.center where u.code = :code")
    Optional<BloodUnit> findByCode(@Param("code") String code);

    boolean existsByCode(String code);

    /**
     * Candidats FEFO : AVAILABLE, même centre, groupe et type, non périmés, triés par péremption
     * croissante puis id croissant ; le Pageable limite au nombre demandé.
     */
    @Query("""
            select u from BloodUnit u
            where u.status = :status and u.center.id = :centerId and u.bloodGroup = :bloodGroup
              and u.productType = :productType and u.expiryDate >= :today
            order by u.expiryDate asc, u.id asc""")
    List<BloodUnit> findFefo(@Param("status") UnitStatus status, @Param("centerId") Long centerId,
                             @Param("bloodGroup") BloodGroup bloodGroup, @Param("productType") ProductType productType,
                             @Param("today") LocalDate today, Pageable pageable);

    default List<BloodUnit> findFefoCandidates(Long centerId, BloodGroup bloodGroup, ProductType productType,
                                               LocalDate today, int limit) {
        return findFefo(UnitStatus.AVAILABLE, centerId, bloodGroup, productType, today, PageRequest.of(0, limit));
    }

    @Query("""
            select count(u) from BloodUnit u
            where u.status = :status and u.center.id = :centerId and u.bloodGroup = :bloodGroup
              and u.expiryDate >= :today""")
    long countByStatus(@Param("status") UnitStatus status, @Param("centerId") Long centerId,
                       @Param("bloodGroup") BloodGroup bloodGroup, @Param("today") LocalDate today);

    /** Niveau de stock : tous types de produit confondus (contrat §6, décision Q1). */
    default long countAvailable(Long centerId, BloodGroup bloodGroup, LocalDate today) {
        return countByStatus(UnitStatus.AVAILABLE, centerId, bloodGroup, today);
    }

    @Query("""
            select count(u) from BloodUnit u
            where u.status = :status and u.center.id = :centerId and u.bloodGroup = :bloodGroup
              and u.productType = :productType and u.expiryDate >= :today""")
    long countByStatusAndProduct(@Param("status") UnitStatus status, @Param("centerId") Long centerId,
                                 @Param("bloodGroup") BloodGroup bloodGroup, @Param("productType") ProductType productType,
                                 @Param("today") LocalDate today);

    /** Contrôle de stock à la création d'une commande (même type de produit). */
    default long countAvailableForProduct(Long centerId, BloodGroup bloodGroup, ProductType productType, LocalDate today) {
        return countByStatusAndProduct(UnitStatus.AVAILABLE, centerId, bloodGroup, productType, today);
    }

    @Query("""
            select new com.damlink.stock.repository.StockCount(u.center.id, u.bloodGroup, count(u))
            from BloodUnit u
            where u.status = :status and u.expiryDate >= :today
            group by u.center.id, u.bloodGroup""")
    List<StockCount> countByCenterAndGroup(@Param("status") UnitStatus status, @Param("today") LocalDate today);

    /** Agrégat de /units/summary : unités disponibles par centre et par groupe. */
    default List<StockCount> countAvailableByCenterAndGroup(LocalDate today) {
        return countByCenterAndGroup(UnitStatus.AVAILABLE, today);
    }

    /** Recherche filtrée paginée (filtres nuls ignorés) ; tri fourni par le Pageable. */
    @Query(value = """
            select u from BloodUnit u join fetch u.center c
            where (:bloodGroup is null or u.bloodGroup = :bloodGroup)
              and (:status is null or u.status = :status)
              and (:productType is null or u.productType = :productType)
              and (:centerId is null or c.id = :centerId)""",
            countQuery = """
            select count(u) from BloodUnit u
            where (:bloodGroup is null or u.bloodGroup = :bloodGroup)
              and (:status is null or u.status = :status)
              and (:productType is null or u.productType = :productType)
              and (:centerId is null or u.center.id = :centerId)""")
    Page<BloodUnit> search(@Param("bloodGroup") BloodGroup bloodGroup, @Param("status") UnitStatus status,
                           @Param("productType") ProductType productType, @Param("centerId") Long centerId,
                           Pageable pageable);

    /** Unités périmées encore AVAILABLE ou RESERVED (tâche de péremption). */
    @Query("select u from BloodUnit u join fetch u.center where u.status in :statuses and u.expiryDate < :today order by u.id")
    List<BloodUnit> findOutdated(@Param("statuses") Collection<UnitStatus> statuses, @Param("today") LocalDate today);
}
