-- ============================================================
-- V39 : compteurs de numérotation verrouillés
--
-- Les numéros (factures, reçus, échantillons, patients) étaient calculés par MAX + 1.
-- Deux opérations simultanées obtenaient le même numéro : la seconde échouait sur la
-- contrainte d'unicité (erreur 500). Le compteur est lu avec SELECT ... FOR UPDATE :
-- les numérotations d'une même série s'exécutent l'une après l'autre.
-- ============================================================

CREATE TABLE IF NOT EXISTS compteur_numero (
    cle     VARCHAR(40) NOT NULL,
    dernier INT         NOT NULL DEFAULT 0,
    PRIMARY KEY (cle)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
