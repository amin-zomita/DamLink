#!/usr/bin/env bash
# =============================================================================
#  DamLink (lot D) : verification de la pile Docker, via la Gateway uniquement.
#  Equivalent Linux de docker/verifier-pile.ps1 (GitHub Codespaces, Linux).
#  Usage, a la racine du depot, pile demarree (docker compose up -d --build) :
#    bash docker/verifier-pile.sh
#    bash docker/verifier-pile.sh --persistance
#    bash docker/verifier-pile.sh --rapport <fichier>
#  Controles :
#    1. conteneurs : les 13 "running" et "healthy" ;
#    2. Eureka : les 8 applications UP ;
#    3. securite via la Gateway (matrice du lot B6) : 401 sans jeton, 403 mauvais
#       role, 200 bon role, pour chaque service, avec des jetons Keycloak reels ;
#    4. RabbitMQ : 10 files avec consommateur, DLQ vides ;
#    5. (--persistance) arret propre des H2, puis donnees conservees apres
#       "docker compose down" et "up" (MS1, MS2, MS4, MS7, realm Keycloak).
#  Preuve : docs/verification/integration/D-verification.txt (ou --rapport).
#  Code de sortie : nombre de controles en echec.
# =============================================================================
set -uo pipefail
PERSISTANCE=0
RAPPORT='docs/verification/integration/D-verification.txt'
while [ $# -gt 0 ]; do
    case "$1" in
        --persistance) PERSISTANCE=1 ;;
        --rapport) RAPPORT="$2"; shift ;;
        *) echo "Option inconnue : $1 (attendu : --persistance, --rapport <fichier>)" >&2; exit 2 ;;
    esac
    shift
done
# shellcheck source=docker/commun-docker.sh
. "$(dirname "${BASH_SOURCE[0]}")/commun-docker.sh"

ATTENDUS=(mariadb postgres rabbitmq keycloak eureka-server config-server gateway-service
          donor-service collection-service lab-service stock-service transfusion-service geo-service)
APPS=(GATEWAY-SERVICE CONFIG-SERVER DONOR-SERVICE COLLECTION-SERVICE LAB-SERVICE STOCK-SERVICE TRANSFUSION-SERVICE GEO-SERVICE)

# "service etat sante" par ligne ; accepte un tableau JSON ou du JSON par ligne.
etat_conteneurs() {
    docker compose ps --all --format json 2>/dev/null |
        jq -rs 'if length > 0 and (.[0] | type) == "array" then .[0] else . end | .[] | "\(.Service) \(.State) \(.Health // "")"'
}

pile_prete() {
    local prets
    prets=$(etat_conteneurs | awk '$2 == "running" && $3 == "healthy" {print $1}')
    for s in "${ATTENDUS[@]}"; do grep -qx "$s" <<<"$prets" || return 1; done
}

# attendre_pile <secondes> : T = secondes d'attente, -1 si delai depasse.
attendre_pile() {
    local debut
    debut=$(date +%s)
    while [ $(( $(date +%s) - debut )) -lt "$1" ]; do
        if pile_prete; then T=$(( $(date +%s) - debut )); return 0; fi
        sleep 5
    done
    T=-1
    return 1
}

eureka_complet() { [ "$(eureka_up | wc -l)" -ge 8 ]; }

# total : nombre d'elements d'une page dans $R. MS4 et MS7 suivent le format Spring Data
# VIA_DTO { "content": [], "page": { "totalElements": n } } ; MS1 renvoie PageImpl,
# avec totalElements a la racine (docs/contracts/donor-service.md). Vide si absent.
total() { jr '(.page.totalElements // .totalElements) // empty'; }
nombre() { [[ "${1:-}" =~ ^[0-9]+$ ]]; }
# meme_total <avant> <apres> : deux nombres egaux (null ou vide = echec, jamais "null = null").
meme_total() { nombre "$1" && nombre "$2" && [ "$1" = "$2" ]; }

# controler_arret_propre <service> <depuis> : apres "docker compose stop", le journal du
# conteneur depuis l'instant de l'arret contient "Graceful shutdown complete" et la JVM
# n'a pas ete tuee (code 137 = SIGKILL apres le delai de grace ; 143 = SIGTERM traite).
# En cas d'echec, les dernieres lignes utiles du journal vont dans la preuve.
controler_arret_propre() {
    local s="$1" depuis="$2" id sortie journal
    id=$(docker compose ps -aq "$s" 2>/dev/null | head -n 1)
    sortie=$(docker inspect -f '{{.State.ExitCode}}' "$id" 2>/dev/null || echo '?')
    journal=$(docker compose logs --no-log-prefix --since "$depuis" "$s" 2>&1)
    if grep -q 'Graceful shutdown complete' <<<"$journal" && [ "$sortie" != 137 ]; then
        verifier "$s (H2) : arret propre, 'Graceful shutdown complete' dans le journal" 1 "code de sortie $sortie"
    else
        verifier "$s (H2) : arret propre, 'Graceful shutdown complete' dans le journal" 0 "code de sortie $sortie ; $(wc -l <<<"$journal") lignes depuis l'arret"
        while IFS= read -r l; do noter "      | ${l:0:200}"; done < <(grep -E 'shutdown|Shutting|ERROR|WARN|Exception|Stopping|Closing' <<<"$journal" | tail -n 12)
    fi
}

noter_entete 'verification de la pile Docker'

# --- 1. Conteneurs ---------------------------------------------------------------
noter '== 1. Conteneurs (docker compose ps)'
attendre_pile 600
if [ "$T" -ge 0 ]; then verifier '13 conteneurs running et healthy' 1 "prets apres $T s d'attente"
else verifier '13 conteneurs running et healthy' 0 'delai de 600 s depasse'; fi
ETAT=$(etat_conteneurs)
for s in "${ATTENDUS[@]}"; do
    ligne=$(awk -v s="$s" '$1 == s {print $2, $3}' <<<"$ETAT")
    noter "$(printf '    %-20s %s' "$s" "${ligne:-absent}")"
done
noter ''

# --- 2. Eureka ---------------------------------------------------------------------
noter '== 2. Eureka (http://localhost:8761/eureka/apps)'
attendre 120 eureka_complet || true
UP=$(eureka_up)
for a in "${APPS[@]}"; do verifier "Eureka : $a UP" "$(vrai grep -qx "$a" <<<"$UP")"; done
noter ''

# --- 3. Securite via la Gateway (matrice B6) -----------------------------------------
noter '== 3. Securite via la Gateway (sans jeton / mauvais role / bon role), jetons du Keycloak Docker'
# service | chemin | mauvais role (- : aucun) | bon role
MATRICE=(
    'MS1|/donors/me|hospital1|donor1'
    'MS1|/donors?size=5|donor1|agent1'
    'MS2|/campaigns|-|donor1'
    'MS2|/sites|-|agent1'
    'MS3|/analyses?size=5|donor1|lab1'
    'MS4|/units?size=1|hospital1|stock1'
    'MS4|/units/summary?centerId=1|donor1|stock1'
    'MS5|/hospitals/1|donor1|hospital1'
    'MS5|/patients/1/transfusions|stock1|hospital1'
    'MS7|/geo/alerts?size=1|donor1|stock1'
    'MS7|/geo/alerts/me|stock1|donor1'
)
for m in "${MATRICE[@]}"; do
    IFS='|' read -r ms chemin mauvais bon <<<"$m"
    code GET "$chemin"
    verifier "$ms GET $chemin sans jeton -> 401" "$(vrai [ "$C" = 401 ])" "recu $C"
    if [ "$mauvais" != '-' ]; then
        code GET "$chemin" "$mauvais"
        verifier "$ms GET $chemin [$mauvais] -> 403" "$(vrai [ "$C" = 403 ])" "recu $C"
    fi
    code GET "$chemin" "$bon"
    if [ "$chemin" = '/patients/1/transfusions' ] && [ "$C" = 404 ]; then
        # Avant le scenario, le patient 1 n'existe pas : le 404 metier PATIENT_NOT_FOUND vient du
        # service, donc la Gateway et la securite ont laisse passer le bon role. Accepte, et dit tel quel.
        verifier "$ms GET $chemin [$bon] -> 404 accepte : acces autorise, patient 1 pas encore cree" "$(vrai [ "$(jr '.code')" = PATIENT_NOT_FOUND ])" "recu $C, code=$(jr '.code')"
    else
        verifier "$ms GET $chemin [$bon] -> 200" "$(vrai [ "$C" = 200 ])" "recu $C"
    fi
done
noter ''

# --- 4. RabbitMQ -------------------------------------------------------------------
noter '== 4. RabbitMQ (console http://localhost:15673, identifiants de .env)'
FILES=$(files_rabbit)
while IFS= read -r l; do noter "$l"; done < <(jq -r '.[] | select(.name | endswith(".dlq") | not) | "    \(.name)  messages=\(.messages) consommateurs=\(.consumers)"' <<<"$FILES" | sort)
NB=$(jq '[.[] | select(.name | endswith(".dlq") | not)] | length' <<<"$FILES")
SANS=$(jq '[.[] | select((.name | endswith(".dlq") | not) and .consumers < 1)] | length' <<<"$FILES")
NDLQ=$(jq '[.[] | select(.name | endswith(".dlq"))] | length' <<<"$FILES")
PLEINES=$(jq '[.[] | select((.name | endswith(".dlq")) and .messages > 0)] | length' <<<"$FILES")
verifier '10 files metier' "$(vrai [ "$NB" = 10 ])" "trouvees $NB"
verifier 'chaque file a au moins un consommateur' "$(vrai [ "$SANS" = 0 ])"
verifier 'DLQ vides' "$(vrai [ "$PLEINES" = 0 ])" "$NDLQ DLQ"
noter ''

# --- 5. Persistance ----------------------------------------------------------------
if [ "$PERSISTANCE" = 1 ]; then
    noter '== 5. Persistance : docker compose stop puis down (sans -v), puis docker compose up -d'
    NOM_SITE="Site persistance $(date +%H%M%S)"
    code POST /sites admin1 "$(jq -nc --arg n "$NOM_SITE" '{name: $n, address: "Rue du test", city: "Tunis", latitude: 36.80, longitude: 10.18}')"
    verifier "MS2 (H2) : site '$NOM_SITE' cree" "$(vrai [ "$C" = 201 ])" "recu $C"
    code GET '/units?size=1' stock1;      UNITES=$(total)
    code GET '/geo/alerts?size=1' stock1; ALERTES=$(total)
    code GET '/donors?size=1' agent1;     DONNEURS=$(total)
    verifier 'totaux releves avant arret (nombres, ni null ni vides)' \
        "$(nombre "$UNITES" && nombre "$ALERTES" && nombre "$DONNEURS"; ok)" "unites MS4 = ${UNITES:-vide} ; alertes MS7 = ${ALERTES:-vide} ; donneurs MS1 = ${DONNEURS:-vide}"

    # stop d'abord (SIGTERM, 40 s de grace : stop_grace_period du compose), puis lecture des
    # journaux et des codes de sortie AVANT down, qui supprime les conteneurs.
    DEPUIS=$(date -u -d '-2 seconds' +%Y-%m-%dT%H:%M:%SZ)
    docker compose stop >/dev/null 2>&1; rc=$?
    verifier 'docker compose stop' "$(vrai [ "$rc" = 0 ])"
    for h2 in donor-service collection-service lab-service; do
        controler_arret_propre "$h2" "$DEPUIS"
    done
    docker compose down >/dev/null 2>&1; rc=$?
    verifier 'docker compose down (volumes conserves)' "$(vrai [ "$rc" = 0 ])"
    JETON=()
    docker compose up -d >/dev/null 2>&1; rc=$?
    verifier 'docker compose up -d' "$(vrai [ "$rc" = 0 ])"
    attendre_pile 600
    verifier 'pile de nouveau healthy' "$(vrai [ "$T" -ge 0 ])" "apres $T s"
    attendre 120 eureka_complet || true
    verifier '8 applications UP dans Eureka' "$(vrai eureka_complet)" "$(eureka_up | wc -l) UP"

    verifier 'Keycloak : realm conserve, jeton obtenu apres redemarrage' "$(vrai auth admin1)"
    code GET /sites agent1
    # GET /sites : liste simple (contrat MS2) ; une page Spring est aussi acceptee.
    N=$(jr '(if type == "array" then . else .content end) | map(select(.name == $n)) | length' --arg n "$NOM_SITE")
    verifier "MS2 (H2, volume collection-data) : site '$NOM_SITE' toujours present" "$(vrai [ "$N" = 1 ])"
    code GET '/units?size=1' stock1; N=$(total)
    verifier "MS4 (MariaDB, volume mariadb-data) : meme nombre d'unites, sans doublon du jeu de demo" "$(meme_total "$UNITES" "$N"; ok)" "avant : ${UNITES:-vide} ; apres : ${N:-vide}"
    code GET '/geo/alerts?size=1' stock1; N=$(total)
    verifier 'MS7 (PostgreSQL, volume postgres-data) : alertes conservees' "$(meme_total "$ALERTES" "$N"; ok)" "avant : ${ALERTES:-vide} ; apres : ${N:-vide}"
    code GET '/donors?size=1' agent1; N=$(total)
    verifier 'MS1 (H2, volume donor-data) : donneurs conserves' "$(meme_total "$DONNEURS" "$N"; ok)" "avant : ${DONNEURS:-vide} ; apres : ${N:-vide}"
    noter ''
fi

ecrire_preuve "$RAPPORT"
exit "$ECHECS"
