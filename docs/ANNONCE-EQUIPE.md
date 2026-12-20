# Message à l'équipe — infrastructure v1 prête

> **Note du 18/12/2026.** Message déjà envoyé, conservé tel quel. Depuis : le projet compte **6 microservices** (MS6 retiré le 09/12), la Gateway a 7 routes (6 services et le modèle) et le guide est en **v1.3**. État actuel : [README racine](../README.md).

Bonjour à tous,

L'**infrastructure v1** de DamLink est livrée sur `develop` (tag **`infra-v1`**). Vous pouvez commencer la phase 0 de votre service.

## Ce qui est prêt

- **Eureka** (8761), **Config Server** (8888, dossier `config-repo/`), **Gateway** (8090) avec les routes de nos 7 services déjà déclarées.
- **Keycloak** (8089) : realm `damlink` scripté (`keycloak\setup-realm.cmd`), 7 rôles, 9 utilisateurs de démo (mot de passe `damlink123`, démo uniquement).
- **Modèle de service** `services/_template-service` : sécurité, erreurs Problem Details, Feign + Resilience4j, RabbitMQ (après commit, idempotence, DLQ), tests qui passent sans rien démarrer.
- **Collection Postman** `docs/postman/` (jetons des 9 utilisateurs + vérifications de la Gateway) et schéma de l'architecture `docs/architecture/infrastructure.md`.

## Accès

1. Acceptez l'invitation GitHub au dépôt `amin-zomita/DamLink`.
2. `git clone https://github.com/amin-zomita/DamLink.git` puis `git checkout develop`.
3. **Ne poussez jamais sur `main` ni sur `develop`** : elles sont protégées, toute modification passe par une PR avec 1 approbation.

## À lire, dans cet ordre

1. `GUIDE-DEVELOPPEMENT.md` (**v1.1**) — c'est la règle du projet.
2. La fiche de **votre** service dans `docs/architecture/conception-v2.md`.
3. `docs/contracts/_modele-contrat.md`, puis `events.md` et `demo-data.md`.
4. `services/_template-service/README.md`.

> **Nouveautés du guide v1.1**
> - Jamais de `src/test/resources/application.properties` : utiliser `application-test.properties` + `@ServiceIntegrationTest` ; lancer une fois `mvnw clean test`.
> - Fichiers `.properties` en ASCII pur : accents en `é`, `è`…
> - Services H2 : arrêt propre (Stop d'IntelliJ ou Ctrl+C, jamais kill) et *Working directory* = dossier du service.
> - Mauvais mot de passe Keycloak = **400** `invalid_grant` (norme OAuth2), pas 401.

## Installer et démarrer

Tout est dans le **README racine** : outils, ordre de démarrage, « Démarrer depuis un clone neuf », configurations IntelliJ, import Postman.

## Phase 0 — à rendre

- Écrire `docs/contracts/<service>.md` à partir du modèle, sur une branche **`feature/<msX>-contrat`** (ex. `feature/ms1-contrat`).
- Compléter dans `docs/contracts/events.md` le **payload des événements que vous produisez**.
- PR vers `develop`, relue par le chef d'équipe et un membre. **Aucun code avant validation du contrat.**
- **Date limite : [à compléter par Amin]**

## Phase 1 — ensuite

Copier `services/_template-service` vers `services/<service>` en suivant la section « Copier ce modèle » de son README, puis cocher la checklist phase 1.

## Règles Git

- Une branche par phase : `feature/<msX>-<sujet>`, créée depuis `develop`.
- Commits *Conventional Commits* en français : `feat(stock): réservation d'unités`.
- Tests verts (`mvnw test`) avant chaque push ; **aucun secret ni jeton** dans un fichier suivi (`keycloak\secrets.local.txt` et `*.local.*` sont ignorés).
- Fusionnez `develop` dans votre branche **chaque jour**.

## Questions

Infrastructure, Keycloak, Gateway, guide et contrats : Amin (chef d'équipe et coordinateur infra), sur le groupe de l'équipe ou par une *issue* GitHub. Une règle du guide ne vous convient pas ? On en parle en équipe et on met à jour le guide, on ne la contourne pas.

Bon courage à tous !
Amin
