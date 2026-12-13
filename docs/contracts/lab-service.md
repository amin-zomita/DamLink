# Contrat de service — MS3 Laboratoire (`lab-service`)

- **Port** : `8083` · **Nom Eureka** : `lab-service` · **Base** : H2 fichier `./data/lab-service`
- **Préfixe API** : `/api/v1/analyses` (direct) ; Gateway : `http://localhost:8090/api/v1/analyses`
- **Rôles** : `LAB_TECHNICIAN` pour les opérations de laboratoire ; `ADMIN` peut aussi créer manuellement une analyse.

## Responsabilités

Le laboratoire conserve les analyses et résultats biologiques associés au `bagCode`, sans posséder l’entité de poche. Il décide si la poche est qualifiée ou rejetée. Une seule analyse peut être créée par poche ; les analyses décidées ne sont plus modifiables. Une qualification n’est permise que lorsque les résultats sont complets et négatifs. L’entité utilise un verrou optimiste (`@Version`).

## API

| Méthode | URI | Rôle | Résultat principal |
|---|---|---|---|
| `GET` | `/api/v1/analyses?status={status}&page=0&size=20` | `LAB_TECHNICIAN` | Page filtrée d’analyses |
| `GET` | `/api/v1/analyses/{id}` | `LAB_TECHNICIAN` | Détail ou `404` |
| `POST` | `/api/v1/analyses` | `LAB_TECHNICIAN`, `ADMIN` | Création manuelle, `201`; doublon `409` |
| `PUT` | `/api/v1/analyses/{id}/results` | `LAB_TECHNICIAN` | Saisie/correction des résultats; entrée invalide `400`, analyse décidée `409` |
| `PATCH` | `/api/v1/analyses/{id}/decision` | `LAB_TECHNICIAN` | Décision `QUALIFIED` ou `REJECTED`; règles métier invalides `409` |

Les erreurs métier sont renvoyées au format Problem Details avec un champ `code` stable.

## Événements RabbitMQ

Échange topic durable : `damlink.events`; enveloppe partagée décrite dans [events.md](events.md). Les consommateurs sont idempotents via `processed_events`; la publication métier est déclenchée après commit.

| Sens | Événement | File | Effet |
|---|---|---|---|
| Consomme | `donation.collected` | `lab-service.donation.collected` | Crée une analyse `PENDING` à partir de `donationId`, `bagCode`, `donorId`, `bloodGroup`, `collectedAt` |
| Consomme | `transfusion.reaction.reported` | `lab-service.transfusion.reaction.reported` | Marque l’analyse de la poche pour réexamen |
| Produit | `bag.qualified` | consommé par `stock-service.bag.qualified` | Envoie les champs de qualification; les champs requis par MS4 sont `bagCode`, `donationId`, `bloodGroup`, `collectedAt`, `qualifiedAt` |
| Produit | `bag.rejected` | prévu pour MS1 | Motif de rejet et identifiants de traçabilité |

La configuration commune prévoit trois tentatives puis une dead-letter queue (DLQ). Il n’y a pas d’Outbox : un arrêt RabbitMQ après commit peut faire perdre une publication ; cette limite demeure à traiter pour une garantie de livraison durable.

## Démarrage et tests

Depuis `services/lab-service`, Java 17+ : `./mvnw test` (Windows : `mvnw.cmd test`) puis `./mvnw spring-boot:run`. Keycloak (8089), Eureka (8761), Config Server (8888) et RabbitMQ sont nécessaires pour une intégration complète ; le service peut démarrer localement sans ces dépendances. Le profil `dev` est le profil par défaut en local et charge des données de démonstration ; fournissez explicitement un profil non-`dev` dans les environnements partagés.
