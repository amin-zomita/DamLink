package com.damlink.stock.service;

import com.damlink.stock.config.StockProperties;
import com.damlink.stock.exception.RemoteServiceUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Vérification de l'hôpital du claim auprès de MS5 avant la création d'une commande (contrat §8),
 * appelée HORS transaction. Interrupteur damlink.stock.hospital-verification.enabled :
 * <ul>
 *   <li>false (défaut tant que MS5 n'existe pas) : commande acceptée, WARN journalisé ;</li>
 *   <li>true : le client Feign transfusion-service sera branché à l'intégration avec MS5 ; d'ici là,
 *       la commande est refusée (503 REMOTE_UNAVAILABLE) plutôt qu'acceptée sans vérification.</li>
 * </ul>
 */
@Component
public class HospitalVerifier {

    private static final Logger log = LoggerFactory.getLogger(HospitalVerifier.class);

    private final StockProperties properties;

    public HospitalVerifier(StockProperties properties) {
        this.properties = properties;
    }

    public void verify(Long hospitalId) {
        if (!properties.getHospitalVerification().isEnabled()) {
            log.warn("Verification de l'hopital {} desactivee (damlink.stock.hospital-verification.enabled=false) : "
                    + "commande acceptee sans appel a transfusion-service", hospitalId);
            return;
        }
        throw new RemoteServiceUnavailableException(
                "Vérification de l'hôpital indisponible : client transfusion-service non encore branché, commande refusée");
    }
}
