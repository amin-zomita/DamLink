# syntax=docker/dockerfile:1
# =============================================================================
#  DamLink - modele de service (verifications) (template-service), port 8099
#  Meme logique que l'atelier Docker (FROM / EXPOSE / copie du jar / ENTRYPOINT),
#  en deux etapes : le jar est construit DANS Docker (aucun JDK ni .jar requis
#  sur le poste), puis seul le jar est copie dans une image d'execution legere.
#  Construction seule : docker build -t damlink/template-service:1.0 .
#  Avec toute la pile : docker compose build template-service (racine du depot)
# =============================================================================

# ---- Etape 1 : construction du jar (Maven + JDK 17) -------------------------
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY pom.xml .
COPY src ./src
# Le cache ~/.m2 est partage entre les builds (BuildKit) : les dependances ne
# sont telechargees qu'une fois. sharing=locked : un seul build Maven a la fois
# dans ce cache (pas d'ecriture concurrente quand Compose construit les 10
# images en parallele). Jusqu'a 3 essais si le reseau coupe un telechargement :
# ce qui est deja recu reste en cache. Les tests sont lances hors Docker
# (mvnw clean test), comme le demande la regle de validation des lots :
# maven.test.skip evite meme de les compiler ici.
RUN --mount=type=cache,target=/root/.m2,sharing=locked \
    for essai in 1 2 3; do \
      mvn -B -q -Dmaven.test.skip=true package && break; \
      echo "Echec de mvn package (essai $essai), nouvel essai"; sleep 5; \
    done \
 && cp target/*.jar /build/app.jar

# ---- Etape 2 : image d'execution (JRE 17 seul) ------------------------------
FROM eclipse-temurin:17-jre-alpine
LABEL org.opencontainers.image.title="damlink-template-service" \
      org.opencontainers.image.description="DamLink - modele de service (verifications)" \
      org.opencontainers.image.source="https://github.com/amin-zomita/DamLink"
# Utilisateur sans privileges ; /app/data : fichiers H2 (MS1, MS2, MS3, modele) dans un volume.
RUN addgroup -S damlink && adduser -S -G damlink damlink \
 && mkdir -p /app/data && chown -R damlink:damlink /app
WORKDIR /app
COPY --from=build --chown=damlink:damlink /build/app.jar app.jar
USER damlink
EXPOSE 8099
# Tas JVM = 65 % de la limite memoire du conteneur (768 Mo dans le compose) : le
# reste sert au metaspace, aux threads et aux tampons. Surchargeable par JAVA_OPTS.
ENV JAVA_OPTS="-XX:MaxRAMPercentage=65 -XX:+ExitOnOutOfMemoryError"
HEALTHCHECK --interval=10s --timeout=5s --start-period=120s --retries=12 \
  CMD wget -q -O /dev/null http://localhost:8099/actuator/health || exit 1
# exec : java devient le processus 1 et recoit SIGTERM (arret propre de
# Spring, indispensable pour les bases H2).
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
