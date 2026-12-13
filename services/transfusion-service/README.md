# MS5 — Transfusion (`transfusion-service`)

Port `8085` · Eureka `transfusion-service` · MySQL `damlink_transfusion` · Java 17 / Spring Boot 3.5.6.

Ce service gère les hôpitaux, patients anonymisés, transfusions, réactions indésirables et la traçabilité des unités. Le contrat HTTP est dans [`docs/contracts/transfusion-service.md`](../../docs/contracts/transfusion-service.md), et le format événementiel commun dans [`docs/contracts/events.md`](../../docs/contracts/events.md).

## Démarrage local

Démarrer MySQL (par défaut XAMPP, base locale), puis depuis ce dossier `./mvnw test` et `./mvnw spring-boot:run` (Windows : `mvnw.cmd`). Les valeurs locales par défaut visent MySQL sur `localhost:3306`, utilisateur `root`, mot de passe vide. Pour les remplacer, définir `DAMLINK_DB_URL`, `DAMLINK_DB_USERNAME` et `DAMLINK_DB_PASSWORD` dans l’environnement, sans inscrire de secret au dépôt. `spring.jpa.hibernate.ddl-auto=update` est conservé pour le développement local, pas comme stratégie de migration de production.

Pour l’intégration métier, MS4 Stock doit être disponible : MS5 vérifie synchroniquement l’état et l’hôpital de livraison de l’unité. Keycloak (8089), Eureka (8761), Config Server (8888) et RabbitMQ (5672) complètent la pile. MS5 publie `transfusion.recorded` et `transfusion.reaction.reported` après commit ; aucun Outbox n’est configuré.
