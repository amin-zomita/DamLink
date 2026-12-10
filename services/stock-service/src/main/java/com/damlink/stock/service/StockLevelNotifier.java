package com.damlink.stock.service;

/**
 * Point d'extension appelé par StockLevelMonitor, dans la transaction, quand un groupe passe sous
 * son seuil critique. S-1 : LoggingStockLevelNotifier (WARN). S-2 : publication de
 * stock.level.critical via EventPublisher (envoi après commit).
 */
public interface StockLevelNotifier {

    void onCriticalLevel(StockLevelCriticalInfo info);
}
