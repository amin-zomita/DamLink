package com.damlink.stock.job;

import com.damlink.stock.service.StockClock;
import com.damlink.stock.service.UnitService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Tâche de péremption (contrat §1.2), cron damlink.stock.expiry-check-cron (toutes les heures par
 * défaut). Active seulement si SchedulingConfig l'est. En cas d'échec (modification concurrente),
 * l'exécution suivante reprend les unités restantes.
 */
@Component
public class UnitExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(UnitExpiryJob.class);

    private final UnitService unitService;
    private final StockClock stockClock;

    public UnitExpiryJob(UnitService unitService, StockClock stockClock) {
        this.unitService = unitService;
        this.stockClock = stockClock;
    }

    @Scheduled(cron = "${damlink.stock.expiry-check-cron:0 0 * * * *}")
    public void run() {
        try {
            int expired = unitService.expireOutdatedUnits(stockClock.today());
            log.info("Tache de peremption : {} unite(s) passee(s) EXPIRED", expired);
        } catch (DataAccessException ex) {
            log.error("Tache de peremption interrompue, reprise a la prochaine execution : {}", ex.getMessage());
        }
    }
}
