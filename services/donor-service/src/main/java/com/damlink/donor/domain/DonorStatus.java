package com.damlink.donor.domain;

public enum DonorStatus {
    ELIGIBLE, NOT_ELIGIBLE, DEFERRED,
    /** Donneur désactivé : historique conservé, plus aucun rendez-vous (contrat §2.3). */
    INACTIVE
}