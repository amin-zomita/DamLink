package com.damlink.stock.client;

import com.damlink.stock.exception.BusinessRuleException;
import com.damlink.stock.exception.RemoteAccessDeniedException;
import com.damlink.stock.exception.RemoteRequestRejectedException;
import com.damlink.stock.exception.RemoteServiceUnavailableException;
import feign.FeignException;
import feign.Request;
import feign.Response;
import feign.RetryableException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.ConnectException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Repli du client transfusion-service : 404, 401/403 et panne sont distingués (contrat §5, §8). */
class TransfusionClientFallbackFactoryTest {

    private final TransfusionClientFallbackFactory factory = new TransfusionClientFallbackFactory();

    private static Request request() {
        return Request.create(Request.HttpMethod.GET, "http://transfusion-service/api/v1/hospitals/1",
                Map.of(), null, StandardCharsets.UTF_8, null);
    }

    /** Exception réelle produite par Feign pour un statut donné (FeignException.NotFound, Forbidden...). */
    private static FeignException httpError(int status) {
        Response response = Response.builder()
                .status(status)
                .reason("erreur")
                .request(request())
                .headers(Map.of())
                .build();
        return FeignException.errorStatus("TransfusionClient#getHospital(Long)", response);
    }

    @Test
    void notFound_becomes409HospitalNotFound() {
        assertThatThrownBy(() -> factory.create(httpError(404)).getHospital(1L))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("HOSPITAL_NOT_FOUND");
    }

    @ParameterizedTest
    @ValueSource(ints = {401, 403})
    void unauthorizedOrForbidden_areRelayedWithTheSameStatus(int status) {
        assertThatThrownBy(() -> factory.create(httpError(status)).getHospital(1L))
                .isInstanceOfSatisfying(RemoteAccessDeniedException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(status));
    }

    /** Autres 4xx : statut et code de MS5 relayés, jamais 503 ; corps vide, code par défaut. */
    @ParameterizedTest
    @ValueSource(ints = {400, 409, 422})
    void otherClientErrors_areRelayedWithStatusAndCode(int status) {
        FeignException withCode = FeignException.errorStatus("TransfusionClient#getHospital(Long)", Response.builder()
                .status(status).reason("erreur").request(request()).headers(Map.of())
                .body("{\"code\":\"SOME_CODE\",\"detail\":\"refus\"}", StandardCharsets.UTF_8).build());
        assertThatThrownBy(() -> factory.create(withCode).getHospital(1L))
                .isInstanceOfSatisfying(RemoteRequestRejectedException.class, ex -> {
                    assertThat(ex.getStatus()).isEqualTo(status);
                    assertThat(ex.getCode()).isEqualTo("SOME_CODE");
                });
        assertThatThrownBy(() -> factory.create(httpError(status)).getHospital(1L))
                .isInstanceOfSatisfying(RemoteRequestRejectedException.class, ex -> {
                    assertThat(ex.getStatus()).isEqualTo(status);
                    assertThat(ex.getCode()).isEqualTo("REMOTE_REQUEST_REJECTED");
                });
    }

    @ParameterizedTest
    @ValueSource(ints = {500, 502, 503})
    void serverError_becomes503(int status) {
        assertThatThrownBy(() -> factory.create(httpError(status)).getHospital(1L))
                .isInstanceOf(RemoteServiceUnavailableException.class);
    }

    @Test
    void connectionRefused_becomes503() {
        RetryableException refused = new RetryableException(-1, "Connection refused", Request.HttpMethod.GET,
                new ConnectException("Connection refused"), (Long) null, request());
        assertThatThrownBy(() -> factory.create(refused).getHospital(1L))
                .isInstanceOf(RemoteServiceUnavailableException.class);
    }

    @Test
    void openCircuit_becomes503() {
        CallNotPermittedException open = CallNotPermittedException
                .createCallNotPermittedException(CircuitBreaker.ofDefaults("transfusion-service"));
        assertThatThrownBy(() -> factory.create(open).getHospital(1L))
                .isInstanceOf(RemoteServiceUnavailableException.class);
    }

    @Test
    void timeLimiterTimeout_becomes503() {
        assertThatThrownBy(() -> factory.create(new TimeoutException("4s")).getHospital(1L))
                .isInstanceOf(RemoteServiceUnavailableException.class);
    }
}
