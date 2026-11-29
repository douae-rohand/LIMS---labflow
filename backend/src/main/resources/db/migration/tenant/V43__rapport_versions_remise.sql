-- ============================================================
-- V43 : rapport — versions corrigées, données figées, envoi et remise
--
-- * Une version corrigée garde le numéro du rapport et incrémente la version : l'unicité porte
--   sur (numero, version). La version remplacée passe ARCHIVE avec le motif de la révision.
-- * Les lignes du rapport figent, à la signature, ce qui est imprimé (analyse, méthode,
--   résultat, unité, valeurs de référence, conformité, validateur) : une modification ultérieure
--   du catalogue ne change plus un rapport émis.
-- * date_envoi : envoi au client. date_remise / remis_par / remis_a : remise au patient
--   au guichet (patient sans compte).
-- Les rapports existants gardent ces colonnes vides : ils sont recomposés à partir des
-- données actuelles, comme avant.
-- ============================================================

ALTER TABLE rapport
    ADD COLUMN date_envoi     TIMESTAMP    NULL DEFAULT NULL,
    ADD COLUMN date_remise    TIMESTAMP    NULL DEFAULT NULL,
    ADD COLUMN remis_par      BIGINT       NULL,
    ADD COLUMN remis_a        VARCHAR(150) NULL,
    ADD COLUMN remplace_id    BIGINT       NULL,
    ADD COLUMN motif_revision VARCHAR(500) NULL;

ALTER TABLE rapport
    DROP INDEX uk_rapport_numero,
    ADD CONSTRAINT uk_rapport_numero_version UNIQUE (numero, version),
    ADD CONSTRAINT fk_rapport_remplace FOREIGN KEY (remplace_id) REFERENCES rapport (id_rapport);

ALTER TABLE rapport_ligne
    ADD COLUMN essai       VARCHAR(255) NULL,
    ADD COLUMN methode     VARCHAR(255) NULL,
    ADD COLUMN resultat    VARCHAR(255) NULL,
    ADD COLUMN unite       VARCHAR(50)  NULL,
    ADD COLUMN reference   VARCHAR(100) NULL,
    ADD COLUMN conformite  VARCHAR(30)  NULL,
    ADD COLUMN valide_par  VARCHAR(150) NULL;
