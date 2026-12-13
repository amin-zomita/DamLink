package com.damlink.stock.messaging.event;

/** Types d'événements (= clés de routage) produits et consommés par stock-service (docs/contracts/events.md). */
public final class EventTypes {

    /** Nom Spring du producteur, champ "source" de l'enveloppe. */
    public static final String SOURCE = "stock-service";

    /** Produit : franchissement vers le bas du seuil critique (contrat §6). */
    public static final String STOCK_LEVEL_CRITICAL = "stock.level.critical";

    /** Consommé : poche qualifiée par MS3 (contrat §7). */
    public static final String BAG_QUALIFIED = "bag.qualified";

    /** Consommé : transfusion enregistrée par MS5 (contrat §7). */
    public static final String TRANSFUSION_RECORDED = "transfusion.recorded";

    private EventTypes() {
    }
}
