-- =============================================================================
--  DamLink (lot D) : bases de MS4 et MS5 dans le conteneur mariadb.
--  Execute une seule fois, au premier demarrage (volume mariadb-data vide).
--  L'utilisateur applicatif "damlink" est cree avant ce script par l'image
--  officielle (MARIADB_USER / MARIADB_PASSWORD, mot de passe dans .env).
--  Une base par service (guide, regle 1) : MS4 et MS5 ne partagent aucune table.
-- =============================================================================
CREATE DATABASE IF NOT EXISTS damlink_stock CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS damlink_transfusion CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
GRANT ALL PRIVILEGES ON damlink_stock.* TO 'damlink'@'%';
GRANT ALL PRIVILEGES ON damlink_transfusion.* TO 'damlink'@'%';
FLUSH PRIVILEGES;
