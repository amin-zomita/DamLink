package com.damlink.stock.service;

/**
 * Point d'extension appelé par StockLevelMonitor, dans la transaction, quand un groupe passe sous
 * son seuil critique. Implémentation : messaging/EventStockLevelNotifier, qui publie
 * stock.level.critical via EventPublisher (envoi après commit).
 */
public interface StockLevelNotifier {

    void onCriticalLevel(StockLevelCriticalInfo info);
}
