package com.damlink.geo.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.beans.TypeMismatchException;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Toutes les erreurs au format Problem Details (RFC 9457) avec une propriété "code" stable
 * (guide §9, annexe A5).
 * <p>
 * La classe étend {@link ResponseEntityExceptionHandler} : avec spring.mvc.problemdetails.enabled=true,
 * Spring Boot enregistre sinon son propre gestionnaire (ordre 0), qui passerait AVANT celui-ci pour
 * les exceptions MVC (validation, JSON illisible, 405, 415...) et ignorerait nos codes. En l'étendant,
 * on remplace celui de Boot et on garde le format Problem Details pour toutes les exceptions MVC.
 * <p>
 * MS7 complète l'annexe A5 (contrat §5) : paramètres de requête non convertibles, manquants ou hors
 * bornes, et borne de configuration (radiusKm > max-radius-km) → 400 VALIDATION_ERROR avec errors.
 * <p>
 * AccessDeniedException (levée par @PreAuthorize) n'est pas attrapée ici : Spring Security
 * la transforme en 403.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ResourceNotFoundException.class)
    ProblemDetail notFound(ResourceNotFoundException ex) {
        return problem(HttpStatus.NOT_FOUND, "Ressource introuvable", ex.getMessage(), "NOT_FOUND");
    }

    @ExceptionHandler(BusinessRuleException.class)
    ProblemDetail businessRule(BusinessRuleException ex) {
        return problem(HttpStatus.CONFLICT, "Règle métier violée", ex.getMessage(), ex.getCode());
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    ProblemDetail concurrentUpdate(OptimisticLockingFailureException ex) {
        return problem(HttpStatus.CONFLICT, "Modification concurrente",
                "La ressource a été modifiée entre-temps, recommencez", "CONCURRENT_UPDATE");
    }

    @ExceptionHandler(ForbiddenOperationException.class)
    ProblemDetail forbidden(ForbiddenOperationException ex) {
        return problem(HttpStatus.FORBIDDEN, "Accès refusé", ex.getMessage(), "FORBIDDEN");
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
                "Un ou plusieurs champs sont invalides", "VALIDATION_ERROR");
        pd.setProperty("errors", errors);
        return handleExceptionInternal(ex, pd, headers, HttpStatus.BAD_REQUEST, request);
    }

    /** Corps absent ou JSON mal formé : 400. */
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException ex, HttpHeaders headers,
                                                                  HttpStatusCode status, WebRequest request) {
        log.debug("Corps de requête illisible : {}", ex.getMessage());
        ProblemDetail pd = problem(HttpStatus.BAD_REQUEST, "Requête invalide",
                "Le corps de la requête est absent ou n'est pas un JSON valide", "MALFORMED_JSON");
        return handleExceptionInternal(ex, pd, headers, HttpStatus.BAD_REQUEST, request);
    }

    /** Borne dépendant de la configuration (radiusKm > max-radius-km), contrôlée dans le service. */
    @ExceptionHandler(InvalidRequestParameterException.class)
    ProblemDetail invalidParameter(InvalidRequestParameterException ex) {
        return validationProblem(List.of(error(ex.getField(), ex.getMessage())));
    }

    /** Valeur non convertible : status=FOO, bloodGroup=X, lat=abc, {id} non numérique. */
    @Override
    protected ResponseEntity<Object> handleTypeMismatch(TypeMismatchException ex, HttpHeaders headers,
                                                        HttpStatusCode status, WebRequest request) {
        String field = ex instanceof MethodArgumentTypeMismatchException m ? m.getName() : ex.getPropertyName();
        ProblemDetail pd = validationProblem(List.of(error(field, "valeur invalide : " + ex.getValue())));
        return handleExceptionInternal(ex, pd, headers, HttpStatus.BAD_REQUEST, request);
    }

    /** Paramètre obligatoire absent : lat, lon ou bloodGroup. */
    @Override
    protected ResponseEntity<Object> handleMissingServletRequestParameter(MissingServletRequestParameterException ex,
                                                                          HttpHeaders headers, HttpStatusCode status,
                                                                          WebRequest request) {
        ProblemDetail pd = validationProblem(List.of(error(ex.getParameterName(), "parametre obligatoire")));
        return handleExceptionInternal(ex, pd, headers, HttpStatus.BAD_REQUEST, request);
    }

    /** Contrainte violée sur un @RequestParam : @DecimalMin/@DecimalMax de lat, lon, radiusKm, bornes de size. */
    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(HandlerMethodValidationException ex,
                                                                            HttpHeaders headers, HttpStatusCode status,
                                                                            WebRequest request) {
        List<Map<String, String>> errors = new ArrayList<>();
        ex.getParameterValidationResults().forEach(result -> {
            String field = result.getMethodParameter().getParameterName();
            for (MessageSourceResolvable error : result.getResolvableErrors()) {
                errors.add(error(field, error.getDefaultMessage() == null ? "invalide" : error.getDefaultMessage()));
            }
        });
        ProblemDetail pd = validationProblem(errors);
        return handleExceptionInternal(ex, pd, headers, HttpStatus.BAD_REQUEST, request);
    }

    private ProblemDetail validationProblem(List<Map<String, String>> errors) {
        ProblemDetail pd = problem(HttpStatus.BAD_REQUEST, "Requête invalide",
                "Un ou plusieurs paramètres sont invalides", "VALIDATION_ERROR");
        pd.setProperty("errors", errors);
        return pd;
    }

    private static Map<String, String> error(String field, String message) {
        return Map.of("field", field == null ? "?" : field, "message", message == null ? "invalide" : message);
    }

    private ProblemDetail problem(HttpStatus status, String title, String detail, String code) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(status, detail);
        pd.setTitle(title);
        pd.setProperty("code", code);
        return pd;
    }
}
