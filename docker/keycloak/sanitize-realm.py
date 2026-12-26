"""Nettoie un export du realm damlink pour l'import dans le conteneur Keycloak.

Usage (Python 3, depuis la racine du depot) :
    python docker/keycloak/sanitize-realm.py <export-brut.json> docker/keycloak/damlink-realm.json

L'export brut est produit par le Keycloak natif, arrete, en lecture seule :
    C:\\tools\\keycloak-26.8.2\\bin\\kc.bat --profile=dev export --realm damlink
        --file <dossier hors depot>\\damlink-realm-raw.json --users same_file
Il contient des secrets : ne jamais le placer dans le depot.

Le fichier produit ne contient AUCUN secret :
- cles de signature et de chiffrement du realm retirees (Keycloak en genere
  de nouvelles a l'import) ;
- secrets des clients confidentiels remplaces par des variables
  d'environnement ${DAMLINK_POSTMAN_CLIENT_SECRET} et
  ${DAMLINK_GATEWAY_CLIENT_SECRET} ;
- empreintes des mots de passe remplacees par ${DAMLINK_DEMO_PASSWORD}.
Keycloak remplace ces variables a l'import (--import-realm) ; elles viennent du
fichier .env (ignore par git) via docker-compose.yml.
"""
import json
import sys

CLIENT_SECRETS = {
    "damlink-postman": "${DAMLINK_POSTMAN_CLIENT_SECRET}",
    "damlink-gateway": "${DAMLINK_GATEWAY_CLIENT_SECRET}",
}
KEY_PROVIDER = "org.keycloak.keys.KeyProvider"


def sanitize(realm):
    # 1. Cles du realm : regenerees par Keycloak a l'import.
    realm.get("components", {}).pop(KEY_PROVIDER, None)

    # 2. Secrets des clients confidentiels.
    for client in realm.get("clients", []):
        if "secret" in client:
            client_id = client["clientId"]
            if client_id not in CLIENT_SECRETS:
                raise SystemExit(f"client confidentiel inattendu : {client_id}")
            client["secret"] = CLIENT_SECRETS[client_id]
            client.get("attributes", {}).pop("client.secret.creation.time", None)

    # 3. Mots de passe des utilisateurs de demonstration.
    for user in realm.get("users", []):
        if user.get("credentials"):
            user["credentials"] = [{
                "type": "password",
                "value": "${DAMLINK_DEMO_PASSWORD}",
                "temporary": False,
            }]
        user.pop("createdTimestamp", None)
    return realm


def check_no_secret(node, path=""):
    """Echoue si un champ sensible reste en clair."""
    sensitive = {"secretdata", "credentialdata", "privatekey", "hashedsaltedvalue"}
    if isinstance(node, dict):
        for key, value in node.items():
            here = f"{path}/{key}"
            if key.lower() in sensitive:
                raise SystemExit(f"champ sensible restant : {here}")
            if key == "secret" and isinstance(value, str) and not value.startswith("${"):
                raise SystemExit(f"secret en clair restant : {here}")
            check_no_secret(value, here)
    elif isinstance(node, list):
        for item in node:
            check_no_secret(item, path)


def main():
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    with open(sys.argv[1], encoding="utf-8") as source:
        realm = json.load(source)
    if realm.get("realm") != "damlink":
        raise SystemExit("ce n'est pas un export du realm damlink")
    realm = sanitize(realm)
    check_no_secret(realm)
    with open(sys.argv[2], "w", encoding="utf-8", newline="\n") as target:
        json.dump(realm, target, ensure_ascii=False, indent=2)
        target.write("\n")
    print(f"realm nettoye ecrit dans {sys.argv[2]}")


if __name__ == "__main__":
    main()
