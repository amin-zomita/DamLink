#!/usr/bin/env bash
# =============================================================================
#  DamLink (lot D) : cree ou complete le fichier .env de docker-compose.yml.
#  Equivalent Linux de docker/init-env.ps1 (GitHub Codespaces, Linux).
#  Usage, a la racine du depot :  bash docker/init-env.sh
#  - copie .env.example en .env s'il n'existe pas (droits 600) ;
#  - remplit SEULEMENT les valeurs vides avec des secrets aleatoires
#    (relancer le script ne change rien) ;
#  - secrets clients repris de keycloak/secrets.local.txt s'il existe
#    (absent dans un codespace : ils sont alors aleatoires) ;
#  - n'affiche jamais un secret (seulement les noms des variables remplies).
#  .env est ignore par git : ne jamais le commiter ni le copier dans un rapport.
# =============================================================================
set -euo pipefail
RACINE="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
MODELE="$RACINE/.env.example"
CIBLE="$RACINE/.env"
SECRETS_KEYCLOAK="$RACINE/keycloak/secrets.local.txt"
umask 077

# secret <longueur> : lettres et chiffres sans caracteres ambigus.
secret() {
    local s
    s=$(LC_ALL=C tr -dc 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789' </dev/urandom 2>/dev/null | head -c "$1" || true)
    printf '%s' "$s"
}

# natif <cle> : valeur de keycloak/secrets.local.txt, vide si absente.
natif() {
    [ -f "$SECRETS_KEYCLOAK" ] || return 0
    sed -n "s/^$1=//p" "$SECRETS_KEYCLOAK" | tr -d '\r' | head -n 1
}

valeur() {
    local v
    case "$1" in
        KEYCLOAK_ADMIN_PASSWORD|MARIADB_ROOT_PASSWORD|MARIADB_PASSWORD|POSTGRES_PASSWORD|RABBITMQ_PASSWORD) secret 24 ;;
        # Mot de passe de DEMO des 9 utilisateurs, deja public dans keycloak/README.md.
        DAMLINK_DEMO_PASSWORD) printf 'damlink123' ;;
        DAMLINK_POSTMAN_CLIENT_SECRET) v=$(natif 'damlink-postman\.client_secret'); printf '%s' "${v:-$(secret 48)}" ;;
        DAMLINK_GATEWAY_CLIENT_SECRET) v=$(natif 'damlink-gateway\.client_secret'); printf '%s' "${v:-$(secret 48)}" ;;
        *) return 1 ;;
    esac
}

if [ ! -f "$CIBLE" ]; then
    tr -d '\r' <"$MODELE" >"$CIBLE"
    echo '.env cree depuis .env.example'
fi
chmod 600 "$CIBLE"

REMPLIES=()
NOUVEAU=''
while IFS= read -r ligne || [ -n "$ligne" ]; do
    ligne="${ligne%$'\r'}"
    if [[ "$ligne" =~ ^([A-Z_]+)=[[:space:]]*$ ]] && v=$(valeur "${BASH_REMATCH[1]}"); then
        REMPLIES+=("${BASH_REMATCH[1]}")
        ligne="${BASH_REMATCH[1]}=$v"
    fi
    NOUVEAU+="$ligne"$'\n'
done <"$CIBLE"
printf '%s' "$NOUVEAU" >"$CIBLE"

if [ "${#REMPLIES[@]}" -gt 0 ]; then
    echo "Valeurs generees : $(IFS=,; echo "${REMPLIES[*]}" | sed 's/,/, /g')"
else
    echo 'Aucune valeur vide : .env inchange'
fi
[ -f "$SECRETS_KEYCLOAK" ] && echo 'Secrets clients repris de keycloak/secrets.local.txt (si les valeurs etaient vides).'
echo 'Etape suivante : docker compose up -d --build'
