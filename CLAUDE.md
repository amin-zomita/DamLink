# DamLink — consignes permanentes pour Claude

Mini-projet AWD MT-41 : réseau de don de sang et de gestion des poches. Équipe de 6, chef d'équipe et coordinateur de l'infrastructure : Amin (responsable de MS4 Stock).
Ce fichier est chargé automatiquement à chaque session. Il résume les règles ; le détail fait foi dans les documents ci-dessous.

## Documents de référence (à lire avant toute phase)
- `GUIDE-DEVELOPPEMENT.md` : conventions, structure, sécurité, Feign, RabbitMQ, tests, phases, annexes de code A1–A9. **C'est la règle du projet.**
- `docs/architecture/conception-v2.md` : fiches fonctionnelles MS1–MS7, événements, résilience (la version en ligne fait foi en cas d'écart).
- `docs/contracts/<service>.md` et `docs/contracts/events.md` : contrats publiés. On code contre le contrat ; on ne le change pas en silence.
- `services/_template-service/README.md` : comment créer un service à partir du modèle.

## Repères
| Composant | Port | Nom Eureka / remarque |
|---|---|---|
| eureka-server | 8761 | — |
| config-server | 8888 | profil native, lit `config-repo/` |
| gateway-service | 8090 | seul point d'entrée : `http://localhost:8090/api/v1/...` |
| Keycloak 26 | 8089 | realm `damlink`, 7 rôles de realm, `C:\tools\keycloak-26.8.2` |
| RabbitMQ | 5672 / 15672 | exchange topic `damlink.events`, DLX `damlink.events.dlx` |
| MS1 donor-service · MS2 collection-service · MS3 lab-service | 8081 · 8082 · 8083 | H2 fichier |
| MS4 stock-service · MS5 transfusion-service | 8084 · 8085 | MySQL (XAMPP, root sans mot de passe) |
| MS6 quality-service | 8086 | MongoDB |
| MS7 geo-service | 8087 | PostgreSQL + PostGIS |
| _template-service (vérifications uniquement) | 8099 | template-service |

Stack : Java 17 (Temurin), Spring Boot **3.5.6** (jamais 4.x), Spring Cloud **2025.0.0**, Maven wrapper, un projet Maven indépendant par service, pas de pom parent.
Poste : Windows 11, IntelliJ (Maven home = Bundled), pas de Docker. Ateliers d'Amin en **lecture seule** comme référence : `%USERPROFILE%\Desktop\workshopWEB\microservices\`.

## Règles à respecter dans chaque session
1. Une base par service ; référence par identifiant, jamais de `@ManyToOne` vers une donnée d'un autre service.
2. Contrat d'abord : pas de code d'un service sans `docs/contracts/<service>.md` validé.
3. Package `com.damlink.<module>` et structure §5.1 du guide ; DTO en records ; injection par constructeur ; SLF4J ; aucune entité exposée.
4. Erreurs au format Problem Details avec un `code` stable ; 401/403 ne deviennent jamais 503 ; une erreur métier n'est jamais 500.
5. Sécurité : resource server Keycloak, rôles de realm via `KeycloakRealmRoleConverter`, `@PreAuthorize` sur chaque méthode de contrôleur, contrôle de propriété dans le service (`sub`, `hospital_id`).
6. Feign par nom Eureka, jeton relayé, Resilience4j avec repli défini ; un consommateur RabbitMQ n'appelle jamais un autre service.
7. Événements : enveloppe commune, publication après commit, consommateurs idempotents (`processed_events`), 3 tentatives puis DLQ.
8. `mvnw test` doit passer sans aucun autre service démarré (profil de test du guide §13.2).

## Façon de travailler
- Une phase = une session = un commit local `type(module): message en français` (Conventional Commits). Avancer en continu dans la phase ; tests et vérifications **en fin de phase** ; ne s'arrêter que si une décision importante n'est couverte ni par le guide ni par le contrat.
- Preuves dans `docs/verification/<service>/` : codes HTTP, JSON, extraits de logs. **Jamais de jeton, de secret ni de mot de passe** dans un fichier suivi par git (`*.local.*`, `secrets.local.txt` sont ignorés).
- **Ne jamais pousser** ni fusionner : Amin relit le rapport, pousse et ouvre la PR.
- Aucune commande de suppression avec des variables ou des jokers larges : chemins littéraux uniquement. Ne jamais modifier les dossiers des ateliers.
- Windows : accents des `.properties` en `\u00e9` ; avec curl, envoyer le JSON depuis un fichier UTF-8 (`--data-binary @fichier.json`) ; jetons Keycloak de courte durée, en régénérer en cas de 401.
- Arrêter à la fin de la phase les services démarrés pour les vérifications.
- Rapport final : fichiers créés ou modifiés, résultats des tests et des vérifications, problèmes, écarts au contrat ou au guide, ce qu'Amin doit faire à la main.
- Identifiants en anglais ; README, commentaires, commits et documentation en français.
