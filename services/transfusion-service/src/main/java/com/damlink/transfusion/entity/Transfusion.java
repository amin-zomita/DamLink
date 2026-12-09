package com.damlink.transfusion.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "transfusions")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Transfusion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id", nullable = false)
    private Patient patient;

    @Column(nullable = false, unique = true)
    private String unitCode;

    @Column(nullable = false)
    private Long hospitalId;

    @Column(nullable = false)
    private String nurseName;

    private String notes;

    @Column(nullable = false, updatable = false)
    private Instant transfusedAt;

    @OneToMany(mappedBy = "transfusion", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<AdverseReaction> reactions = new ArrayList<>();

    @PrePersist
    void onCreate() {
        this.transfusedAt = Instant.now();
    }
}