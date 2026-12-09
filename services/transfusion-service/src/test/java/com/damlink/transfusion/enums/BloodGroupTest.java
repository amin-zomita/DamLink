package com.damlink.transfusion.enums;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BloodGroupTest {

    @Test
    void universalDonorONegShouldBeAcceptedByAll() {
        for (BloodGroup recipient : BloodGroup.values()) {
            assertTrue(recipient.canReceiveFrom(BloodGroup.O_NEG));
        }
    }

    @Test
    void universalRecipientABPosShouldAcceptAll() {
        for (BloodGroup donor : BloodGroup.values()) {
            assertTrue(BloodGroup.AB_POS.canReceiveFrom(donor));
        }
    }

    @Test
    void oNegShouldRejectAnyOtherBloodGroup() {
        for (BloodGroup donor : BloodGroup.values()) {
            if (donor != BloodGroup.O_NEG) {
                assertFalse(BloodGroup.O_NEG.canReceiveFrom(donor));
            }
        }
    }

    @Test
    void incompatibleAboOrRhesusShouldBeRejected() {
        assertFalse(BloodGroup.A_NEG.canReceiveFrom(BloodGroup.A_POS));
        assertFalse(BloodGroup.A_POS.canReceiveFrom(BloodGroup.B_POS));
        assertFalse(BloodGroup.B_NEG.canReceiveFrom(BloodGroup.AB_NEG));
    }
}
