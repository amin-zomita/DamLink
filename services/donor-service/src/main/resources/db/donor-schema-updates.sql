-- Script rejouable, exécuté à chaque démarrage après la création des tables par Hibernate.
-- Lot B7a : les bases créées avant ce lot ont une colonne status de type enum H2 sans la valeur INACTIVE ;
-- ddl-auto=update ne change jamais le type d'une colonne existante.
ALTER TABLE donors ALTER COLUMN status SET DATA TYPE VARCHAR(20);
