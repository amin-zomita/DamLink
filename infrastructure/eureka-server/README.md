# eureka-server — annuaire des services

Responsable : Amin (coordinateur infra) · Port : **8761** · Package : `com.damlink.eureka`

## Rôle
Annuaire Spring Cloud Netflix Eureka de DamLink. Les microservices MS1 à MS7, le Config Server et la Gateway s'y inscrivent ; la Gateway y résout les URI `lb://<nom-du-service>`.

## Lancer
Premier composant Spring à démarrer (guide §19.1), avant `config-server` :

```bash
cd infrastructure/eureka-server
./mvnw spring-boot:run        # PowerShell : .\mvnw.cmd spring-boot:run
```

Tableau de bord : http://localhost:8761 · registre JSON : `curl.exe -H "Accept: application/json" http://localhost:8761/eureka/apps`.
IntelliJ : configuration Run « eureka-server :8761 ».

## Choix
- **Standalone** : un seul nœud, il ne s'inscrit pas lui-même et ne lit pas de registre distant (`register-with-eureka=false`, `fetch-registry=false`).
- N'importe pas le Config Server : il démarre avant lui.
- Tests (`./mvnw test`) : test de contexte. Le profil de test garde le mode standalone au lieu de `eureka.client.enabled=false`, qui retirerait le bean `ApplicationInfoManager` nécessaire au serveur (écart assumé au guide §13.2).
- Wrapper Maven 3.9.16 (scripts repris de l'atelier).
