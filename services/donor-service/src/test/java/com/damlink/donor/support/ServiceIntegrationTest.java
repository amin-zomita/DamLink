package com.damlink.donor.support;

import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Méta-annotation des tests d'intégration du service (guide §13.2, copiée de _template-service).
 * Profil "test", Config Server et Eureka désactivés dès l'amorçage, JwtDecoder et RabbitTemplate
 * simulés : aucun autre composant n'est nécessaire. Les mocks sont remis à zéro après chaque test.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@SpringBootTest(properties = {
        "spring.cloud.config.enabled=false",
        "eureka.client.enabled=false"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@MockitoBean(types = {JwtDecoder.class, RabbitTemplate.class})
public @interface ServiceIntegrationTest {
}
