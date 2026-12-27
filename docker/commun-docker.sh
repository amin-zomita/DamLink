#!/usr/bin/env bash
# =============================================================================
#  DamLink (lot D) : fonctions communes aux scripts Linux de verification
#  Docker (equivalent de docker/commun-docker.ps1). Charge par
#  docker/verifier-pile.sh et docker/scenario-demo.sh (source).
#  - lit .env EN MEMOIRE (secret client, identifiants RabbitMQ) : rien n'est
#    affiche, ecrit ni passe en argument de commande (jetons et mots de passe
#    transmis a curl par descripteur, invisibles dans "ps") ;
#  - auth / code : equivalents de Auth et Code de docs/demo/terminal-demo.ps1 ;
#    apres "code", $C contient le code HTTP et $R le corps (JSON) ;
#  - noter / verifier / ecrire_preuve : journal OK/KO, sans jeton ni secret.
#  Outils requis : bash 4+, curl, jq, docker compose.
# =============================================================================
RACINE_DEPOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$RACINE_DEPOT" || exit 2

for outil in curl jq docker; do
    command -v "$outil" >/dev/null 2>&1 || { echo "Outil manquant : $outil (sudo apt-get install -y $outil)" >&2; exit 2; }
done
[ -f .env ] || { echo ".env absent : lancer d'abord bash docker/init-env.sh" >&2; exit 2; }

declare -A ENVV=()
while IFS= read -r ligne || [ -n "$ligne" ]; do
    ligne="${ligne%$'\r'}"
    if [[ "$ligne" =~ ^([A-Z_]+)=(.*)$ ]]; then ENVV["${BASH_REMATCH[1]}"]="${BASH_REMATCH[2]}"; fi
done < .env

API='http://localhost:8090/api/v1'
KEYCLOAK_TOKEN='http://localhost:8089/realms/damlink/protocol/openid-connect/token'
# Les conteneurs sont a l'heure de Tunis (TZ du compose) : les dates attendues aussi.
export TZ='Africa/Tunis'

declare -A JETON=() JETON_FIN=()
C=0
R=''

# auth <utilisateur> : jeton Keycloak (client damlink-postman), garde en memoire.
auth() {
    local u="$1" maintenant reponse
    maintenant=$(date +%s)
    if [ -z "${JETON[$u]:-}" ] || [ "${JETON_FIN[$u]:-0}" -le "$maintenant" ]; then
        reponse=$(printf 'grant_type=password&client_id=damlink-postman&client_secret=%s&username=%s&password=%s' \
                    "${ENVV[DAMLINK_POSTMAN_CLIENT_SECRET]}" "$u" "${ENVV[DAMLINK_DEMO_PASSWORD]}" |
                  curl -s --max-time 30 -X POST "$KEYCLOAK_TOKEN" -H 'Content-Type: application/x-www-form-urlencoded' --data-binary @-) || reponse=''
        JETON[$u]=$(jq -r '.access_token // empty' <<<"$reponse" 2>/dev/null || true)
        JETON_FIN[$u]=$(( maintenant + $(jq -r '.expires_in // 60' <<<"$reponse" 2>/dev/null || echo 60) - 30 ))
    fi
    [ -n "${JETON[$u]}" ]
}

# code <METHODE> <chemin> [utilisateur|-] [corps JSON] : appel via la Gateway.
code() {
    local methode="$1" chemin="$2" u="${3:--}" corps="${4:-}" sortie
    local -a args=(-s --max-time 30 -X "$methode" -w $'\n%{http_code}' -H 'Accept: application/json')
    if [ -n "$corps" ]; then args+=(-H 'Content-Type: application/json' --data-binary "$corps"); fi
    if [ "$u" != '-' ]; then
        auth "$u" || true
        # Jeton passe a curl par sa configuration lue sur l'entree standard (-K -) : absent de "ps".
        sortie=$(printf 'header = "Authorization: Bearer %s"\n' "${JETON[$u]:-}" | curl -K - "${args[@]}" "$API$chemin") || sortie=$'\n000'
    else
        sortie=$(curl "${args[@]}" "$API$chemin") || sortie=$'\n000'
    fi
    # shellcheck disable=SC2034
    C="${sortie##*$'\n'}"
    R="${sortie%$'\n'*}"
    [ -n "$R" ] || R='null'
    jq . >/dev/null 2>&1 <<<"$R" || R=$(jq -Rs . <<<"$R")
}

# jr <filtre jq> [options] : lit $R.
jr() { local f="$1"; shift; jq -r "$@" "$f" <<<"$R" 2>/dev/null; }

# Files RabbitMQ metier (console 15673, identifiants de .env passes par descripteur).
files_rabbit() {
    printf 'user = "%s:%s"\n' "${ENVV[RABBITMQ_USER]}" "${ENVV[RABBITMQ_PASSWORD]}" |
        curl -s --max-time 15 -K - 'http://localhost:15673/api/queues/%2F' |
        jq -c '[.[] | select(.name | test("^(donor|lab|stock|geo)-service\\.")) | {name, messages: (.messages // 0), consumers: (.consumers // 0)}]' 2>/dev/null || echo '[]'
}

# Applications UP dans Eureka (une par ligne).
eureka_up() {
    curl -s --max-time 10 -H 'Accept: application/json' 'http://localhost:8761/eureka/apps' |
        jq -r '.applications.application | (if type == "array" then . else [.] end) | .[]
               | select([.instance | (if type == "array" then . else [.] end) | .[] | select(.status == "UP")] | length > 0)
               | .name' 2>/dev/null || true
}

LIGNES=()
ECHECS=0
CONTROLES=0
if [ -t 1 ]; then VERT=$'\e[32m'; ROUGE=$'\e[31m'; FIN=$'\e[0m'; else VERT=''; ROUGE=''; FIN=''; fi

noter() { LIGNES+=("$1"); printf '%s\n' "$1"; }

# verifier <libelle> <0|1 (1 = OK)> [detail]
verifier() {
    local libelle="$1" ok="$2" detail="${3:-}" ligne
    CONTROLES=$((CONTROLES + 1))
    if [ "$ok" = 1 ]; then ligne="OK  $libelle"; else ligne="KO  $libelle"; ECHECS=$((ECHECS + 1)); fi
    [ -n "$detail" ] && ligne="$ligne ($detail)"
    LIGNES+=("$ligne")
    if [ "$ok" = 1 ]; then printf '%s%s%s\n' "$VERT" "$ligne" "$FIN"; else printf '%s%s%s\n' "$ROUGE" "$ligne" "$FIN"; fi
}

# vrai <commande...> : 1 si la commande reussit, sinon 0 (pour verifier).
vrai() { if "$@"; then echo 1; else echo 0; fi; }
# ok : 1 si la commande precedente a reussi, sinon 0. Pour les conditions
# composees ou [[ ]] : "$( [ a ] && [[ b ]]; ok )".
ok() { local r=$?; if [ "$r" = 0 ]; then echo 1; else echo 0; fi; }

# attendre <secondes> <fonction> : rappelle la fonction chaque seconde ;
# D = duree en secondes, ou -1 si le delai est depasse.
attendre() {
    local max="$1" debut
    shift
    debut=$(date +%s)
    while [ $(( $(date +%s) - debut )) -lt "$max" ]; do
        if "$@"; then D=$(( $(date +%s) - debut )); return 0; fi
        sleep 1
    done
    # shellcheck disable=SC2034
    D=-1
    return 1
}

noter_entete() {
    local environnement='poste local'
    [ "${CODESPACES:-}" = true ] && environnement="GitHub Codespaces ($(nproc) coeurs, $(free -g | awk '/^Mem:/ {print $2}') Go)"
    noter "DamLink - $1 - $(date '+%Y-%m-%d %H:%M:%S') (heure de Tunis)"
    noter "Branche : $(git rev-parse --abbrev-ref HEAD 2>/dev/null) ; commit : $(git rev-parse --short HEAD 2>/dev/null)"
    noter "Environnement : $environnement, $(uname -s) ; Docker : $(docker version --format '{{.Server.Version}}' 2>/dev/null) ; Compose : $(docker compose version --short 2>/dev/null)"
    noter 'Tous les appels passent par la Gateway http://localhost:8090/api/v1 ; jetons en memoire, jamais ecrits.'
    noter ''
}

ecrire_preuve() {
    local chemin="$1" resume
    resume="== Resultat : $((CONTROLES - ECHECS))/$CONTROLES controles OK"
    [ "$ECHECS" -gt 0 ] && resume="$resume ; $ECHECS en echec"
    noter "$resume"
    mkdir -p "$(dirname "$chemin")"
    printf '%s\n' "${LIGNES[@]}" > "$chemin"
    echo "Preuve ecrite : $chemin"
}
