package com.damlink.collection.support;

import com.damlink.collection.entity.Appointment;
import com.damlink.collection.entity.CollectionSite;
import com.damlink.collection.entity.Slot;
import com.damlink.collection.enums.AppointmentStatus;
import com.damlink.collection.repository.AppointmentRepository;
import com.damlink.collection.repository.CollectionSiteRepository;
import com.damlink.collection.repository.SlotRepository;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

/**
 * Outils des tests de sécurité : jetons simulés (rôle de realm, sub, preferred_username)
 * et données minimales créées directement en base. Classe ordinaire (pas un composant Spring)
 * pour ne pas modifier le contexte partagé.
 */
public final class SecurityTestSupport {

    private SecurityTestSupport() {
    }

    /** Jeton d'un utilisateur ayant un seul rôle de realm, avec un sub aléatoire. */
    public static RequestPostProcessor as(String role) {
        return as(role, UUID.randomUUID().toString());
    }

    /** Jeton d'un utilisateur ayant un seul rôle de realm et le sub donné. */
    public static RequestPostProcessor as(String role, String subject) {
        return jwt()
                .jwt(j -> j.subject(subject).claim("preferred_username", role.toLowerCase() + "-test"))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    /** Crée un site et un créneau du lendemain, de capacité donnée. */
    public static Slot newSlot(CollectionSiteRepository sites, SlotRepository slots, int capacity) {
        CollectionSite site = sites.save(CollectionSite.builder()
                .name("Site sécurité").address("1 rue Test").city("Tunis").build());
        return slots.save(Slot.builder()
                .site(site)
                .slotDate(LocalDate.now().plusDays(1))
                .startTime(LocalTime.of(9, 0))
                .endTime(LocalTime.of(10, 0))
                .capacity(capacity)
                .build());
    }

    /** Crée un rendez-vous appartenant au sub donné. */
    public static Appointment newAppointment(AppointmentRepository appointments, Slot slot,
                                             String donorSubject, AppointmentStatus status) {
        return appointments.save(Appointment.builder()
                .donorId(1L)
                .donorSubject(donorSubject)
                .slot(slot)
                .status(status)
                .build());
    }
}
