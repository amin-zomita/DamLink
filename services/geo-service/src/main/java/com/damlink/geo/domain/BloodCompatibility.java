package com.damlink.geo.domain;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import static com.damlink.geo.domain.BloodGroup.AB_NEG;
import static com.damlink.geo.domain.BloodGroup.AB_POS;
import static com.damlink.geo.domain.BloodGroup.A_NEG;
import static com.damlink.geo.domain.BloodGroup.A_POS;
import static com.damlink.geo.domain.BloodGroup.B_NEG;
import static com.damlink.geo.domain.BloodGroup.B_POS;
import static com.damlink.geo.domain.BloodGroup.O_NEG;
import static com.damlink.geo.domain.BloodGroup.O_POS;

/**
 * Compatibilité globules rouges (contrat §2.1) : groupe recherché → groupes donneurs acceptés.
 * Règle médicale stable, codée en dur ; la compatibilité plasma (inversée) est hors v1.
 */
public final class BloodCompatibility {

    private static final Map<BloodGroup, Set<BloodGroup>> DONORS_FOR = new EnumMap<>(BloodGroup.class);

    static {
        DONORS_FOR.put(O_NEG, EnumSet.of(O_NEG));
        DONORS_FOR.put(O_POS, EnumSet.of(O_POS, O_NEG));
        DONORS_FOR.put(A_NEG, EnumSet.of(A_NEG, O_NEG));
        DONORS_FOR.put(A_POS, EnumSet.of(A_POS, A_NEG, O_POS, O_NEG));
        DONORS_FOR.put(B_NEG, EnumSet.of(B_NEG, O_NEG));
        DONORS_FOR.put(B_POS, EnumSet.of(B_POS, B_NEG, O_POS, O_NEG));
        DONORS_FOR.put(AB_NEG, EnumSet.of(AB_NEG, A_NEG, B_NEG, O_NEG));
        DONORS_FOR.put(AB_POS, EnumSet.allOf(BloodGroup.class));
    }

    private BloodCompatibility() {
    }

    /** Groupes des donneurs dont les globules rouges conviennent à un receveur du groupe donné. */
    public static Set<BloodGroup> compatibleDonorsFor(BloodGroup needed) {
        return Collections.unmodifiableSet(DONORS_FOR.get(needed));
    }
}
