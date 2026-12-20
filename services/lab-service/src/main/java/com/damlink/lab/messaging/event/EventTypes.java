package com.damlink.lab.messaging.event;

public final class EventTypes {

    public static final String DONATION_COLLECTED = "donation.collected";
    public static final String TRANSFUSION_REACTION_REPORTED = "transfusion.reaction.reported";
    public static final String BAG_QUALIFIED = "bag.qualified";
    public static final String BAG_REJECTED = "bag.rejected";

    private EventTypes() {
    }
}
