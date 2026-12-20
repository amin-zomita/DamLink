package com.damlink.transfusion.exception;

import java.util.List;
import java.util.Map;
import org.hibernate.exception.ConstraintViolationException;
import org.hibernate.exception.DataException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Erreurs au format Problem Details avec un code stable (guide §9).
 * AccessDeniedException (refus de rôle levé par @PreAuthorize) n'est volontairement pas attrapée ici :
 * Spring Security la transforme en 403. Aucun gestionnaire générique (Exception, RuntimeException)
 * ne doit être ajouté sans relancer AccessDeniedException, sinon le refus deviendrait 500.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BusinessException.class)
    public ProblemDetail handleBusinessException(BusinessException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(ex.getStatus(), ex.getMessage());
        problem.setTitle(ex.getStatus().getReasonPhrase());
        problem.setProperty("code", ex.getCode());
        return problem;
    }

    /**
     * Contrainte de base violée malgré les contrôles du service : doublon écrit en même temps par une
     * autre requête (409) ou valeur trop longue (400). Toute autre violation est un défaut interne :
     * 500, journalisée. Le message de la base n'est jamais renvoyé au client.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail handleDataIntegrity(DataIntegrityViolationException ex) {
        if (ex.getCause() instanceof ConstraintViolationException violation
                && violation.getKind() == ConstraintViolationException.ConstraintKind.UNIQUE) {
            log.info("Contrainte d'unicité violée : {}", violation.getConstraintName());
            return problem(HttpStatus.CONFLICT, "Conflit de données",
                    "Cette ressource existe déjà", "UNIQUE_CONSTRAINT_VIOLATION");
        }
        if (ex.getCause() instanceof DataException) {
            ProblemDetail pd = problem(HttpStatus.BAD_REQUEST, "Requête invalide",
                    "Un ou plusieurs champs sont invalides", "VALIDATION_ERROR");
            pd.setProperty("errors", List.of(fieldError("corps", "une valeur est trop longue ou hors limites")));
            return pd;
        }
        log.error("Violation d'intégrité inattendue", ex);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "Erreur interne", "Erreur interne du service", "INTERNAL_ERROR");
    }

    /** Bean Validation sur un @Valid @RequestBody : 400 avec la liste des champs invalides. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex, HttpHeaders headers,
                                                                  HttpStatusCode status, WebRequest request) {
        List<Map<String, String>> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> fieldError(fe.getField(), fe.getDefaultMessage() == null ? "invalide" : fe.getDefaultMessage()))
                .toList();
        return invalidRequest(ex, errors, headers, request);
    }

    /** Paramètre de requête ou de chemin mal typé. */
    @Override
    protected ResponseEntity<Object> handleTypeMismatch(TypeMismatchException ex, HttpHeaders headers,
                                                        HttpStatusCode status, WebRequest request) {
        String field = ex instanceof MethodArgumentTypeMismatchException mismatch ? mismatch.getName() : ex.getPropertyName();
        return invalidRequest(ex, List.of(fieldError(field == null ? "parametre" : field, "valeur invalide")),
                headers, request);
    }

    /** Paramètre de requête obligatoire absent. */
    @Override
    protected ResponseEntity<Object> handleMissingServletRequestParameter(MissingServletRequestParameterException ex,
                                                                          HttpHeaders headers, HttpStatusCode status,
                                                                          WebRequest request) {
        return invalidRequest(ex, List.of(fieldError(ex.getParameterName(), "paramètre obligatoire")), headers, request);
    }

    /** Corps absent, JSON mal formé ou valeur d'énumération inconnue. */
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException ex, HttpHeaders headers,
                                                                  HttpStatusCode status, WebRequest request) {
        ProblemDetail pd = problem(HttpStatus.BAD_REQUEST, "Requête invalide",
                "Le corps de la requête est absent ou n'est pas un JSON valide", "MALFORMED_JSON");
        return handleExceptionInternal(ex, pd, headers, HttpStatus.BAD_REQUEST, request);
    }

    private ResponseEntity<Object> invalidRequest(Exception ex, List<Map<String, String>> errors, HttpHeaders headers,
                                                  WebRequest request) {
        ProblemDetail pd = problem(HttpStatus.BAD_REQUEST, "Requête invalide",
                "Un ou plusieurs champs sont invalides", "VALIDATION_ERROR");
        pd.setProperty("errors", errors);
        return handleExceptionInternal(ex, pd, headers, HttpStatus.BAD_REQUEST, request);
    }

    private static Map<String, String> fieldError(String field, String message) {
        return Map.of("field", field, "message", message);
    }

    private ProblemDetail problem(HttpStatus status, String title, String detail, String code) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(status, detail);
        pd.setTitle(title);
        pd.setProperty("code", code);
        return pd;
    }
}
