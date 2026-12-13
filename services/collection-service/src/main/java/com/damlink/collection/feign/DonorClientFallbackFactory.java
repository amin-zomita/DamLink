package com.damlink.collection.feign;

import com.damlink.collection.exception.BusinessConflictException;
import com.damlink.collection.exception.DonorServiceUnavailableException;
import com.damlink.collection.exception.ResourceNotFoundException;
import com.damlink.collection.exception.UpstreamAuthException;
import feign.FeignException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

/**
 * Traduit l'échec d'un appel à MS1 selon sa cause :
 * 401/403 relayés, 404 DONOR_NOT_FOUND, 409 DONOR_IDENTITY_MISMATCH, le reste = service injoignable.
 */
@Slf4j
@Component
public class DonorClientFallbackFactory implements FallbackFactory<DonorClient> {

    @Override
    public DonorClient create(Throwable cause) {
        return () -> {
            throw translate(cause);
        };
    }

    RuntimeException translate(Throwable cause) {
        if (cause instanceof FeignException fe) {
            int status = fe.status();
            if (status == 401 || status == 403) {
                return new UpstreamAuthException(status, "Authentification rejetée par donor-service");
            }
            if (status == 404) {
                return new ResourceNotFoundException("DONOR_NOT_FOUND",
                        "Aucun profil donneur n'est associé à ce compte");
            }
            if (status == 409) {
                return new BusinessConflictException("DONOR_IDENTITY_MISMATCH",
                        "L'identité du compte ne correspond pas au profil donneur");
            }
        }
        // Panne, délai dépassé, erreur 5xx ou circuit ouvert : aucun jeton dans le log
        log.warn("donor-service injoignable ({}) : {}", cause.getClass().getSimpleName(), cause.getMessage());
        return new DonorServiceUnavailableException("donor-service injoignable", cause);
    }
}
