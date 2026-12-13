# MS2 — Collectes (`collection-service`)

Port `8082` · Eureka `collection-service` · H2 fichier `./data/collection-service` · Java 17 / Spring Boot 3.5.6.

Le service gère les campagnes, sites, créneaux, rendez-vous et prélèvements. Le contrat HTTP est dans [`docs/contracts/collection-service.md`](../../docs/contracts/collection-service.md). La Gateway route campagnes, sites, rendez-vous et dons vers ce service.

## Démarrage

Depuis ce dossier : `./mvnw test`, puis `./mvnw spring-boot:run` (Windows : `mvnw.cmd`). Les tests d’intégration utilisent H2 et des doubles pour RabbitMQ et les appels Donneur. Pour l’intégration réelle, démarrer Eureka, Config Server, Keycloak (realm sur le port `8089`), RabbitMQ et MS1 Donneurs. La base H2 utilise un chemin relatif au répertoire de travail du service.

## Événement publié

Après l’enregistrement transactionnel d’un prélèvement, le service publie `donation.collected` dans `damlink.events`, avec l’enveloppe standard et le payload consommé par MS3. Voir [`docs/contracts/events.md`](../../docs/contracts/events.md). L’envoi intervient après commit ; aucun Outbox n’est configuré.
