# donor-service — MS1 Donneurs

Service responsable des profils de donneurs, de leur éligibilité et des ajournements.

## Configuration

- Port : `8081`
- Nom Eureka : `DONOR-SERVICE` / `donor-service`
- Base dédiée : H2 fichier `./data/donor-service`
- Config Server : `http://localhost:8888`
- Keycloak issuer : `http://localhost:8089/realms/damlink`
- RabbitMQ : `localhost:5672`, exchange `damlink.events`
- Paramètres centralisés (`config-repo/donor-service.properties`) :
  - `damlink.donor.min-days-between-donations=56` : délai minimal entre deux dons, en jours ;
  - `damlink.donor.rejection-deferral-days=180` : ajournement de précaution après le rejet d'une poche pour motif médical, en jours
- Paramètres locaux (`application.properties`) : `damlink.donor.eligibility-refresh.initial-delay=PT1M` et
  `damlink.donor.eligibility-refresh.fixed-delay=PT1H`, rythme du contrôle périodique de l'éligibilité

Les dates métier sont calculées dans le fuseau `Africa/Tunis`.

Le service ne se connecte pas aux bases MySQL de MS4 ou MS5.

## API principale

Toutes les routes sont exposées par la Gateway sous `/api/v1/donors` :

- `POST /donors` — inscription d’un donneur ;
- `GET /donors/me` — profil du donneur connecté ;
- `PUT /donors/me` — mise à jour du profil du donneur connecté ;
- `GET /donors/me/eligibility` — éligibilité du donneur connecté ;
- `GET /donors` — recherche par groupe sanguin et ville ;
- `GET /donors/{id}/eligibility` — vérification d’éligibilité ;
- `POST /donors/{id}/deferrals` — ajout d’un ajournement ;
- `PUT /donors/{id}` — mise à jour ;
- `DELETE /donors/{id}` — suppression.

Les règles d’accès et les codes d’erreur sont détaillés dans [`docs/contracts/donor-service.md`](../../docs/contracts/donor-service.md).

## Tests

Depuis ce dossier, avec un JDK complet et Maven Wrapper :

```powershell
.\mvnw.cmd test
```

Les tests utilisent une base H2 en mémoire via `src/test/resources/application-test.properties`.

## Événements

Contrat : [`donor-service.md`](../../docs/contracts/donor-service.md) §4 et [`events.md`](../../docs/contracts/events.md) §4.

**Produits** (après commit, consommés par MS7) ; les trois portent l'état complet du donneur :

| Événement | Déclencheur |
|---|---|
| `donor.registered` | inscription |
| `donor.updated` | changement de groupe sanguin, de position ou de login Keycloak |
| `donor.eligibility.changed` | changement de `eligible` ou de `nextEligibleDate` : don, ajournement, poche rejetée, fin de délai ou d'ajournement |

Le dernier état d'éligibilité communiqué est gardé en base : rien n'est republié s'il n'a pas changé. Les données de démonstration et la suppression d'un donneur ne publient rien.

**Consommés** (idempotents par `eventId`, 3 tentatives puis `.dlq`) :

| File | Effet |
|---|---|
| `donor-service.donation.collected` | date du dernier don et délai avant le prochain |
| `donor-service.bag.rejected` | ajournement de précaution non permanent, pour tout rejet |

`transfusion.reaction.reported` **n'est pas consommé** : un consommateur n'appelle aucun service et MS5 ne connaît pas le donneur, l'événement ne permet donc pas de le retrouver. Après une réaction, un agent saisit l'ajournement (`POST /donors/{id}/deferrals`).
