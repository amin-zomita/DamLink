package com.damlink.stock.service;

import com.damlink.stock.client.TransfusionClient;
import com.damlink.stock.client.dto.HospitalDto;
import com.damlink.stock.config.StockProperties;
import com.damlink.stock.exception.BusinessRuleException;
import com.damlink.stock.exception.RemoteServiceUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Vérification de l'hôpital du claim auprès de MS5 avant la création d'une commande (contrat §8).
 * Appelée HORS transaction par OrderService.create : aucune connexion MySQL n'est tenue pendant
 * l'appel réseau. Interrupteur damlink.stock.hospital-verification.enabled :
 * <ul>
 *   <li>false : commande acceptée sans appel distant, WARN journalisé ;</li>
 *   <li>true : appel TransfusionClient.getHospital(hospitalId) avec le jeton relayé ;
 *       active=false donne 409 HOSPITAL_INACTIVE. Les erreurs du repli sont propagées telles
 *       quelles : 409 HOSPITAL_NOT_FOUND (404 de MS5), 401/403 REMOTE_ACCESS_DENIED,
 *       503 REMOTE_UNAVAILABLE (panne, timeout, circuit ouvert).</li>
 * </ul>
 */
@Component
public class HospitalVerifier {

    /** Code du contrat §5 (409) : MS5 répond active=false. */
    public static final String HOSPITAL_INACTIVE = "HOSPITAL_INACTIVE";

    private static final Logger log = LoggerFactory.getLogger(HospitalVerifier.class);

    private final StockProperties properties;
    private final TransfusionClient transfusionClient;

    public HospitalVerifier(StockProperties properties, TransfusionClient transfusionClient) {
        this.properties = properties;
        this.transfusionClient = transfusionClient;
    }

    public void verify(Long hospitalId) {
        if (!properties.getHospitalVerification().isEnabled()) {
            log.warn("Verification de l'hopital {} desactivee (damlink.stock.hospital-verification.enabled=false) : "
                    + "commande acceptee sans appel a transfusion-service", hospitalId);
            return;
        }
        HospitalDto hospital = transfusionClient.getHospital(hospitalId);
        if (hospital == null) {
            // Corps vide en 200 : réponse inexploitable, traitée comme une panne (jamais une 500)
            throw new RemoteServiceUnavailableException(
                    "Réponse vide de transfusion-service : vérification de l'hôpital impossible, commande refusée");
        }
        if (!hospital.active()) {
            throw new BusinessRuleException(HOSPITAL_INACTIVE, "L'hôpital " + hospitalId + " est inactif");
        }
        log.debug("Hopital {} verifie aupres de transfusion-service", hospitalId);
    }
}
