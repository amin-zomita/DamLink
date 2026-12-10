package com.damlink.geo.domain;

import org.junit.jupiter.api.Test;

import java.util.EnumSet;

import static com.damlink.geo.domain.BloodGroup.AB_NEG;
import static com.damlink.geo.domain.BloodGroup.A_NEG;
import static com.damlink.geo.domain.BloodGroup.A_POS;
import static com.damlink.geo.domain.BloodGroup.B_NEG;
import static com.damlink.geo.domain.BloodGroup.B_POS;
import static com.damlink.geo.domain.BloodGroup.O_NEG;
import static com.damlink.geo.domain.BloodGroup.O_POS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Table du contrat §2.1 (globules rouges : besoin → donneurs). */
class BloodCompatibilityTest {

    @Test
    void everyGroupHasARow_containingItselfAndO_NEG() {
        for (BloodGroup g : BloodGroup.values()) {
            assertThat(BloodCompatibility.compatibleDonorsFor(g)).contains(g, O_NEG);
        }
        assertThat(BloodGroup.values()).hasSize(8);
    }

    @Test
    void oNeg_acceptsOnlyONeg() {
        assertThat(BloodCompatibility.compatibleDonorsFor(O_NEG)).containsExactly(O_NEG);
    }

    @Test
    void aPos_acceptsFourGroups() {
        assertThat(BloodCompatibility.compatibleDonorsFor(A_POS)).containsExactlyInAnyOrder(A_POS, A_NEG, O_POS, O_NEG);
    }

    @Test
    void abPos_acceptsAllEightGroups() {
        assertThat(BloodCompatibility.compatibleDonorsFor(BloodGroup.AB_POS)).hasSize(8)
                .containsExactlyInAnyOrderElementsOf(EnumSet.allOf(BloodGroup.class));
    }

    @Test
    void otherRows_matchContract() {
        assertThat(BloodCompatibility.compatibleDonorsFor(O_POS)).containsExactlyInAnyOrder(O_POS, O_NEG);
        assertThat(BloodCompatibility.compatibleDonorsFor(A_NEG)).containsExactlyInAnyOrder(A_NEG, O_NEG);
        assertThat(BloodCompatibility.compatibleDonorsFor(B_NEG)).containsExactlyInAnyOrder(B_NEG, O_NEG);
        assertThat(BloodCompatibility.compatibleDonorsFor(B_POS)).containsExactlyInAnyOrder(B_POS, B_NEG, O_POS, O_NEG);
        assertThat(BloodCompatibility.compatibleDonorsFor(AB_NEG)).containsExactlyInAnyOrder(AB_NEG, A_NEG, B_NEG, O_NEG);
    }

    @Test
    void returnedSet_isReadOnly() {
        assertThatThrownBy(() -> BloodCompatibility.compatibleDonorsFor(O_NEG).add(A_POS))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
