package com.damlink.collection.feign;

import com.damlink.collection.exception.BusinessConflictException;
import com.damlink.collection.exception.DonorServiceUnavailableException;
import com.damlink.collection.exception.RemoteRequestRejectedException;
import com.damlink.collection.exception.ResourceNotFoundException;
import com.damlink.collection.exception.UpstreamAuthException;
import feign.FeignException;
import feign.Request;
import feign.RetryableException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Traduction des causes d'échec de l'appel à MS1 (contrat collection-service §2.1). */
class DonorClientFallbackFactoryTest {

    private final DonorClientFallbackFactory factory = new DonorClientFallbackFactory();

    private static final Request REQUEST = Request.create(Request.HttpMethod.GET,
            "http://donor-service/api/v1/donors/me/eligibility", Map.of(), null, StandardCharsets.UTF_8, null);

    private static FeignException feignStatus(int status) {
        return FeignException.errorStatus("DonorClient#checkMyEligibility()",
                feign.Response.builder().status(status).reason("x").request(REQUEST).headers(Map.of()).build());
    }

    @Test
    void status401_shouldThrowUpstreamAuth401() {
        UpstreamAuthException ex = assertThrows(UpstreamAuthException.class,
                () -> factory.create(feignStatus(401)).checkMyEligibility());
        assertEquals(401, ex.getStatus());
    }

    @Test
    void status403_shouldThrowUpstreamAuth403() {
        UpstreamAuthException ex = assertThrows(UpstreamAuthException.class,
                () -> factory.create(feignStatus(403)).checkMyEligibility());
        assertEquals(403, ex.getStatus());
    }

    @Test
    void status404_shouldThrowDonorNotFound() {
        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class,
                () -> factory.create(feignStatus(404)).checkMyEligibility());
        assertEquals("DONOR_NOT_FOUND", ex.getCode());
    }

    @Test
    void status409_shouldThrowIdentityMismatch() {
        BusinessConflictException ex = assertThrows(BusinessConflictException.class,
                () -> factory.create(feignStatus(409)).checkMyEligibility());
        assertEquals("DONOR_IDENTITY_MISMATCH", ex.getCode());
    }

    private static FeignException feignProblem(int status, String body) {
        return FeignException.errorStatus("DonorClient#checkMyEligibility()",
                feign.Response.builder().status(status).reason("x").request(REQUEST).headers(Map.of())
                        .body(body, StandardCharsets.UTF_8).build());
    }

    // 400 de MS1 : relayé avec son code, jamais PENDING_VERIFICATION
    @Test
    void status400_shouldRelayStatusAndCode() {
        RemoteRequestRejectedException ex = assertThrows(RemoteRequestRejectedException.class,
                () -> factory.create(feignProblem(400, "{\"code\":\"VALIDATION_ERROR\",\"detail\":\"Champ invalide\"}"))
                        .checkMyEligibility());
        assertEquals(400, ex.getStatus());
        assertEquals("VALIDATION_ERROR", ex.getCode());
        assertEquals("Champ invalide", ex.getMessage());
    }

    @Test
    void status409_withCode_shouldRelayCodeOfDonorService() {
        BusinessConflictException ex = assertThrows(BusinessConflictException.class,
                () -> factory.create(feignProblem(409, "{\"code\":\"DONOR_NOT_ELIGIBLE\"}")).checkMyEligibility());
        assertEquals("DONOR_NOT_ELIGIBLE", ex.getCode());
    }

    @Test
    void other4xx_withoutJsonBody_shouldUseDefaultCode() {
        RemoteRequestRejectedException ex = assertThrows(RemoteRequestRejectedException.class,
                () -> factory.create(feignProblem(422, "<html>")).checkMyEligibility());
        assertEquals(422, ex.getStatus());
        assertEquals("REMOTE_REQUEST_REJECTED", ex.getCode());
    }

    @Test
    void status500_shouldThrowServiceUnavailable() {
        assertThrows(DonorServiceUnavailableException.class,
                () -> factory.create(feignStatus(500)).checkMyEligibility());
    }

    @Test
    void retryable_shouldThrowServiceUnavailable() {
        RetryableException cause = new RetryableException(-1, "Connection refused",
                Request.HttpMethod.GET, (Long) null, REQUEST);
        assertThrows(DonorServiceUnavailableException.class,
                () -> factory.create(cause).checkMyEligibility());
    }

    @Test
    void openCircuit_shouldThrowServiceUnavailable() {
        CircuitBreaker cb = CircuitBreaker.ofDefaults("DonorClient#checkMyEligibility()");
        cb.transitionToOpenState();
        CallNotPermittedException cause = CallNotPermittedException.createCallNotPermittedException(cb);
        assertThrows(DonorServiceUnavailableException.class,
                () -> factory.create(cause).checkMyEligibility());
    }
}
