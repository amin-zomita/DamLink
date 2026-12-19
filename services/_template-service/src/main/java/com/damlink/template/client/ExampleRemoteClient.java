package com.damlink.template.client;

/*
 * =============================================================================
 * EXEMPLE DE CLIENT FEIGN (guide §11, annexe A6), laissé en commentaire pour que
 * le modèle démarre sans service distant.
 *
 * Mode d'emploi, dans un vrai service :
 *  1. Ne créer un client que pour l'un des 3 appels synchrones prévus (guide §11.1).
 *  2. Recopier dans client/dto UNIQUEMENT les champs utiles du DTO distant
 *     (record ; Jackson ignore les champs en plus), ex. client/dto/HospitalDto.
 *  3. Décommenter, renommer (TransfusionClient, ...), mettre le nom Eureka de l'appelé
 *     dans name (jamais d'URL fixe) et son préfixe dans path.
 *  4. Le jeton de l'utilisateur est relayé par security/FeignAuthInterceptor ;
 *     timeouts et circuit breaker viennent de config-repo/application.properties.
 *  5. La FallbackFactory distingue : 404 -> ResourceNotFoundException (ou un résultat
 *     métier « introuvable ») ; 401/403 -> RemoteAccessDeniedException (statut relayé) ;
 *     400, 409 et autres 4xx -> statut relayé, code REMOTE_REQUEST_REJECTED, jamais 503
 *     (pour relayer aussi le code de l'appelé : feign/RemoteProblem de collection-service) ;
 *     panne, timeout, circuit ouvert -> le repli prévu au §11.1, sinon
 *     RemoteServiceUnavailableException (503).
 *  6. En test, remplacer le client par un @MockitoBean et prouver le repli
 *     (le client lève une exception) ; en phase 6, arrêter l'appelé pour de vrai.
 * =============================================================================
 *
 * import com.damlink.template.client.dto.RemoteThingDto;
 * import com.damlink.template.exception.RemoteAccessDeniedException;
 * import com.damlink.template.exception.RemoteServiceUnavailableException;
 * import com.damlink.template.exception.ResourceNotFoundException;
 * import feign.FeignException;
 * import org.springframework.cloud.openfeign.FallbackFactory;
 * import org.springframework.cloud.openfeign.FeignClient;
 * import org.springframework.http.HttpStatusCode;
 * import org.springframework.http.ProblemDetail;
 * import org.springframework.stereotype.Component;
 * import org.springframework.web.ErrorResponseException;
 * import org.springframework.web.bind.annotation.GetMapping;
 * import org.springframework.web.bind.annotation.PathVariable;
 *
 * @FeignClient(name = "remote-service", path = "/api/v1", fallbackFactory = ExampleRemoteClient.Fallback.class)
 * public interface ExampleRemoteClient {
 *
 *     @GetMapping("/things/{id}")
 *     RemoteThingDto getThing(@PathVariable("id") Long id);
 *
 *     @Component
 *     class Fallback implements FallbackFactory<ExampleRemoteClient> {
 *         @Override
 *         public ExampleRemoteClient create(Throwable cause) {
 *             return id -> {
 *                 if (cause instanceof FeignException.NotFound) {
 *                     throw new ResourceNotFoundException("Objet distant " + id + " introuvable");
 *                 }
 *                 if (cause instanceof FeignException.Unauthorized || cause instanceof FeignException.Forbidden) {
 *                     throw new RemoteAccessDeniedException(((FeignException) cause).status());
 *                 }
 *                 if (cause instanceof FeignException fe && fe.status() >= 400 && fe.status() < 500) {
 *                     HttpStatusCode status = HttpStatusCode.valueOf(fe.status());
 *                     ProblemDetail problem = ProblemDetail.forStatusAndDetail(status,
 *                             "Requête refusée par remote-service");
 *                     problem.setProperty("code", "REMOTE_REQUEST_REJECTED");
 *                     throw new ErrorResponseException(status, problem, cause);
 *                 }
 *                 throw new RemoteServiceUnavailableException("remote-service indisponible");
 *             };
 *         }
 *     }
 * }
 *
 * // Fichier client/dto/RemoteThingDto.java :
 * public record RemoteThingDto(Long id, String name) {}
 */
