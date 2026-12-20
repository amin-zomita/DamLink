package com.damlink.lab.domain;

/** Catégorie du motif d'un rejet (contrat lab-service), transmise à MS1 dans bag.rejected. */
public enum RejectionCategory {
    /** Motif lié au donneur (test positif, hémoglobine...) : MS1 l'ajourne. */
    MEDICAL,
    /** Poche abîmée ou problème technique : aucun effet sur le donneur. */
    TECHNICAL
}
