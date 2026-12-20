package com.damlink.transfusion.entity;

import com.damlink.transfusion.enums.ReactionSeverity;
import com.damlink.transfusion.enums.ReactionType;
import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity
@Table(name = "adverse_reactions")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class AdverseReaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "transfusion_id", nullable = false)
    private Transfusion transfusion;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ReactionType reactionType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ReactionSeverity severity;

    @Column(nullable = false, length = 1000)
    private String description;

    @Column(nullable = false, updatable = false)
    private Instant reportedAt;

    @PrePersist
    void onCreate() {
        this.reportedAt = Instant.now();
    }
}