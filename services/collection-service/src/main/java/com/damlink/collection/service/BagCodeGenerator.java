package com.damlink.collection.service;

import com.damlink.collection.entity.BagCodeNumber;
import com.damlink.collection.exception.BusinessConflictException;
import com.damlink.collection.repository.BagCodeNumberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneId;
import java.util.Locale;

/**
 * Code de poche DL-AAAA-NNNNNN (contrat collection-service §2.2, demo-data.md §3) : année du
 * prélèvement (Africa/Tunis) et numéro séquentiel de 001000 à 899999. Les plages 000001-000999
 * (démo MS3, exemples) et 9000xx (démo MS4) sont réservées. Le numéro ne repart pas à zéro
 * au changement d'année.
 */
@Component
@RequiredArgsConstructor
public class BagCodeGenerator {

    static final long LAST_NUMBER = 899_999L;
    private static final ZoneId ZONE = ZoneId.of("Africa/Tunis");

    private final BagCodeNumberRepository repository;

    @Transactional(propagation = Propagation.MANDATORY)
    public String next(Instant collectedAt) {
        return format(collectedAt, repository.save(new BagCodeNumber()).getId());
    }

    static String format(Instant collectedAt, long number) {
        if (number > LAST_NUMBER) {
            throw new BusinessConflictException("BAG_CODE_RANGE_EXHAUSTED",
                    "Plage de codes de poche épuisée (dernier numéro : " + LAST_NUMBER + ")");
        }
        return String.format(Locale.ROOT, "DL-%04d-%06d", collectedAt.atZone(ZONE).getYear(), number);
    }
}
