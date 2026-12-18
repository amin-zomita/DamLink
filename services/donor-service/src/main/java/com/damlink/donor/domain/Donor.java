package com.damlink.donor.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.DynamicUpdate;

import java.time.LocalDate;

// @DynamicUpdate : seules les colonnes modifiées sont écrites, deux mises à jour concurrentes ne s'écrasent pas
@Entity
@DynamicUpdate
@Table(name = "donors")
public class Donor {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // claim "sub" du jeton Keycloak ; vide pour les données de démo jusqu'au premier appel
    @Column(unique = true)
    private String keycloakUserId;

    // claim "preferred_username" du jeton Keycloak (donor1, donor2...)
    @Column(unique = true)
    private String keycloakUsername;

    @Column(nullable = false)
    private String fullName;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(nullable = false, unique = true)
    private String cin;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private BloodGroup bloodGroup;

    @Column(nullable = false)
    private String city;

    private Double latitude;
    private Double longitude;

    private LocalDate lastDonationDate;
    private LocalDate nextEligibleDate;

    @Enumerated(EnumType.STRING)
    // varchar et non l'enum natif de H2, qui refuserait une nouvelle valeur (voir db/donor-schema-updates.sql)
    @Column(nullable = false, columnDefinition = "varchar(20)")
    private DonorStatus status = DonorStatus.ELIGIBLE;

    // Dernier état d'éligibilité communiqué par événement (vide = jamais communiqué) ; non exposé par l'API
    private Boolean publishedEligible;
    private LocalDate publishedNextEligibleDate;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getKeycloakUserId() { return keycloakUserId; }
    public void setKeycloakUserId(String keycloakUserId) { this.keycloakUserId = keycloakUserId; }

    public String getKeycloakUsername() { return keycloakUsername; }
    public void setKeycloakUsername(String keycloakUsername) { this.keycloakUsername = keycloakUsername; }

    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getCin() { return cin; }
    public void setCin(String cin) { this.cin = cin; }

    public BloodGroup getBloodGroup() { return bloodGroup; }
    public void setBloodGroup(BloodGroup bloodGroup) { this.bloodGroup = bloodGroup; }

    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }

    public Double getLatitude() { return latitude; }
    public void setLatitude(Double latitude) { this.latitude = latitude; }

    public Double getLongitude() { return longitude; }
    public void setLongitude(Double longitude) { this.longitude = longitude; }

    public LocalDate getLastDonationDate() { return lastDonationDate; }
    public void setLastDonationDate(LocalDate lastDonationDate) { this.lastDonationDate = lastDonationDate; }

    public LocalDate getNextEligibleDate() { return nextEligibleDate; }
    public void setNextEligibleDate(LocalDate nextEligibleDate) { this.nextEligibleDate = nextEligibleDate; }

    public DonorStatus getStatus() { return status; }
    public void setStatus(DonorStatus status) { this.status = status; }

    public Boolean getPublishedEligible() { return publishedEligible; }
    public void setPublishedEligible(Boolean publishedEligible) { this.publishedEligible = publishedEligible; }

    public LocalDate getPublishedNextEligibleDate() { return publishedNextEligibleDate; }
    public void setPublishedNextEligibleDate(LocalDate publishedNextEligibleDate) {
        this.publishedNextEligibleDate = publishedNextEligibleDate;
    }
}