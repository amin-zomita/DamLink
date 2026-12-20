package com.damlink.stock.support;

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
 * Méta-annotation des tests d'intégration du service (guide §13.2), copiée du modèle. À poser sur
 * chaque classe de test qui démarre le contexte Spring ; tous les tests annotés partagent le même contexte.
 * <ul>
 *   <li>profil "test" : src/test/resources/application-test.properties SURCHARGE la configuration
 *       de src/main (pas d'application.properties dans src/test) ;</li>
 *   <li>properties : Config Server et Eureka désactivés dès l'amorçage ;</li>
 *   <li>JwtDecoder simulé : aucun appel à Keycloak, les jetons sont fournis par jwt() de
 *       spring-security-test ;</li>
 *   <li>RabbitTemplate simulé : aucune connexion à RabbitMQ.</li>
 * </ul>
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
