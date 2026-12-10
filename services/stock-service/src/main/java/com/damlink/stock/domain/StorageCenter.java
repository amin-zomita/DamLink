package com.damlink.stock.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Centre de stockage (contrat §2). Un centre inactif n'accepte ni commande ni entrée. */
@Entity
@Table(name = "storage_center", uniqueConstraints = @UniqueConstraint(name = "uk_storage_center_code", columnNames = "code"))
@Getter
@Setter
@NoArgsConstructor
public class StorageCenter {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 30)
    private String code;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, length = 100)
    private String city;

    /** Obligatoires : publiées dans stock.level.critical. */
    @Column(nullable = false)
    private double latitude;

    @Column(nullable = false)
    private double longitude;

    @Column(nullable = false)
    private boolean active = true;
}
