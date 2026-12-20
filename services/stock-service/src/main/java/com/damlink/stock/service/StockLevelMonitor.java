package com.damlink.stock.service;

import com.damlink.stock.config.StockProperties;
import com.damlink.stock.domain.BloodGroup;
import com.damlink.stock.domain.StockLevelAlertState;
import com.damlink.stock.domain.StorageCenter;
import com.damlink.stock.repository.BloodUnitRepository;
import com.damlink.stock.repository.StockLevelAlertStateRepository;
import com.damlink.stock.repository.StorageCenterRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Surveillance du seuil critique par (centre, groupe), contrat §6.
 * <ul>
 *   <li>Niveau = unités AVAILABLE non périmées, tous types de produit confondus.</li>
 *   <li>Notification seulement au franchissement vers le bas (available &lt; threshold et
 *       belowThreshold = false) ; réarmement sans notification quand available &gt;= threshold.</li>
 *   <li>Au démarrage, l'état de chaque couple (centre actif, groupe) est recalculé sans notifier.</li>
 * </ul>
 * check() est appelé dans la transaction de chaque opération qui fait entrer ou sortir une unité
 * de AVAILABLE ; le flush automatique de JPA rend le comptage cohérent avec les changements en cours.
 */
@Service
public class StockLevelMonitor {

    private static final Logger log = LoggerFactory.getLogger(StockLevelMonitor.class);

    private final BloodUnitRepository unitRepository;
    private final StockLevelAlertStateRepository alertStateRepository;
    private final StorageCenterRepository centerRepository;
    private final StockLevelNotifier notifier;
    private final StockProperties properties;
    private final StockClock stockClock;

    public StockLevelMonitor(BloodUnitRepository unitRepository, StockLevelAlertStateRepository alertStateRepository,
                             StorageCenterRepository centerRepository, StockLevelNotifier notifier,
                             StockProperties properties, StockClock stockClock) {
        this.unitRepository = unitRepository;
        this.alertStateRepository = alertStateRepository;
        this.centerRepository = centerRepository;
        this.notifier = notifier;
        this.properties = properties;
        this.stockClock = stockClock;
    }

    /** Variante par identifiant (centre inconnu : rien à surveiller). */
    @Transactional
    public void check(Long centerId, BloodGroup bloodGroup) {
        centerRepository.findById(centerId).ifPresent(center -> check(center, bloodGroup));
    }

    /** Réévalue le niveau d'un groupe dans un centre ; notifie au franchissement vers le bas. */
    @Transactional
    public void check(StorageCenter center, BloodGroup bloodGroup) {
        int available = (int) unitRepository.countAvailable(center.getId(), bloodGroup, stockClock.today());
        int threshold = properties.thresholdFor(bloodGroup);
        StockLevelAlertState state = alertStateRepository.findByCenterIdAndBloodGroup(center.getId(), bloodGroup)
                .orElseGet(() -> new StockLevelAlertState(center.getId(), bloodGroup));

        if (available < threshold && !state.isBelowThreshold()) {
            Instant detectedAt = stockClock.now();
            state.setBelowThreshold(true);
            state.setLastNotifiedAt(detectedAt);
            alertStateRepository.save(state);
            notifier.onCriticalLevel(new StockLevelCriticalInfo(center.getId(), center.getName(),
                    center.getLatitude(), center.getLongitude(), bloodGroup, available, threshold, detectedAt));
        } else if (available >= threshold && state.isBelowThreshold()) {
            state.setBelowThreshold(false);
            alertStateRepository.save(state);
            log.info("Seuil rearme : centre {} groupe {} ({} >= {})", center.getId(), bloodGroup, available, threshold);
        } else if (state.getId() == null) {
            alertStateRepository.save(state);
        }
    }

    /** État initial au démarrage, sans notification (sinon chaque redémarrage relancerait les alertes). */
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void initialize() {
        int below = 0;
        int pairs = 0;
        for (StorageCenter center : centerRepository.findByActiveTrueOrderByIdAsc()) {
            for (BloodGroup bloodGroup : BloodGroup.values()) {
                int available = (int) unitRepository.countAvailable(center.getId(), bloodGroup, stockClock.today());
                boolean isBelow = available < properties.thresholdFor(bloodGroup);
                StockLevelAlertState state = alertStateRepository.findByCenterIdAndBloodGroup(center.getId(), bloodGroup)
                        .orElseGet(() -> new StockLevelAlertState(center.getId(), bloodGroup));
                state.setBelowThreshold(isBelow);
                alertStateRepository.save(state);
                pairs++;
                if (isBelow) {
                    below++;
                }
            }
        }
        log.info("Etat initial des seuils calcule : {} couples (centre, groupe), {} sous le seuil, aucune notification",
                pairs, below);
    }
}
