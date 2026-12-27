#!/usr/bin/env bash
# =============================================================================
#  DamLink (lot D) : scenario de docs/DEMO-FINALE.md, joue et verifie contre la
#  pile Docker. Equivalent Linux de docker/scenario-demo.ps1.
#  A lancer sur des donnees NEUVES (premier demarrage de la pile) :
#    bash docker/scenario-demo.sh [--rapport <fichier>]
#  Memes appels que la demo, via la Gateway ; la panne de MS5 (etape 6) est
#  simulee par "docker compose stop/start transfusion-service".
#  Preuve : docs/verification/integration/D-scenario.txt (ou --rapport).
#  Code de sortie : nombre de controles en echec.
# =============================================================================
set -uo pipefail
RAPPORT='docs/verification/integration/D-scenario.txt'
while [ $# -gt 0 ]; do
    case "$1" in
        --rapport) RAPPORT="$2"; shift ;;
        *) echo "Option inconnue : $1 (attendu : --rapport <fichier>)" >&2; exit 2 ;;
    esac
    shift
done
# shellcheck source=docker/commun-docker.sh
. "$(dirname "${BASH_SOURCE[0]}")/commun-docker.sh"

# niveau [groupe] : "available threshold critical" du stock du centre 1.
niveau() {
    code GET '/units/summary?centerId=1' stock1
    jr '.[] | select(.bloodGroup == $g) | "\(.available) \(.threshold) \(.critical)"' --arg g "${1:-O_NEG}"
}
nb_files_ok() {
    local f
    f=$(files_rabbit)
    [ "$(jq '[.[] | select((.name | endswith(".dlq") | not) and .consumers >= 1)] | length' <<<"$f")" = 10 ] &&
    [ "$(jq '[.[] | select((.name | endswith(".dlq")) and .messages > 0)] | length' <<<"$f")" = 0 ]
}

noter_entete 'scenario DEMO-FINALE contre la pile Docker'

# --- 1.3 Preparation (Preparer-Demo du terminal de demo) ---------------------------
noter '== Preparation (DEMO-FINALE 1.3)'
JOUR=$(date +%F)
code POST /sites admin1 '{"name":"CNTS Tunis","address":"Rue Djebel Lakhdhar","city":"Tunis","latitude":36.8065,"longitude":10.1815}'
C_SITE=$C; SITE=$(jr '.id')
code POST /slots agent1 "$(jq -nc --argjson s "${SITE:-0}" --arg j "$JOUR" '{siteId: $s, slotDate: $j, startTime: "09:00", endTime: "17:00", capacity: 10}')"
C_SLOT=$C; CRENEAU=$(jr '.id')
code POST /patients hospital1 '{"anonymousCode":"PAT-DEMO-1","bloodGroup":"O_NEG","birthYear":1980}'
C_PAT=$C; PATIENT=$(jr '.id')
verifier 'Preparation : site, creneau et patient crees' "$(vrai [ "$C_SITE$C_SLOT$C_PAT" = 201201201 ])" "recus $C_SITE, $C_SLOT, $C_PAT ; creneau $CRENEAU, patient $PATIENT"
read -r DISPO SEUIL CRIT <<<"$(niveau)"
verifier 'Stock O_NEG initial : available 11, threshold 10' "$(vrai [ "$DISPO $SEUIL" = '11 10' ])" "available=$DISPO threshold=$SEUIL"
verifier '10 files avec consommateur, DLQ vides' "$(vrai nb_files_ok)"
noter ''

# --- 0. Eureka ----------------------------------------------------------------------
UP=$(eureka_up)
verifier 'Etape 0 : 8 applications UP dans Eureka' "$(vrai [ "$(wc -l <<<"$UP")" = 8 ])" "$(paste -sd, <<<"$UP")"
noter ''

# --- 1. La penurie ------------------------------------------------------------------
noter '== Etape 1 : la penurie (MS4 -> MS5 par Feign, stock.level.critical -> MS7)'
code POST /orders hospital1 '{"bloodGroup":"O_NEG","productType":"RED_CELLS","quantity":2,"urgency":"URGENT","centerId":1}'
CMD=$(jr '.id')
verifier 'POST /orders [hospital1] -> 201 PENDING, hospitalId 1 (pris dans le jeton)' \
    "$(vrai [ "$C $(jr '.status') $(jr '.hospitalId')" = '201 PENDING 1' ])" "recu $C, status=$(jr '.status'), hospitalId=$(jr '.hospitalId')"
code PATCH "/orders/$CMD/status" stock1 '{"status":"RESERVED"}'
U1=$(jr '.lines[0].unitCode')
LIGNES_CMD=$(jr '[.lines[].unitCode] | join(", ")')
verifier 'PATCH RESERVED [stock1] -> 200, poches FEFO DL-2026-900004 et 900005' \
    "$(vrai [ "$C $(jr '.status') $LIGNES_CMD" = '200 RESERVED DL-2026-900004, DL-2026-900005' ])" "recu $C, lignes $LIGNES_CMD"
read -r DISPO SEUIL CRIT <<<"$(niveau)"
verifier 'Stock O_NEG : 9, critical true' "$(vrai [ "$DISPO $CRIT" = '9 true' ])" "available=$DISPO critical=$CRIT"
alerte_ouverte() { code GET '/geo/alerts?status=OPEN' stock1; [ "$(jr '.content | length')" -ge 1 ] 2>/dev/null; }
attendre 60 alerte_ouverte
ALERTE=$(jr '.content[0].id')
verifier 'MS7 : alerte O_NEG OPEN creee (evenement stock.level.critical)' \
    "$([ "$D" -ge 0 ] && [ "$(jr '.content[0].bloodGroup')" = O_NEG ]; ok)" "apres $D s, alerte $ALERTE"
code GET /geo/alerts/me donor1
verifier 'GET /geo/alerts/me [donor1] -> alerte visible (donneur O_NEG proche)' \
    "$([ "$C" = 200 ] && [ "$(jr 'length')" -ge 1 ]; ok)" "recu $C, $(jr 'length') alerte(s), distance $(jr '.[0].distanceKm') km"
code GET /geo/alerts/me donor2
verifier 'GET /geo/alerts/me [donor2] -> [] (A_POS, non sollicite)' "$(vrai [ "$C $(jr 'length')" = '200 0' ])" "recu $C"
noter ''

# --- 2. Le rendez-vous --------------------------------------------------------------
noter '== Etape 2 : le rendez-vous (MS2 -> MS1 par Feign, jeton du donneur relaye)'
code POST /appointments donor1 "{\"slotId\":${CRENEAU:-0}}"
RDV=$(jr '.id')
verifier 'POST /appointments [donor1] -> 201 CONFIRMED, donorId 1' \
    "$(vrai [ "$C $(jr '.status') $(jr '.donorId')" = '201 CONFIRMED 1' ])" "recu $C, status=$(jr '.status'), donorId=$(jr '.donorId')"
noter ''

# --- 3. Le prelevement --------------------------------------------------------------
noter '== Etape 3 : le prelevement (donation.collected -> MS3 et MS1 ; donor.eligibility.changed -> MS7)'
code POST /donations agent1 "{\"appointmentId\":${RDV:-0},\"bloodGroup\":\"O_NEG\",\"volumeMl\":450}"
BAG=$(jr '.bagCode')
verifier 'POST /donations [agent1] -> 201, bagCode DL-AAAA-NNNNNN' "$([ "$C" = 201 ] && [[ "$BAG" =~ ^DL-[0-9]{4}-[0-9]{6}$ ]]; ok)" "recu $C, bagCode $BAG"
ANALYSE=''
analyse_creee() { code GET '/analyses?status=PENDING&size=50' lab1; ANALYSE=$(jr '.content[] | select(.bagCode == $b) | .id' --arg b "$BAG"); [ -n "$ANALYSE" ]; }
attendre 60 analyse_creee
verifier 'MS3 : analyse PENDING creee pour la poche' "$(vrai [ "$D" -ge 0 ])" "apres $D s, analyse $ANALYSE"
ATTENDUE=$(date -d '+56 days' +%F)
donneur_ineligible() { code GET /donors/me/eligibility donor1; [ "$(jr '.eligible')" = false ]; }
attendre 60 donneur_ineligible
verifier "MS1 : donor1 ineligible, nextEligibleDate = $ATTENDUE" \
    "$([ "$D" -ge 0 ] && [ "$(jr '.nextEligibleDate')" = "$ATTENDUE" ]; ok)" "eligible=$(jr '.eligible'), nextEligibleDate=$(jr '.nextEligibleDate')"
donneur_retire() { code GET '/geo/donors/nearby?lat=36.8065&lon=10.1815&bloodGroup=O_NEG' stock1; [ "$C" = 200 ] && [ "$(jr '[.[] | select(.donorId == 1)] | length')" = 0 ]; }
attendre 60 donneur_retire
verifier 'MS7 : donor1 retire de la recherche de proximite' "$(vrai [ "$D" -ge 0 ])" "apres $D s"
noter ''

# --- 4. Le laboratoire --------------------------------------------------------------
noter '== Etape 4 : le laboratoire (bag.qualified -> MS4)'
code PUT "/analyses/$ANALYSE/results" lab1 '{"hiv":"NEGATIVE","hbv":"NEGATIVE","hcv":"NEGATIVE","syphilis":"NEGATIVE","hemoglobin":14.5,"confirmedBloodGroup":"O_NEG"}'
verifier 'PUT results [lab1] -> 200' "$(vrai [ "$C" = 200 ])" "recu $C"
code PATCH "/analyses/$ANALYSE/decision" lab1 '{"decision":"QUALIFIED"}'
verifier 'PATCH decision QUALIFIED [lab1] -> 200' "$(vrai [ "$C" = 200 ])" "recu $C"
poche_en_stock() { code GET "/units/$BAG" stock1; [ "$C" = 200 ]; }
attendre 60 poche_en_stock
verifier "MS4 : unite $BAG AVAILABLE" "$([ "$D" -ge 0 ] && [ "$(jr '.status')" = AVAILABLE ]; ok)" "apres $D s, status=$(jr '.status')"
read -r DISPO SEUIL CRIT <<<"$(niveau)"
verifier 'Stock O_NEG : 10, critical false' "$(vrai [ "$DISPO $CRIT" = '10 false' ])" "available=$DISPO critical=$CRIT"
noter ''

# --- 5. La transfusion --------------------------------------------------------------
noter '== Etape 5 : la transfusion (MS5 -> MS4 par Feign ; transfusion.recorded -> MS4)'
code PATCH "/orders/$CMD/status" stock1 '{"status":"DELIVERED"}'
verifier 'PATCH DELIVERED [stock1] -> 200' "$(vrai [ "$C" = 200 ])" "recu $C"
code POST /transfusions hospital1 "$(jq -nc --argjson p "${PATIENT:-0}" --arg u "$U1" '{patientId: $p, unitCode: $u, nurseName: "Infirmiere demo"}')"
verifier "POST /transfusions [hospital1] unite $U1 -> 201" "$(vrai [ "$C" = 201 ])" "recu $C"
unite_transfusee() { code GET "/units/$U1" stock1; [ "$(jr '.status')" = TRANSFUSED ]; }
attendre 60 unite_transfusee
verifier "MS4 : unite $U1 TRANSFUSED" "$(vrai [ "$D" -ge 0 ])" "apres $D s"
code GET "/units/$U1/movements" stock1
CHAINE=$(jr 'sort_by(.occurredAt) | map(.toStatus) | join(" -> ")')
verifier 'Journal des mouvements : ... RESERVED -> DELIVERED -> TRANSFUSED' "$([[ "$CHAINE" =~ RESERVED\ -\>\ DELIVERED\ -\>\ TRANSFUSED$ ]]; ok)" "$CHAINE"
noter ''

# --- 6. Securite et pannes ----------------------------------------------------------
noter '== Etape 6 : securite et pannes'
code GET /units
verifier 'GET /units sans jeton -> 401' "$(vrai [ "$C" = 401 ])" "recu $C"
code GET /units donor1
verifier 'GET /units [donor1] -> 403' "$(vrai [ "$C" = 403 ])" "recu $C"
code GET "/orders/$CMD" hospital2
verifier "GET /orders/{id} [hospital2] -> 403 FORBIDDEN (commande d'un autre hopital)" "$(vrai [ "$C $(jr '.code')" = '403 FORBIDDEN' ])" "recu $C, code=$(jr '.code')"
A='{"bloodGroup":"A_NEG","productType":"RED_CELLS","quantity":1,"urgency":"NORMAL","centerId":1}'
code POST /orders hospital1 "$A"; C1=$C; Q=$(jr '.id')
code PATCH "/orders/$Q/status" stock1 '{"status":"RESERVED"}'; C2=$C; UQ=$(jr '.lines[0].unitCode')
code PATCH "/units/$UQ/status" stock1 '{"status":"QUARANTINED","reason":"Poche suspecte"}'; C3=$C
code PATCH "/orders/$Q/status" stock1 '{"status":"DELIVERED"}'
verifier 'Quarantaine : 201, 200, 200 puis 409 UNIT_NOT_DELIVERABLE' \
    "$(vrai [ "$C1 $C2 $C3 $C $(jr '.code')" = '201 200 200 409 UNIT_NOT_DELIVERABLE' ])" "recus $C1, $C2, $C3, $C $(jr '.code')"

docker compose stop transfusion-service >/dev/null 2>&1; rc=$?
verifier 'Panne : docker compose stop transfusion-service' "$(vrai [ "$rc" = 0 ])"
commande_refusee() { code POST /orders hospital1 "$A"; [ "$C" = 503 ]; }
attendre 60 commande_refusee
verifier 'POST /orders pendant la panne de MS5 -> 503 REMOTE_UNAVAILABLE (aucune commande non verifiee)' \
    "$([ "$D" -ge 0 ] && [ "$(jr '.code')" = REMOTE_UNAVAILABLE ]; ok)" "recu $C, code=$(jr '.code')"
docker compose start transfusion-service >/dev/null 2>&1; rc=$?
verifier 'Retour : docker compose start transfusion-service' "$(vrai [ "$rc" = 0 ])"
commande_acceptee() { code POST /orders hospital1 "$A"; [ "$C" = 201 ]; }
attendre 180 commande_acceptee
verifier 'MS4 retrouve MS5 sans autre redemarrage -> 201' "$(vrai [ "$D" -ge 0 ])" "apres $D s"
noter ''

# --- 7. Conclusion ------------------------------------------------------------------
noter '== Etape 7 : conclusion'
code PATCH "/geo/alerts/$ALERTE/status" stock1 '{"status":"CLOSED","reason":"Stock reconstitue"}'
verifier 'PATCH alerte CLOSED [stock1] -> 200' "$(vrai [ "$C" = 200 ])" "recu $C"
code PATCH "/geo/alerts/$ALERTE/status" stock1 '{"status":"CLOSED"}'
verifier 'Deuxieme fermeture -> 409 (deja close)' "$(vrai [ "$C" = 409 ])" "recu $C"
FILES=$(files_rabbit)
verifier 'Aucun message perdu : DLQ toutes vides' "$(vrai [ "$(jq '[.[] | select((.name | endswith(".dlq")) and .messages > 0)] | length' <<<"$FILES")" = 0 ])" \
    "$(jq '[.[] | select(.name | endswith(".dlq"))] | length' <<<"$FILES") DLQ"
E500=$(docker compose logs --no-log-prefix 2>&1 | grep -cE ' 500 |status=500|"status":500' || true)
noter "    (information) lignes de journal evoquant un statut 500 : $E500"
noter ''

ecrire_preuve "$RAPPORT"
exit "$ECHECS"
