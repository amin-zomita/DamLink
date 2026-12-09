package com.damlink.transfusion.enums;

import java.util.Set;

public enum BloodGroup {
    O_NEGATIVE,
    O_POSITIVE,
    A_NEGATIVE,
    A_POSITIVE,
    B_NEGATIVE,
    B_POSITIVE,
    AB_NEGATIVE,
    AB_POSITIVE;

    public boolean canReceiveFrom(BloodGroup donor) {
        if (donor == null) {
            return false;
        }
        return switch (this) {
            case O_NEGATIVE -> donor == O_NEGATIVE;
            case O_POSITIVE -> Set.of(O_NEGATIVE, O_POSITIVE).contains(donor);
            case A_NEGATIVE -> Set.of(O_NEGATIVE, A_NEGATIVE).contains(donor);
            case A_POSITIVE -> Set.of(O_NEGATIVE, O_POSITIVE, A_NEGATIVE, A_POSITIVE).contains(donor);
            case B_NEGATIVE -> Set.of(O_NEGATIVE, B_NEGATIVE).contains(donor);
            case B_POSITIVE -> Set.of(O_NEGATIVE, O_POSITIVE, B_NEGATIVE, B_POSITIVE).contains(donor);
            case AB_NEGATIVE -> Set.of(O_NEGATIVE, A_NEGATIVE, B_NEGATIVE, AB_NEGATIVE).contains(donor);
            case AB_POSITIVE -> true;
        };
    }
}