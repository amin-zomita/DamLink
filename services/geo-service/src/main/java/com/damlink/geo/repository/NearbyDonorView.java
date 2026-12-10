package com.damlink.geo.repository;

import java.time.LocalDate;

/** Projection d'une ligne de DonorLocationRepository.findNearby (alias SQL entre guillemets). */
public interface NearbyDonorView {

    Long getDonorId();

    String getKeycloakUsername();

    /** Nom de l'enum BloodGroup, tel que stocké (EnumType.STRING). */
    String getBloodGroup();

    LocalDate getNextEligibleDate();

    /** Distance au point de recherche en km, non arrondie (arrondi à 0,01 dans le service). */
    Double getDistanceKm();
}
