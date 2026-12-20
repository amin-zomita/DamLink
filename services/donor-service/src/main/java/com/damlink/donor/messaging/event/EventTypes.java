package com.damlink.donor.messaging.event;

/** Types d'événements (= clés de routage) produits et consommés par donor-service (docs/contracts/events.md). */
public final class EventTypes {

    /** Nom Spring du producteur, champ "source" de l'enveloppe. */
    public static final String SOURCE = "donor-service";

    /** Produits (contrat §4.1) : consommés par MS7. */
    public static final String DONOR_REGISTERED = "donor.registered";
    public static final String DONOR_UPDATED = "donor.updated";
    public static final String DONOR_ELIGIBILITY_CHANGED = "donor.eligibility.changed";

    /** Consommé : don prélevé par MS2 (contrat §4.2). */
    public static final String DONATION_COLLECTED = "donation.collected";

    /** Consommé : poche rejetée par MS3 (contrat §4.2). */
    public static final String BAG_REJECTED = "bag.rejected";

    private EventTypes() {
    }
}
