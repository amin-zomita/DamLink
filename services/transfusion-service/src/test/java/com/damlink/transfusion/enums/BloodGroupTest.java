package com.damlink.transfusion.enums;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BloodGroupTest {

    @Test
    void universalDonorONegativeShouldBeAcceptedByAll() {
        for (BloodGroup recipient : BloodGroup.values()) {
            assertTrue(recipient.canReceiveFrom(BloodGroup.O_NEGATIVE),
                    recipient + " devrait pouvoir recevoir O_NEGATIVE");
        }
    }

    @Test
    void universalRecipientABPositiveShouldAcceptAll() {
        for (BloodGroup donor : BloodGroup.values()) {
            assertTrue(BloodGroup.AB_POSITIVE.canReceiveFrom(donor),
                    "AB_POSITIVE devrait pouvoir recevoir " + donor);
        }
    }

    @Test
    void oNegativeShouldRejectAnyOtherBloodGroup() {
        for (BloodGroup donor : BloodGroup.values()) {
            if (donor != BloodGroup.O_NEGATIVE) {
                assertFalse(BloodGroup.O_NEGATIVE.canReceiveFrom(donor),
                        "O_NEGATIVE ne doit pas recevoir " + donor);
            }
        }
    }

    @Test
    void incompatibleAboOrRhesusShouldBeRejected() {
        assertFalse(BloodGroup.A_NEGATIVE.canReceiveFrom(BloodGroup.A_POSITIVE));
        assertFalse(BloodGroup.A_POSITIVE.canReceiveFrom(BloodGroup.B_POSITIVE));
        assertFalse(BloodGroup.B_NEGATIVE.canReceiveFrom(BloodGroup.AB_NEGATIVE));
    }
}