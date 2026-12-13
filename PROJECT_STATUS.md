# PROJECT_STATUS — DamLink après intégration MS1

Date de mise à jour : 11/12/2026

## Contexte des fichiers reçus

Le fichier `pasted_content.txt` mentionne trois livrables (`DamLink.zip`, `MS1.zip` et un `PROJECT_STATUS.md`). Dans l’espace de travail, aucun `MS1.zip` séparé ni `PROJECT_STATUS.md` séparé n’a été fourni. En revanche, `DamLink.zip` contient une archive imbriquée `DamLink-feature-ms1-donor-service.zip`, qui a été utilisée comme source MS1. Le fichier de statut externe disponible dans l’archive était `PROJECTSTATUT.md`, vide.

## Services intégrés

- Infrastructure : Eureka Server, Config Server et Gateway.
- MS1 Donneurs : intégré dans `services/donor-service`.
- MS2 Collectes : présent.
- MS3 Laboratoire : présent.
- MS4 Stock : présent.
- MS5 Transfusion : présent.
- MS7 Géo-urgence : présent.
- MS6 Qualité : non présent, conformément à la décision documentée de retrait du périmètre, malgré des routes et un rôle Keycloak encore conservés pour compatibilité documentaire.
- Frontend Angular : non présent.

## Travaux réalisés

- Copie sélective du code source MS1 dans `services/donor-service`, sans écraser les autres services.
- Ajout du Maven Wrapper et du dossier `.mvn` depuis le template du dépôt.
- Configuration du port `8081`, du nom d’application `donor-service`, d’Eureka, du Config Server et de l’issuer Keycloak.
- Remplacement de la configuration MySQL fournie par MS1 par une base H2 fichier dédiée : `./data/donor-service`.
- Suppression de la dépendance runtime MySQL de MS1.
- Ajout d’une configuration de test H2 en mémoire dans `src/test/resources/application-test.properties`.
- Ajout du README du service et du contrat `docs/contracts/donor-service.md`.
- Mise à jour du README racine, du guide, du catalogue d’événements et de la documentation d’intégration MS2/MS3/MS5.
- Conservation des autres microservices et de l’infrastructure existante.

## API MS1 intégrée

- `POST /api/v1/donors`
- `GET /api/v1/donors/me`
- `GET /api/v1/donors`
- `GET /api/v1/donors/{id}/eligibility`
- `POST /api/v1/donors/{id}/deferrals`
- `PUT /api/v1/donors/{id}`
- `DELETE /api/v1/donors/{id}`

Les règles de propriété, rôles Keycloak, validation et erreurs Problem Details sont conservées et décrites dans `docs/contracts/donor-service.md`.

## Événements MS1 — limite restante

Les sources MS1 reçues ne contiennent aucun producteur ni consommateur RabbitMQ. Les événements suivants ne sont donc pas ajoutés artificiellement :

- produits : `donor.registered`, `donor.updated`, `donor.eligibility.changed` ;
- consommés : `donation.collected`, `bag.rejected`, `transfusion.reaction.reported`.

Les payloads proposés dans `docs/contracts/events.md` et `docs/contracts/geo-service.md` doivent être confirmés par l’équipe avant d’implémenter ces échanges. En conséquence, la synchronisation automatique MS1 → MS7 et les mises à jour de l’éligibilité déclenchées par les événements restent à faire.

## Validation réellement effectuée

### Vérifications réussies

- Inspection de la structure et des fichiers de `DamLink.zip`.
- Inspection de l’archive MS1 imbriquée et de ses sources.
- Vérification statique des routes Gateway et des endpoints MS1.
- Vérification statique des versions Spring Boot `3.5.6`, Spring Cloud `2025.0.0` et Java cible `17`.
- Vérification statique de l’absence de connexion MS1 aux bases MySQL de MS4/MS5 après intégration.
- Vérification statique des fichiers sensibles suivis par le projet.
- Validation XML de tous les `pom.xml`.
- Vérification de l’archive finale avec `unzip -t` : aucune erreur de compression.
- Permission exécutable restaurée pour `services/donor-service/mvnw`.

### Test Maven MS1

Le Maven Wrapper a été lancé après restauration de sa permission. Maven 3.9.16 a bien été téléchargé, mais le test n’a pas pu compiler le projet dans cet environnement, qui ne fournit pas `javac` et expose seulement un runtime OpenJDK 21. Résultat exact :

```text
mvnw_exit=1
[ERROR] Failed to execute goal org.apache.maven.plugins:maven-compiler-plugin:3.14.0:compile
[ERROR] Fatal error compiling: error: release version 17 not supported
```

Le test MS1 est donc **non exécuté jusqu’au bout** : aucun test n’est déclaré comme passé ou échoué. Le premier essai avant correction des permissions avait également retourné `bash: ./mvnw: Permission denied`.

À exécuter sur le poste cible Temurin JDK 17.0.18 :

```powershell
cd services\donor-service
.\mvnw.cmd clean test
```

Puis, si MS1 ou ses contrats sont modifiés :

```powershell
cd services\collection-service
.\mvnw.cmd test
cd ..\geo-service
.\mvnw.cmd test
```

### Fixture JSON non standard

La validation JSON statique trouve une seule exception préexistante : `docs/verification/stock-service/messages/invalid.json`. Ce fichier est nommé `invalid.json` et sert volontairement de message RabbitMQ invalide pour tester le rejet/DLQ ; il n’a pas été modifié.

## Nettoyage de l’archive finale

L’archive finale exclut `target/`, `.idea/`, `data/`, `*.local.*`, `.env`, les bases H2 et l’archive MS1 imbriquée. Les bases locales MySQL de l’utilisateur n’ont pas été touchées.

## Points nécessitant une décision d’équipe

1. Confirmer les payloads des événements MS1 proposés dans `events.md` et `geo-service.md`.
2. Décider si MS6 est définitivement supprimé, puis retirer ses routes Gateway et son rôle Keycloak, ou le réactiver avec une implémentation complète.
3. Confirmer le responsable fonctionnel de MS1.
4. Décider si les utilisateurs de démonstration MS1 doivent être liés au claim `sub` réel de Keycloak ou conservés comme données de démonstration indépendantes.
