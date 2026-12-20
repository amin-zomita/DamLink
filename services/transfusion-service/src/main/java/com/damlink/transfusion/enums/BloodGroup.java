package com.damlink.transfusion.enums;

import java.util.Set;

public enum BloodGroup {
    A_POS,
    A_NEG,
    B_POS,
    B_NEG,
    AB_POS,
    AB_NEG,
    O_POS,
    O_NEG;

    public boolean canReceiveFrom(BloodGroup donor) {
        if (donor == null) {
            return false;
        }
        return switch (this) {
            case O_NEG -> donor == O_NEG;
            case O_POS -> Set.of(O_NEG, O_POS).contains(donor);
            case A_NEG -> Set.of(O_NEG, A_NEG).contains(donor);
            case A_POS -> Set.of(O_NEG, O_POS, A_NEG, A_POS).contains(donor);
            case B_NEG -> Set.of(O_NEG, B_NEG).contains(donor);
            case B_POS -> Set.of(O_NEG, O_POS, B_NEG, B_POS).contains(donor);
            case AB_NEG -> Set.of(O_NEG, A_NEG, B_NEG, AB_NEG).contains(donor);
            case AB_POS -> true;
        };
    }
}
