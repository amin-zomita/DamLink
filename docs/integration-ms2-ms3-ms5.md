# Intégration MS2, MS3 et MS5 dans DamLink

Cette copie réunit les services fournis dans `ms2-ms3-ms5.zip` avec le dépôt qui contient déjà l’infrastructure, MS4 Stock et MS7 Géo-urgence. Les configurations partagées de la branche DamLink principale ont été conservées ; aucun snapshot complet n’a remplacé le dépôt.

## Contenu ajouté

- `services/collection-service` — MS2, avec wrapper Maven ajouté depuis le modèle commun, README et contrat API.
- `services/lab-service` — MS3, code, tests, wrapper Maven, README et contrat API.
- `services/transfusion-service` — MS5, code, tests, wrapper Maven, README et contrat API.
- Les contrats communs `events.md` sont actualisés ; les configurations centralisées propres à MS3/MS5 protègent les détails Actuator.

Les routes Gateway des trois services étaient déjà présentes dans la copie de base et ont été conservées. Les rôles Keycloak nécessaires (dont `COLLECTION_AGENT`, `LAB_TECHNICIAN`, `HOSPITAL` et `ADMIN`) et le claim `hospital_id` sont déjà configurés dans le dépôt.

## Corrections de compatibilité incluses

1. **MS2 → MS3 (`donation.collected`)** : le snapshot MS2 envoyait auparavant un message plat avec `eventType`, tandis que MS3 attend une enveloppe DamLink (`eventId`, `type`, `version`, `occurredAt`, `source`, `payload`). MS2 émet maintenant cette enveloppe, avec le payload (`donationId`, `bagCode`, `donorId`, `bloodGroup`, `collectedAt`) attendu par MS3, après commit de la transaction. Le test d’intégration MS2 vérifie ces champs.
2. **MS5 → MS4 (`transfusion.recorded`)** : le payload MS5 n’incluait pas `transfusedAt`, documenté dans le contrat commun. Le champ est maintenant transmis depuis l’entité persistée ; le champ `patientId`, non nécessaire au contrat de Stock, a été retiré de cet événement.
3. **Keycloak MS2** : l’issuer est harmonisé sur le port `8089` utilisé par le realm DamLink.
4. **MS3** : `dev` est un profil par défaut local (remplaçable par un profil explicite), les détails Actuator sont masqués et les métriques nécessitent une authentification.
5. **MS5** : les paramètres MySQL peuvent être surchargés avec `DAMLINK_DB_URL`, `DAMLINK_DB_USERNAME` et `DAMLINK_DB_PASSWORD`; les détails de santé sont masqués, également dans Config Server.

## Validation et limites

Les chemins de service et routes Gateway ont été vérifiés, les liens des documents ajoutés ont été contrôlés et `git diff --check` ne signale pas d’erreur de whitespace. Les tests Maven n’ont pas pu être exécutés dans l’environnement d’intégration : il ne contient pas `javac` (JDK), et l’exécution s’arrête au niveau de la compilation Java. Les tests doivent être lancés avec un JDK 17+ avant fusion :

```powershell
cd services\collection-service; .\mvnw.cmd test
cd ..\lab-service; .\mvnw.cmd test
cd ..\transfusion-service; .\mvnw.cmd test
```

Cette copie contient désormais les sources applicatives MS1 Donneurs. MS6 Qualité et le frontend Angular restent absents. Les intégrations réelles RabbitMQ, Keycloak, Eureka et MySQL doivent aussi être testées sur l’environnement d’équipe ; les événements n’ont pas d’Outbox, limite déjà relevée dans les services.
