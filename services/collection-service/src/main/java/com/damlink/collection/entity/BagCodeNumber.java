package com.damlink.collection.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Numéro de poche attribué : l'identifiant vient d'une séquence de la base, donc deux prélèvements
 * simultanés n'obtiennent jamais le même numéro. Départ à 1000 (voir BagCodeGenerator).
 */
@Entity
@Table(name = "bag_code_numbers")
@Getter
@NoArgsConstructor
public class BagCodeNumber {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "bagCodeSeq")
    @SequenceGenerator(name = "bagCodeSeq", sequenceName = "bag_code_seq", initialValue = 1000, allocationSize = 1)
    private Long id;
}
