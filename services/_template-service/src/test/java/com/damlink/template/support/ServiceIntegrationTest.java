package com.damlink.template.support;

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
 * MÃ©ta-annotation des tests d'intÃ©gration du service (guide Â§13.2). Ã€ poser sur chaque classe
 * de test qui dÃ©marre le contexte Spring ; tous les tests annotÃ©s partagent le mÃªme contexte.
 * <ul>
 *   <li>profil "test" : src/test/resources/application-test.properties SURCHARGE la configuration
 *       de src/main (pas d'application.properties dans src/test) ;</li>
 *   <li>properties : Config Server et Eureka dÃ©sactivÃ©s dÃ¨s l'amorÃ§age (voir ci-dessous) ;</li>
 *   <li>JwtDecoder simulÃ© : aucun appel Ã  Keycloak, les jetons sont fournis par jwt() de
 *       spring-security-test ;</li>
 *   <li>RabbitTemplate simulÃ© : aucune connexion Ã  RabbitMQ ; un test peut l'injecter
 *       (@Autowired RabbitTemplate) pour vÃ©rifier une publication. Les mocks sont remis Ã  zÃ©ro
 *       aprÃ¨s chaque test.</li>
 * </ul>
 * Pourquoi aussi properties ici : spring.config.import de src/main est rÃ©solu pendant
 * l'amorÃ§age, avant la lecture des fichiers de profil ; seules les propriÃ©tÃ©s en ligne du test
 * sont visibles Ã  ce moment-lÃ . spring.cloud.config.enabled=false y garantit qu'aucune
 * connexion au port 8888 n'est tentÃ©e.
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
