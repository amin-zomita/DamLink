package com.damlink.transfusion.feign;

import com.damlink.transfusion.dto.StockUnitResponse;
import com.damlink.transfusion.exception.BusinessException;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.client.circuitbreaker.CircuitBreakerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class StockClientGateway {

    private final StockClient stockClient;
    private final CircuitBreakerFactory<?, ?> circuitBreakerFactory;

    public StockUnitResponse fetchUnitOrThrow(String unitCode) {
        try {
            return circuitBreakerFactory.create("stockService").run(
                    () -> stockClient.getUnitByCode(unitCode),
                    throwable -> {
                        if (throwable instanceof FeignException.NotFound notFound) {
                            throw notFound;
                        }
                        log.error("stock-service indisponible lors de la vérification de l'unité {} : {}", unitCode, throwable.getMessage());
                        throw new BusinessException(
                                HttpStatus.SERVICE_UNAVAILABLE,
                                "STOCK_SERVICE_UNAVAILABLE",
                                "Le service de stock est actuellement indisponible. Impossible de valider la transfusion."
                        );
                    }
            );
        } catch (FeignException.NotFound ex) {
            throw new BusinessException(
                    HttpStatus.NOT_FOUND,
                    "UNIT_NOT_FOUND",
                    "Aucune unité sanguine trouvée avec le code : " + unitCode
            );
        }
    }
}