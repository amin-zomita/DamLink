# Intégration MS2, MS3 et MS5 dans DamLink

> **Document historique** (rapport du 11/12/2026, encadré ajouté le 18/12/2026). Il décrit l'intégration initiale des sources, pas l'état actuel. Ce qui a changé depuis :
> - **Tests** : ils n'avaient pas pu être exécutés dans l'environnement d'intégration (pas de JDK). Ils s'exécutent et passent depuis l'audit ; résultats dans [verification/integration/](verification/integration/).
> - **Vérifications réelles** : RabbitMQ, Keycloak, Eureka, MySQL et la Gateway ont été testés ensemble aux lots B1 à B7a (mêmes preuves).
> - **MS1** publie `donor.*` et consomme `donation.collected` et `bag.rejected` (lot B4).
> - **MS2 → MS1** : le `donorId` vient de `GET /donors/me/eligibility` (lot B1) ; code de poche `DL-AAAA-NNNNNN` (lot B5).
> - **MS5 → MS4** : données lues avec les noms du contrat de MS4 (lot B2) ; toute réponse 4xx est relayée (lot B7a). La trace est passée à `/api/v1/transfusions/units/{code}/trace` (lot B3).
> - **Actuator** : `health` et `info` publics, le reste réservé à `ADMIN` (lots B7a et B7b).
> - **MS6** est retiré du périmètre ; le frontend n'est pas développé.
>
> État actuel : [pilotage/ETAT-PROJET.md](pilotage/ETAT-PROJET.md).

L'intégration a réuni les services fournis dans `ms2-ms3-ms5.zip` avec le dépôt qui contenait déjà l’infrastructure, MS4 Stock et MS7 Géo-urgence. Les configurations partagées de la branche DamLink principale ont été conservées ; aucun snapshot complet n’a remplacé le dépôt.

## Contenu ajouté

- `services/collection-service` — MS2, avec wrapper Maven ajouté depuis le modèle commun, README et contrat API.
- `services/lab-service` — MS3, code, tests, wrapper Maven, README et contrat API.
- `services/transfusion-service` — MS5, code, tests, wrapper Maven, README et contrat API.
- Le catalogue commun `events.md` a été actualisé ; les configurations centralisées propres à MS3 et MS5 protégeaient alors les détails Actuator.

Les routes Gateway des trois services étaient déjà présentes dans la copie de base et ont été conservées (`/api/v1/slots/**` a été ajoutée au lot B3). Les rôles Keycloak nécessaires (dont `COLLECTION_AGENT`, `LAB_TECHNICIAN`, `HOSPITAL` et `ADMIN`) et le claim `hospital_id` étaient déjà configurés dans le dépôt.

## Corrections de compatibilité incluses

1. **MS2 → MS3 (`donation.collected`)** : le snapshot MS2 envoyait un message plat avec `eventType`, tandis que MS3 attendait une enveloppe DamLink (`eventId`, `type`, `version`, `occurredAt`, `source`, `payload`). MS2 émet depuis cette enveloppe, avec le payload (`donationId`, `bagCode`, `donorId`, `bloodGroup`, `collectedAt`) attendu par MS3, après commit de la transaction.
2. **MS5 → MS4 (`transfusion.recorded`)** : le payload MS5 n’incluait pas `transfusedAt`, documenté dans le contrat commun. Le champ est transmis depuis l’entité persistée ; le champ `patientId`, non nécessaire au contrat de Stock, a été retiré de cet événement.
3. **Keycloak MS2** : l’issuer a été harmonisé sur le port `8089` utilisé par le realm DamLink.
4. **MS3** : `dev` est le profil par défaut local (remplaçable par un profil explicite). Les détails de santé étaient masqués et les métriques demandaient une authentification ; aujourd'hui la configuration commune affiche les détails de santé (`show-details=always`) et `metrics` exige le rôle `ADMIN`.
5. **MS5** : les paramètres MySQL peuvent être surchargés avec `DAMLINK_DB_URL`, `DAMLINK_DB_USERNAME` et `DAMLINK_DB_PASSWORD`. Les détails de santé étaient masqués ; la configuration commune s'applique désormais, comme pour MS3.

## Validation et limites (au 11/12/2026)

Les chemins de service et routes Gateway ont été vérifiés, les liens des documents ajoutés ont été contrôlés et `git diff --check` ne signalait pas d’erreur de whitespace. Les tests Maven n’avaient pas pu être exécutés dans l’environnement d’intégration, qui ne contenait pas `javac`. Ils s'exécutent aujourd'hui avec un JDK 17, depuis chaque dossier de service :

```powershell
.\mvnw.cmd clean test
```

Limite toujours valable : les événements n’ont pas d’Outbox. Si RabbitMQ est arrêté au moment de la publication, l'événement est journalisé en erreur et perdu, la donnée métier reste enregistrée.
