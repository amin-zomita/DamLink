package com.damlink.geo.repository;

import com.damlink.geo.domain.AlertRecipient;
import com.damlink.geo.domain.AlertStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface AlertRecipientRepository extends JpaRepository<AlertRecipient, Long> {

    /**
     * /geo/alerts/me : les lignes destinataire du donneur (keycloakUsername = preferred_username)
     * sur des alertes au statut donné, alerte chargée avec (distance propre au donneur + données
     * de l'alerte), plus récente d'abord.
     */
    @Query("""
            SELECT r FROM AlertRecipient r JOIN FETCH r.alert a
            WHERE r.keycloakUsername = :username AND a.status = :status
            ORDER BY a.createdAt DESC, a.id DESC
            """)
    List<AlertRecipient> findByUsernameAndAlertStatus(@Param("username") String username,
                                                      @Param("status") AlertStatus status);
}
