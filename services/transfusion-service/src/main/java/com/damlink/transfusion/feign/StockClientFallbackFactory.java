package com.damlink.transfusion.feign;

import com.damlink.transfusion.exception.BusinessException;
import feign.FeignException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Repli du client stock-service (guide annexe A6). Distingue :
 * 404 -> UNIT_NOT_FOUND ; 401/403 -> statut relaye (REMOTE_ACCESS_DENIED), jamais 503 ;
 * 400, 409 et autres 4xx -> statut et code de MS4 relayes, jamais 503 ;
 * tout le reste (5xx, delai depasse, connexion refusee, circuit ouvert, aucune instance) -> 503.
 */
@Component
@Slf4j
public class StockClientFallbackFactory implements FallbackFactory<StockClient> {

    @Override
    public StockClient create(Throwable cause) {
        return code -> {
            if (cause instanceof FeignException.NotFound) {
                throw new BusinessException(HttpStatus.NOT_FOUND, "UNIT_NOT_FOUND",
                        "Aucune unité sanguine trouvée avec le code : " + code);
            }
            if (cause instanceof FeignException.Unauthorized || cause instanceof FeignException.Forbidden) {
                HttpStatus status = HttpStatus.valueOf(((FeignException) cause).status());
                log.warn("stock-service a refusé l'accès à l'unité {} (HTTP {})", code, status.value());
                throw new BusinessException(status, "REMOTE_ACCESS_DENIED",
                        "Accès refusé par stock-service à l'unité " + code);
            }
            if (cause instanceof FeignException fe && fe.status() >= 400 && fe.status() < 500) {
                RemoteProblem problem = RemoteProblem.of(fe, RemoteProblem.DEFAULT_CODE,
                        "Requête refusée par stock-service pour l'unité " + code);
                HttpStatus resolved = HttpStatus.resolve(fe.status());
                log.warn("stock-service a refusé la requête pour l'unité {} (HTTP {}, code {})",
                        code, fe.status(), problem.code());
                throw new BusinessException(resolved == null ? HttpStatus.BAD_REQUEST : resolved,
                        problem.code(), problem.detail());
            }
            // Panne : on journalise le type d'erreur et le statut, jamais le message complet (pas de jeton).
            int remoteStatus = cause instanceof FeignException fe ? fe.status() : -1;
            log.warn("stock-service indisponible pour l'unité {} : {} (HTTP {})",
                    code, cause.getClass().getSimpleName(), remoteStatus);
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "STOCK_SERVICE_UNAVAILABLE",
                    "Le service de stock est actuellement indisponible. Impossible de valider la transfusion.");
        };
    }
}
