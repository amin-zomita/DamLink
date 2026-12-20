package com.damlink.donor.support;

import com.damlink.donor.domain.BloodGroup;
import com.damlink.donor.domain.Donor;
import com.damlink.donor.messaging.event.DonorSnapshotPayload;
import com.damlink.donor.messaging.event.EventEnvelope;
import com.damlink.donor.repository.DeferralRepository;
import com.damlink.donor.repository.DonorRepository;
import com.damlink.donor.repository.ProcessedEventRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** Outils communs des tests d'intégration : base vidée avant chaque test, événements publiés. */
public abstract class DonorTestSupport {

    protected static final String SUB = "3f1c2b9e-7a4d-4e8b-9c1a-2b3c4d5e6f70";

    @Autowired
    protected DonorRepository donorRepository;
    @Autowired
    protected DeferralRepository deferralRepository;
    @Autowired
    protected ProcessedEventRepository processedEventRepository;
    @Autowired
    protected RabbitTemplate rabbitTemplate;

    @BeforeEach
    void cleanDatabase() {
        deferralRepository.deleteAll();
        donorRepository.deleteAll();
        processedEventRepository.deleteAll();
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    /** Donneur éligible, état déjà communiqué (comme après une inscription). */
    protected static Donor newDonor(String username) {
        Donor donor = new Donor();
        donor.setKeycloakUsername(username);
        donor.setFullName("Donneur " + username);
        donor.setEmail(username + "@damlink.test");
        donor.setCin("CIN-" + username);
        donor.setBloodGroup(BloodGroup.O_NEG);
        donor.setCity("Tunis");
        donor.setLatitude(36.8335);
        donor.setLongitude(10.1815);
        donor.setPublishedEligible(true);
        return donor;
    }

    protected Donor reload(Donor donor) {
        return donorRepository.findById(donor.getId()).orElseThrow();
    }

    protected static void loginAs(String role, String username) {
        Jwt jwt = Jwt.withTokenValue("test").header("alg", "none").subject(SUB)
                .claim("preferred_username", username).build();
        SecurityContextHolder.getContext().setAuthentication(
                new JwtAuthenticationToken(jwt, AuthorityUtils.createAuthorityList("ROLE_" + role)));
    }

    /** Seul événement envoyé à RabbitMQ, avec la clé de routage attendue. */
    protected EventEnvelope<?> onlyPublished(String type) {
        ArgumentCaptor<String> routingKey = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        verify(rabbitTemplate, atLeast(0)).convertAndSend(eq("damlink.events"), routingKey.capture(), event.capture());
        assertThat(routingKey.getAllValues()).isEqualTo(List.of(type));
        EventEnvelope<?> envelope = (EventEnvelope<?>) event.getValue();
        assertThat(envelope.type()).isEqualTo(type);
        return envelope;
    }

    protected DonorSnapshotPayload onlySnapshot(String type) {
        return (DonorSnapshotPayload) onlyPublished(type).payload();
    }

    protected void nothingPublished() {
        verify(rabbitTemplate, never()).convertAndSend(anyString(), anyString(), any(Object.class));
    }
}
