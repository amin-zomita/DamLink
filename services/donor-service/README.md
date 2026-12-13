# donor-service — MS1 Donneurs

Service responsable des profils de donneurs, de leur éligibilité et des ajournements.

## Configuration

- Port : `8081`
- Nom Eureka : `DONOR-SERVICE` / `donor-service`
- Base dédiée : H2 fichier `./data/donor-service`
- Config Server : `http://localhost:8888`
- Keycloak issuer : `http://localhost:8089/realms/damlink`
- Paramètre centralisé : `damlink.donor.min-days-between-donations=56`

Le service ne se connecte pas aux bases MySQL de MS4 ou MS5.

## API principale

Toutes les routes sont exposées par la Gateway sous `/api/v1/donors` :

- `POST /donors` — inscription d’un donneur ;
- `GET /donors/me` — profil du donneur connecté ;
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

La version MS1 fournie dans l’archive ne contient pas encore de producteur/consommateur RabbitMQ. Les événements `donor.registered`, `donor.updated`, `donor.eligibility.changed`, `donation.collected`, `bag.rejected` et `transfusion.reaction.reported` restent donc à implémenter après validation des payloads et des responsabilités dans `docs/contracts/events.md`.
