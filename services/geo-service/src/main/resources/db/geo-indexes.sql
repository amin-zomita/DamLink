-- geo-service : index que Hibernate ne sait pas generer (contrat geo-service.md, section 2).
-- Script rejouable (IF NOT EXISTS), execute a chaque demarrage apres la creation des tables
-- par Hibernate (spring.jpa.defer-datasource-initialization=true).
-- Plan B : extensions cube + earthdistance a la place de PostGIS.

CREATE EXTENSION IF NOT EXISTS cube;
CREATE EXTENSION IF NOT EXISTS earthdistance;

-- Une seule alerte OPEN par centre et par groupe sanguin, garantie par la base.
CREATE UNIQUE INDEX IF NOT EXISTS ux_alert_open_center_group
    ON emergency_alerts (center_id, blood_group)
    WHERE status = 'OPEN';

-- Index spatial : sert le filtre earth_box(...) @> ll_to_earth(latitude, longitude).
CREATE INDEX IF NOT EXISTS ix_donor_locations_earth
    ON donor_locations USING gist (ll_to_earth(latitude, longitude));
