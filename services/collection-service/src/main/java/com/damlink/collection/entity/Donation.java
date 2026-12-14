package com.damlink.collection.entity;

import com.damlink.collection.enums.BloodGroup;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Entity
@Table(name = "donations")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Donation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** DL-AAAA-NNNNNN, généré par BagCodeGenerator. 20 caractères au plus, comme dans MS4. */
    @Column(nullable = false, unique = true, length = 20)
    private String bagCode;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "appointment_id", nullable = false, unique = true)
    private Appointment appointment;

    @Column(nullable = false)
    private Long donorId;

    @Column(nullable = false)
    private Long siteId;

    private Long campaignId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private BloodGroup bloodGroup;

    @Column(nullable = false)
    private Integer volumeMl;

    @Column(nullable = false)
    private Instant collectedAt;

    @PrePersist
    protected void onCreate() {
        if (this.collectedAt == null) {
            this.collectedAt = Instant.now();
        }
    }
}