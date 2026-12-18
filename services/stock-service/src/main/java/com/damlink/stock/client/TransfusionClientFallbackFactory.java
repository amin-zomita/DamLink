package com.damlink.stock.client;

import com.damlink.stock.exception.BusinessRuleException;
import com.damlink.stock.exception.ErrorCodes;
import com.damlink.stock.exception.RemoteAccessDeniedException;
import com.damlink.stock.exception.RemoteRequestRejectedException;
import com.damlink.stock.exception.RemoteServiceUnavailableException;
import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

/**
 * Repli du client transfusion-service (contrat stock-service §5 et §8, guide annexe A6). Avec le
 * circuit breaker d'OpenFeign, le repli reçoit aussi les 4xx de MS5 ; il les distingue de la panne :
 * <ul>
 *   <li>404 : 409 HOSPITAL_NOT_FOUND (l'hôpital du claim n'existe pas chez MS5) ;</li>
 *   <li>401 / 403 : statut relayé tel quel (REMOTE_ACCESS_DENIED), jamais 503 ;</li>
 *   <li>400, 409 et autres 4xx : statut et code de MS5 relayés, jamais 503 ;</li>
 *   <li>5xx, timeout, connexion refusée, circuit ouvert : 503 REMOTE_UNAVAILABLE, commande refusée.</li>
 * </ul>
 * Le journal ne contient que le type de l'erreur et le statut HTTP, jamais d'en-tête ni de jeton.
 */
@Component
public class TransfusionClientFallbackFactory implements FallbackFactory<TransfusionClient> {

    private static final Logger log = LoggerFactory.getLogger(TransfusionClientFallbackFactory.class);

    @Override
    public TransfusionClient create(Throwable cause) {
        return id -> {
            int status = cause instanceof FeignException fe ? fe.status() : -1;
            log.warn("Repli transfusion-service pour l'hopital {} : {} (statut HTTP {})",
                    id, cause.getClass().getSimpleName(), status);
            if (cause instanceof FeignException.NotFound) {
                throw new BusinessRuleException(ErrorCodes.HOSPITAL_NOT_FOUND, "Hôpital " + id + " inconnu de transfusion-service");
            }
            if (cause instanceof FeignException.Unauthorized || cause instanceof FeignException.Forbidden) {
                throw new RemoteAccessDeniedException(status);
            }
            if (status >= 400 && status < 500) {
                RemoteProblem problem = RemoteProblem.of((FeignException) cause, RemoteProblem.DEFAULT_CODE,
                        "Requête refusée par transfusion-service");
                throw new RemoteRequestRejectedException(status, problem.code(), problem.detail());
            }
            throw new RemoteServiceUnavailableException(
                    "transfusion-service indisponible : vérification de l'hôpital impossible, commande refusée");
        };
    }
}
