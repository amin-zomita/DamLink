package com.damlink.stock.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Implémentation S-1 du point d'extension : un WARN par franchissement (remplacée en S-2 par RabbitMQ). */
@Component
public class LoggingStockLevelNotifier implements StockLevelNotifier {

    private static final Logger log = LoggerFactory.getLogger(LoggingStockLevelNotifier.class);

    @Override
    public void onCriticalLevel(StockLevelCriticalInfo info) {
        log.warn("Stock critique : centre {} ({}) groupe {} : {} unites disponibles, seuil {} (detecte a {})",
                info.centerId(), info.centerName(), info.bloodGroup(), info.availableUnits(), info.threshold(),
                info.detectedAt());
    }
}
