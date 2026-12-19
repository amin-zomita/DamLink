package com.damlink.stock.exception;

import com.damlink.stock.domain.OrderLine;
import org.hibernate.exception.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.mapping.PropertyReferenceException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Toutes les erreurs au format Problem Details (RFC 9457) avec une propriété "code" stable
 * (guide §9, annexe A5 ; codes du contrat stock-service §5).
 * <p>
 * La classe étend {@link ResponseEntityExceptionHandler} : avec spring.mvc.problemdetails.enabled=true,
 * Spring Boot enregistre sinon son propre gestionnaire (ordre 0), qui passerait AVANT celui-ci pour
 * les exceptions MVC (validation, JSON illisible, 405, 415...) et ignorerait nos codes.
 * <p>
 * AccessDeniedException (levée par @PreAuthorize) n'est pas attrapée ici : Spring Security
 * la transforme en 403.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private static final String VALIDATION_ERROR = "VALIDATION_ERROR";

    @ExceptionHandler(ResourceNotFoundException.class)
    ProblemDetail notFound(ResourceNotFoundException ex) {
        return problem(HttpStatus.NOT_FOUND, "Ressource introuvable", ex.getMessage(), "NOT_FOUND");
    }

    @ExceptionHandler(BusinessRuleException.class)
    ProblemDetail businessRule(BusinessRuleException ex) {
        return problem(HttpStatus.CONFLICT, "Règle métier violée", ex.getMessage(), ex.getCode());
    }

    /** Couvre ObjectOptimisticLockingFailureException (@Version sur BloodUnit et HospitalOrder). */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    ProblemDetail concurrentUpdate(OptimisticLockingFailureException ex) {
        log.info("Modification concurrente : {}", ex.getMessage());
        return problem(HttpStatus.CONFLICT, "Modification concurrente",
                "La ressource a été modifiée entre-temps, recommencez", ErrorCodes.CONCURRENT_UPDATE);
    }

    /**
     * Violation de l'unicité order_line.unit_id = réservation concurrente de la même unité : 409.
     * Toute autre violation d'intégrité est un défaut du service (500 journalisée).
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail dataIntegrity(DataIntegrityViolationException ex) {
        if (isOrderLineUnitViolation(ex)) {
            log.info("Unite deja reservee par une autre commande : {}", ex.getMostSpecificCause().getMessage());
            return problem(HttpStatus.CONFLICT, "Règle métier violée",
                    "Une des unités vient d'être réservée par une autre commande, recommencez",
                    ErrorCodes.UNIT_ALREADY_RESERVED);
        }
        log.error("Violation d'integrite inattendue", ex);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "Erreur interne",
                "Erreur interne du service", "INTERNAL_ERROR");
    }

    @ExceptionHandler(ForbiddenOperationException.class)
    ProblemDetail forbidden(ForbiddenOperationException ex) {
        return problem(HttpStatus.FORBIDDEN, "Accès refusé", ex.getMessage(), ex.getCode());
    }

    /** Entrée invalide détectée par le service : même forme que Bean Validation. */
    @ExceptionHandler(InvalidRequestException.class)
    ProblemDetail invalidRequest(InvalidRequestException ex) {
        ProblemDetail pd = problem(HttpStatus.BAD_REQUEST, "Requête invalide",
                "Un ou plusieurs champs sont invalides", VALIDATION_ERROR);
        pd.setProperty("errors", List.of(Map.of("field", ex.getField(), "message", ex.getMessage())));
        return pd;
    }

    /** Filet : propriété de tri inconnue qui aurait échappé à SortPolicy, même 400 sur le champ sort. */
    @ExceptionHandler(PropertyReferenceException.class)
    ProblemDetail unknownSortProperty(PropertyReferenceException ex) {
        return invalidRequest(new InvalidRequestException("sort", "tri non pris en charge : " + ex.getPropertyName()));
    }

    @ExceptionHandler(RemoteServiceUnavailableException.class)
    ProblemDetail unavailable(RemoteServiceUnavailableException ex) {
        log.warn("Service distant indisponible : {}", ex.getMessage());
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "Service indisponible", ex.getMessage(), "REMOTE_UNAVAILABLE");
    }

    @ExceptionHandler(RemoteAccessDeniedException.class)
    ProblemDetail remoteAccessDenied(RemoteAccessDeniedException ex) {
        HttpStatus status = ex.getStatus() == HttpStatus.UNAUTHORIZED.value() ? HttpStatus.UNAUTHORIZED : HttpStatus.FORBIDDEN;
        return problem(status, "Accès refusé par le service appelé", ex.getMessage(), "REMOTE_ACCESS_DENIED");
    }

    /** 4xx de transfusion-service : statut et code relayés, jamais 503 (contrat §8). */
    @ExceptionHandler(RemoteRequestRejectedException.class)
    ProblemDetail remoteRejected(RemoteRequestRejectedException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(ex.getStatus()), ex.getMessage());
        pd.setTitle("Requête refusée par le service appelé");
        pd.setProperty("code", ex.getCode());
        return pd;
    }

    /** Bean Validation sur un @Valid @RequestBody : 400 avec la liste des champs invalides. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex, HttpHeaders headers,
                                                                  HttpStatusCode status, WebRequest request) {
        List<Map<String, String>> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> Map.of(
                        "field", fe.getField(),
                        "message", fe.getDefaultMessage() == null ? "invalide" : fe.getDefaultMessage()))
                .toList();
        ProblemDetail pd = problem(HttpStatus.BAD_REQUEST, "Requête invalide",
                "Un ou plusieurs champs sont invalides", VALIDATION_ERROR);
        pd.setProperty("errors", errors);
        return handleExceptionInternal(ex, pd, headers, HttpStatus.BAD_REQUEST, request);
    }

    /** Corps absent ou JSON mal formé (y compris une valeur d'enum inconnue) : 400. */
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException ex, HttpHeaders headers,
                                                                  HttpStatusCode status, WebRequest request) {
        log.debug("Corps de requete illisible : {}", ex.getMessage());
        ProblemDetail pd = problem(HttpStatus.BAD_REQUEST, "Requête invalide",
                "Le corps de la requête est absent ou n'est pas un JSON valide", "MALFORMED_JSON");
        return handleExceptionInternal(ex, pd, headers, HttpStatus.BAD_REQUEST, request);
    }

    /** Paramètre de requête ou de chemin mal typé (?status=INCONNU, /orders/abc) : 400 VALIDATION_ERROR. */
    @Override
    protected ResponseEntity<Object> handleTypeMismatch(TypeMismatchException ex, HttpHeaders headers,
                                                        HttpStatusCode status, WebRequest request) {
        String field = ex.getPropertyName() == null ? "parametre" : ex.getPropertyName();
        ProblemDetail pd = problem(HttpStatus.BAD_REQUEST, "Requête invalide",
                "Un ou plusieurs paramètres sont invalides", VALIDATION_ERROR);
        pd.setProperty("errors", List.of(Map.of("field", field, "message", "valeur invalide : " + ex.getValue())));
        return handleExceptionInternal(ex, pd, headers, HttpStatus.BAD_REQUEST, request);
    }

    private static boolean isOrderLineUnitViolation(DataIntegrityViolationException ex) {
        Throwable cause = ex.getCause();
        if (cause instanceof ConstraintViolationException cve && cve.getConstraintName() != null
                && cve.getConstraintName().toLowerCase(Locale.ROOT).contains(OrderLine.UNIQUE_UNIT)) {
            return true;
        }
        String message = ex.getMostSpecificCause().getMessage();
        return message != null && message.toLowerCase(Locale.ROOT).contains(OrderLine.UNIQUE_UNIT);
    }

    private ProblemDetail problem(HttpStatus status, String title, String detail, String code) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(status, detail);
        pd.setTitle(title);
        pd.setProperty("code", code);
        return pd;
    }
}
