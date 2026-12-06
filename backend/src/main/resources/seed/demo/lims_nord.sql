-- Seeder LabFlow : laboratoire « nord » (lims_nord). Généré par generer_seeders.py.
-- Exécuté au premier démarrage sur une base neuve (DemoDataSeeder), ou à la main :
--   mysql lims_nord < fichier.sql
SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

DELETE FROM rapport_ligne;
DELETE FROM rapport;
DELETE FROM validation;
DELETE FROM consommation_lot;
DELETE FROM paiement;
DELETE FROM facture_ligne;
DELETE FROM facture;
DELETE FROM enquete_satisfaction;
DELETE FROM synthese_ia;
DELETE FROM piece_jointe;
DELETE FROM ligne_essai;
DELETE FROM echantillon;
DELETE FROM demande;
DELETE FROM patient;
DELETE FROM client;
DELETE FROM lot;
DELETE FROM produit;
DELETE FROM exigence_echantillon;
DELETE FROM technicien_domaine;
DELETE FROM essai;
DELETE FROM domaine;
DELETE FROM evenement_metier;
DELETE FROM compteur_numero;

INSERT INTO domaine (id_domaine, code, libelle) VALUES
(1, 'BIOCHIMIE', 'Biochimie'),
(2, 'HEMATOLOGIE', 'Hématologie'),
(3, 'MICROBIOLOGIE', 'Microbiologie'),
(4, 'ENVIRONNEMENT', 'Environnement');

INSERT INTO essai (id_essai, code, designation, description, methode, tarif, duree_estimee, unite, limite_min, limite_max, seuil_critique_min, seuil_critique_max, actif, domaine_id) VALUES
(1, 'GLY', 'Glycémie à jeun', 'Dosage du glucose plasmatique après 8 h de jeûne.', 'Hexokinase', 50, 60, 'g/L', 0.7, 1.1, 0.4, 3.0, 1, 1),
(2, 'CHOL', 'Cholestérol total', 'Bilan lipidique : cholestérol total sérique.', 'Enzymatique CHOD-PAP', 60, 60, 'g/L', 1.5, 2.0, NULL, 4.0, 1, 1),
(3, 'CREA', 'Créatinine', 'Évaluation de la fonction rénale.', 'Jaffé cinétique', 55, 60, 'mg/L', 6.0, 12.0, NULL, 50.0, 1, 1),
(4, 'HBA1C', 'Hémoglobine glyquée (HbA1c)', 'Équilibre glycémique sur les trois derniers mois.', 'HPLC', 130, 120, '%', 4.0, 6.0, NULL, 14.0, 1, 1),
(5, 'TSH', 'TSH ultrasensible', 'Exploration de la fonction thyroïdienne.', 'Électrochimiluminescence', 165, 240, 'mUI/L', 0.27, 4.2, 0.01, 50.0, 1, 1),
(6, 'CRP', 'Protéine C réactive', 'Marqueur de l''inflammation.', 'Immunoturbidimétrie', 75, 60, 'mg/L', 0.0, 5.0, NULL, 200.0, 1, 1),
(7, 'NFS', 'Numération formule sanguine (leucocytes)', 'Numération des globules blancs et formule leucocytaire.', 'Cytométrie de flux (automate)', 90, 45, '10^9/L', 4.0, 10.0, 2.0, 30.0, 1, 2),
(8, 'VS', 'Vitesse de sédimentation', 'Marqueur non spécifique de l''inflammation.', 'Westergren', 35, 60, 'mm/h', 0.0, 20.0, NULL, 100.0, 1, 2),
(9, 'CULT', 'Coproculture', 'Recherche de bactéries pathogènes dans les selles.', 'Culture sur milieux sélectifs', 130, 2880, 'qualitatif', NULL, NULL, NULL, NULL, 1, 3),
(10, 'ECBU', 'Examen cytobactériologique des urines', 'Diagnostic des infections urinaires.', 'Cytologie + culture', 100, 2880, 'UFC/mL', 0.0, 1000.0, NULL, 100000.0, 1, 3),
(11, 'EAU-PH', 'pH de l''eau', 'Mesure du pH d''une eau de consommation ou de process.', 'Potentiométrie (NM ISO 10523)', 40, 30, 'pH', 6.5, 8.5, 5.5, 9.5, 1, 4),
(12, 'EAU-COLI', 'Coliformes totaux (eau)', 'Contrôle bactériologique de potabilité.', 'Filtration sur membrane (NM ISO 9308-1)', 120, 1440, 'UFC/100 mL', 0.0, 0.0, NULL, 10.0, 1, 4),
(13, 'EAU-NO3', 'Nitrates (eau)', 'Dosage des nitrates dans l''eau.', 'Spectrophotométrie UV', 70, 120, 'mg/L', 0.0, 50.0, NULL, 100.0, 1, 4),
(14, 'GLY-PP', 'Glycémie postprandiale', 'Remplacée par l''HbA1c pour le suivi du diabète.', 'Hexokinase', 50, 60, 'g/L', 0.7, 1.4, 0.4, 3.0, 0, 1);

INSERT INTO exigence_echantillon (essai_id, nature, etat_conservation, quantite_minimale, unite) VALUES
(1, 'Sang', 'Tube fluoré, 2 à 8 °C, à jeun', 2, 'mL'),
(2, 'Sang', 'Tube sec, 2 à 8 °C', 3, 'mL'),
(3, 'Sang', 'Tube sec, 2 à 8 °C', 3, 'mL'),
(4, 'Sang total', 'Tube EDTA, 2 à 8 °C', 2, 'mL'),
(5, 'Sang', 'Tube sec, 2 à 8 °C', 3, 'mL'),
(6, 'Sang', 'Tube sec, 2 à 8 °C', 2, 'mL'),
(7, 'Sang total', 'Tube EDTA, température ambiante, < 24 h', 2, 'mL'),
(8, 'Sang total', 'Tube citraté, température ambiante', 2, 'mL'),
(9, 'Selles', 'Pot stérile, température ambiante, < 2 h', 5, 'g'),
(10, 'Urine', 'Flacon stérile, 2 à 8 °C, < 2 h', 20, 'mL'),
(11, 'Eau', 'Flacon PE, température ambiante', 250, 'mL'),
(12, 'Eau', 'Flacon stérile, 2 à 8 °C, < 24 h', 500, 'mL'),
(13, 'Eau', 'Flacon PE, 2 à 8 °C', 250, 'mL'),
(14, 'Sang', 'Tube fluoré, 2 à 8 °C', 2, 'mL');

INSERT INTO technicien_domaine (technicien_id, domaine_id) VALUES
(1103, 1),
(1103, 2),
(1104, 4),
(1104, 3);

INSERT INTO produit (id_produit, reference, nom, unite, seuil_minimal, conditions_stockage, actif) VALUES
(1, 'REAC-GLU', 'Réactif glucose (hexokinase)', 'mL', 50, '2 à 8 °C, à l''abri de la lumière', 1),
(2, 'REAC-CHOL', 'Réactif cholestérol CHOD-PAP', 'mL', 50, '2 à 8 °C', 1),
(3, 'REAC-CRP', 'Réactif CRP immunoturbidimétrique', 'mL', 30, '2 à 8 °C', 1),
(4, 'TUBE-SEC', 'Tubes secs 5 mL', 'unité', 100, 'Température ambiante', 1),
(5, 'TUBE-EDTA', 'Tubes EDTA 4 mL', 'unité', 100, 'Température ambiante', 1),
(6, 'MIL-CHROMO', 'Milieu chromogène coliformes', 'boîte', 20, '2 à 8 °C', 1),
(7, 'FLACON-STER', 'Flacons stériles 500 mL', 'unité', 30, 'Température ambiante', 1),
(8, 'GANTS-NIT', 'Gants nitrile (boîte de 100)', 'boîte', 5, 'Température ambiante', 1);

INSERT INTO lot (id_lot, numero, quantite, peremption, statut, produit_id) VALUES
(1, 'LOT-GLU-A', 180, (CURDATE() + INTERVAL 240 DAY), 'DISPONIBLE', 1),
(2, 'LOT-GLU-B', 0, (CURDATE() + INTERVAL 60 DAY), 'EPUISE', 1),
(3, 'LOT-CHOL-A', 35, (CURDATE() + INTERVAL 20 DAY), 'DISPONIBLE', 2),
(4, 'LOT-CRP-A', 12, (CURDATE() + INTERVAL -10 DAY), 'PERIME', 3),
(5, 'LOT-CRP-B', 90, (CURDATE() + INTERVAL 300 DAY), 'DISPONIBLE', 3),
(6, 'LOT-TS-A', 420, (CURDATE() + INTERVAL 700 DAY), 'DISPONIBLE', 4),
(7, 'LOT-EDTA-A', 85, (CURDATE() + INTERVAL 500 DAY), 'DISPONIBLE', 5),
(8, 'LOT-MIL-A', 40, (CURDATE() + INTERVAL 45 DAY), 'DISPONIBLE', 6),
(9, 'LOT-FL-A', 60, (CURDATE() + INTERVAL 900 DAY), 'DISPONIBLE', 7),
(10, 'LOT-GANT-A', 12, (CURDATE() + INTERVAL 1000 DAY), 'DISPONIBLE', 8);

INSERT INTO client (id_client, code, raison_sociale, ice, adresse, consentement_cndp, utilisateur_id) VALUES
(1, 'CLI-4527EBCF', 'Clinique Al Amal', '001888777000019', '45 Rue Ibn Sina, Casablanca', 1, 1201),
(2, 'CLI-F62AAB3C', 'Société des Eaux du Nord', '002345678000091', 'Zone industrielle Gzenaya, Tanger', 1, 1204),
(3, 'CLI-B66E7899', 'Youssef Kettani', NULL, '7 Avenue Pasteur, Tanger', 1, 1205);

INSERT INTO patient (id_patient, code, nom, prenom, date_naissance, sexe, cin, telephone, email, adresse) VALUES
(1, CONCAT('PAT-', DATE_FORMAT(NOW() - INTERVAL 86400 MINUTE, '%Y%m'), '-001'), 'Bouziane', 'Hassan', (CURDATE() - INTERVAL 45 YEAR - INTERVAL 37 DAY), 'M', 'BZ852963', '+212665500001', NULL, NULL),
(2, CONCAT('PAT-', DATE_FORMAT(NOW() - INTERVAL 64800 MINUTE, '%Y%m'), '-002'), 'Amrani', 'Khadija', (CURDATE() - INTERVAL 35 YEAR - INTERVAL 74 DAY), 'F', 'AM963852', '+212665500002', NULL, NULL),
(3, CONCAT('PAT-', DATE_FORMAT(NOW() - INTERVAL 11520 MINUTE, '%Y%m'), '-003'), 'Tahiri', 'Anas', (CURDATE() - INTERVAL 24 YEAR - INTERVAL 111 DAY), 'M', 'TH159753', '+212665500003', NULL, NULL);

INSERT INTO demande (id_demande, numero, titre, objectif, date_soumission, statut, date_decision, motif, client_id, patient_id, decideur_id) VALUES
(1, CONCAT(DATE_FORMAT(NOW() - INTERVAL 216 MINUTE, '%Y%m'), '-001-6EB9'), 'Analyse de l''eau de forage — puits P3', 'Mise en service d''un nouveau puits.', (NOW() - INTERVAL 216 MINUTE), 'NOUVEAU', NULL, NULL, 2, NULL, NULL),
(2, CONCAT(DATE_FORMAT(NOW() - INTERVAL 1440 MINUTE, '%Y%m'), '-002-D771'), 'Bilan glycémique', 'Suivi demandé par mon médecin traitant.', (NOW() - INTERVAL 1440 MINUTE), 'ACCEPTEE', (NOW() - INTERVAL 1152 MINUTE), NULL, 3, NULL, 1102),
(3, CONCAT(DATE_FORMAT(NOW() - INTERVAL 4320 MINUTE, '%Y%m'), '-003-07E1'), 'Contrôle réseau — secteur Malabata', 'Contrôle réglementaire mensuel.', (NOW() - INTERVAL 4320 MINUTE), 'EN_COURS', (NOW() - INTERVAL 4032 MINUTE), NULL, 2, NULL, 1102),
(4, CONCAT(DATE_FORMAT(NOW() - INTERVAL 3600 MINUTE, '%Y%m'), '-004-53C0'), 'NFS et CRP — M. Bouziane', 'Syndrome infectieux.', (NOW() - INTERVAL 3600 MINUTE), 'EN_COURS', (NOW() - INTERVAL 3312 MINUTE), NULL, 1, 1, 1102),
(5, CONCAT(DATE_FORMAT(NOW() - INTERVAL 5760 MINUTE, '%Y%m'), '-005-8BFD'), 'Bilan lipidique et rénal', NULL, (NOW() - INTERVAL 5760 MINUTE), 'EN_VALIDATION', (NOW() - INTERVAL 5472 MINUTE), NULL, 3, NULL, 1102),
(6, CONCAT(DATE_FORMAT(NOW() - INTERVAL 11520 MINUTE, '%Y%m'), '-006-136D'), 'Bilan thyroïdien — Mme Amrani', NULL, (NOW() - INTERVAL 11520 MINUTE), 'EN_VALIDATION', (NOW() - INTERVAL 11232 MINUTE), NULL, 1, 2, 1102),
(7, CONCAT(DATE_FORMAT(NOW() - INTERVAL 43200 MINUTE, '%Y%m'), '-007-8956'), 'Eau potable — station de pompage Nord', NULL, (NOW() - INTERVAL 43200 MINUTE), 'TERMINEE', (NOW() - INTERVAL 42480 MINUTE), NULL, 2, NULL, 1102),
(8, CONCAT(DATE_FORMAT(NOW() - INTERVAL 86400 MINUTE, '%Y%m'), '-008-DE0F'), 'Bilan glycémique et lipidique', NULL, (NOW() - INTERVAL 86400 MINUTE), 'TERMINEE', (NOW() - INTERVAL 85680 MINUTE), NULL, 3, NULL, 1102),
(9, CONCAT(DATE_FORMAT(NOW() - INTERVAL 17280 MINUTE, '%Y%m'), '-009-E328'), 'Analyse de sol agricole', 'Parcelle de 4 ha à Larache.', (NOW() - INTERVAL 17280 MINUTE), 'REFUSEE', (NOW() - INTERVAL 16560 MINUTE), 'L''analyse des sols n''entre pas dans le périmètre accrédité du laboratoire.', 2, NULL, 1102),
(10, CONCAT(DATE_FORMAT(NOW() - INTERVAL 8640 MINUTE, '%Y%m'), '-010-1905'), 'Dosage TSH', NULL, (NOW() - INTERVAL 8640 MINUTE), 'ANNULEE', NULL, 'Rendez-vous médical reporté.', 3, NULL, NULL),
(11, CONCAT(DATE_FORMAT(NOW() - INTERVAL 10080 MINUTE, '%Y%m'), '-011-D924'), 'Glycémie — M. Tahiri', NULL, (NOW() - INTERVAL 10080 MINUTE), 'ANNULEE', (NOW() - INTERVAL 9360 MINUTE), 'Aucun échantillon reçu dans les 48 h suivant l''acceptation, et aucun paiement.', NULL, 3, 1102);

INSERT INTO echantillon (id_echantillon, reference, nature, date_reception, conformite, motif, etat_conservation_constate, demande_id, receptionneur_id) VALUES
(1, CONCAT('ECH-', DATE_FORMAT(NOW() - INTERVAL 3744 MINUTE, '%Y%m'), '-001'), 'Eau', (NOW() - INTERVAL 3744 MINUTE), 1, NULL, 'Flacons réfrigérés, prélevés à 8 h', 3, 1105),
(2, CONCAT('ECH-', DATE_FORMAT(NOW() - INTERVAL 3024 MINUTE, '%Y%m'), '-002'), 'Sang total', (NOW() - INTERVAL 3024 MINUTE), 1, NULL, 'Tube EDTA', 4, 1105),
(3, CONCAT('ECH-', DATE_FORMAT(NOW() - INTERVAL 3024 MINUTE, '%Y%m'), '-003'), 'Sang', (NOW() - INTERVAL 3024 MINUTE), 1, NULL, 'Tube sec', 4, 1105),
(4, CONCAT('ECH-', DATE_FORMAT(NOW() - INTERVAL 5184 MINUTE, '%Y%m'), '-004'), 'Sang', (NOW() - INTERVAL 5184 MINUTE), 1, NULL, 'Tube sec', 5, 1105),
(5, CONCAT('ECH-', DATE_FORMAT(NOW() - INTERVAL 10944 MINUTE, '%Y%m'), '-005'), 'Sang', (NOW() - INTERVAL 10944 MINUTE), 1, NULL, 'Tube sec', 6, 1105),
(6, CONCAT('ECH-', DATE_FORMAT(NOW() - INTERVAL 10944 MINUTE, '%Y%m'), '-006'), 'Sang total', (NOW() - INTERVAL 10944 MINUTE), 1, NULL, 'Tube EDTA', 6, 1105),
(7, CONCAT('ECH-', DATE_FORMAT(NOW() - INTERVAL 42048 MINUTE, '%Y%m'), '-007'), 'Eau', (NOW() - INTERVAL 42048 MINUTE), 1, NULL, 'Glacière à 5 °C', 7, 1105),
(8, CONCAT('ECH-', DATE_FORMAT(NOW() - INTERVAL 85248 MINUTE, '%Y%m'), '-008'), 'Sang', (NOW() - INTERVAL 85248 MINUTE), 1, NULL, 'Tubes sec et fluoré', 8, 1105);

INSERT INTO ligne_essai (id_ligne_essai, code, statut, date_attribution, date_debut, date_fin, duree_minutes, valeur, date_saisie, conformite, score_anomalie, montant, motif, demande_id, essai_id, echantillon_id, technicien_id) VALUES
(1, CONCAT(CONCAT(DATE_FORMAT(NOW() - INTERVAL 216 MINUTE, '%Y%m'), '-001-6EB9'), '-L1'), NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 40, NULL, 1, 11, NULL, NULL),
(2, CONCAT(CONCAT(DATE_FORMAT(NOW() - INTERVAL 216 MINUTE, '%Y%m'), '-001-6EB9'), '-L2'), NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 120, NULL, 1, 12, NULL, NULL),
(3, CONCAT(CONCAT(DATE_FORMAT(NOW() - INTERVAL 216 MINUTE, '%Y%m'), '-001-6EB9'), '-L3'), NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 70, NULL, 1, 13, NULL, NULL),
(4, CONCAT(CONCAT(DATE_FORMAT(NOW() - INTERVAL 1440 MINUTE, '%Y%m'), '-002-D771'), '-L1'), 'ATTENTE_ECHANTILLON', NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 50, NULL, 2, 1, NULL, NULL),
(5, CONCAT(CONCAT(DATE_FORMAT(NOW() - INTERVAL 1440 MINUTE, '%Y%m'), '-002-D771'), '-L2'), 'ATTENTE_ECHANTILLON', NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 130, NULL, 2, 4, NULL, NULL),
(6, CONCAT(CONCAT(DATE_FORMAT(NOW() - INTERVAL 4320 MINUTE, '%Y%m'), '-003-07E1'), '-L1'), 'TERMINE', (NOW() - INTERVAL 3600 MINUTE), (NOW() - INTERVAL 2880 MINUTE), (NOW() - INTERVAL 2851 MINUTE), 29, '7.2', (NOW() - INTERVAL 2851 MINUTE), 1, 0.05, 40, NULL, 3, 11, 1, 1104),
(7, CONCAT(CONCAT(DATE_FORMAT(NOW() - INTERVAL 4320 MINUTE, '%Y%m'), '-003-07E1'), '-L2'), 'EN_COURS', (NOW() - INTERVAL 3600 MINUTE), (NOW() - INTERVAL 720 MINUTE), NULL, NULL, NULL, NULL, NULL, NULL, 120, NULL, 3, 12, 1, 1104),
(8, CONCAT(CONCAT(DATE_FORMAT(NOW() - INTERVAL 4320 MINUTE, '%Y%m'), '-003-07E1'), '-L3'), 'ATTENTE_ECHANTILLON', (NOW() - INTERVAL 3600 MINUTE), NULL, NULL, NULL, NULL, NULL, NULL, NULL, 70, NULL, 3, 13, 1, 1104),
(9, CONCAT(CONCAT(DATE_FORMAT(NOW() - INTERVAL 3600 MINUTE, '%Y%m'), '-004-53C0'), '-L1'), 'EN_COURS', (NOW() - INTERVAL 2880 MINUTE), (NOW() - INTERVAL 576 MINUTE), NULL, NULL, NULL, NULL, NULL, NULL, 90, NULL, 4, 7, 2, 1103),
(10, CONCAT(CONCAT(DATE_FORMAT(NOW() - INTERVAL 3600 MINUTE, '%Y%m'), '-004-53C0'), '-L2'), 'ATTENTE_ECHANTILLON', (NOW() - INTERVAL 2880 MINUTE), NULL, NULL, NULL, NULL, NULL, NULL, NULL, 75, NULL, 4, 6, 3, 1103),
(11, CONCAT(CONCAT(DATE_FORMAT(NOW() - INTERVAL 5760 MINUTE, '%Y%m'), '-005-8BFD'), '-L1'), 'TERMINE', (NOW() - INTERVAL 5040 MINUTE), (NOW() - INTERVAL 4320 MINUTE), (NOW() - INTERVAL 4176 MINUTE), 144, '2.15', (NOW() - INTERVAL 4176 MINUTE), 0, 0.6, 60, NULL, 5, 2, 4, 1103),
(12, CONCAT(CONCAT(DATE_FORMAT(NOW() - INTERVAL 5760 MINUTE, '%Y%m'), '-005-8BFD'), '-L2'), 'TERMINE', (NOW() - INTERVAL 5040 MINUTE), (NOW() - INTERVAL 4320 MINUTE), (NOW() - INTERVAL 4176 MINUTE), 144, '8.7', (NOW() - INTERVAL 4176 MINUTE), 1, 0.05, 55, NULL, 5, 3, 4, 1103),
(13, CONCAT(CONCAT(DATE_FORMAT(NOW() - INTERVAL 11520 MINUTE, '%Y%m'), '-006-136D'), '-L1'), 'TERMINE', (NOW() - INTERVAL 10800 MINUTE), (NOW() - INTERVAL 10080 MINUTE), (NOW() - INTERVAL 9792 MINUTE), 288, '5.6', (NOW() - INTERVAL 9792 MINUTE), 0, 0.6, 165, NULL, 6, 5, 5, 1103),
(14, CONCAT(CONCAT(DATE_FORMAT(NOW() - INTERVAL 11520 MINUTE, '%Y%m'), '-006-136D'), '-L2'), 'TERMINE', (NOW() - INTERVAL 10800 MINUTE), (NOW() - INTERVAL 10080 MINUTE), (NOW() - INTERVAL 10037 MINUTE), 43, '7.1', (NOW() - INTERVAL 10037 MINUTE), 1, 0.05, 90, NULL, 6, 7, 6, 1103),
(15, CONCAT(CONCAT(DATE_FORMAT(NOW() - INTERVAL 43200 MINUTE, '%Y%m'), '-007-8956'), '-L1'), 'TERMINE', (NOW() - INTERVAL 41760 MINUTE), (NOW() - INTERVAL 41040 MINUTE), (NOW() - INTERVAL 41011 MINUTE), 29, '7.6', (NOW() - INTERVAL 41011 MINUTE), 1, 0.05, 40, NULL, 7, 11, 7, 1104),
(16, CONCAT(CONCAT(DATE_FORMAT(NOW() - INTERVAL 43200 MINUTE, '%Y%m'), '-007-8956'), '-L2'), 'TERMINE', (NOW() - INTERVAL 41760 MINUTE), (NOW() - INTERVAL 41040 MINUTE), (NOW() - INTERVAL 39600 MINUTE), 1440, '0', (NOW() - INTERVAL 39600 MINUTE), 1, 0.05, 120, NULL, 7, 12, 7, 1104),
(17, CONCAT(CONCAT(DATE_FORMAT(NOW() - INTERVAL 86400 MINUTE, '%Y%m'), '-008-DE0F'), '-L1'), 'TERMINE', (NOW() - INTERVAL 84960 MINUTE), (NOW() - INTERVAL 84240 MINUTE), (NOW() - INTERVAL 84096 MINUTE), 144, '1.25', (NOW() - INTERVAL 84096 MINUTE), 0, 0.6, 50, NULL, 8, 1, 8, 1103),
(18, CONCAT(CONCAT(DATE_FORMAT(NOW() - INTERVAL 86400 MINUTE, '%Y%m'), '-008-DE0F'), '-L2'), 'TERMINE', (NOW() - INTERVAL 84960 MINUTE), (NOW() - INTERVAL 84240 MINUTE), (NOW() - INTERVAL 84096 MINUTE), 144, '1.95', (NOW() - INTERVAL 84096 MINUTE), 1, 0.05, 60, NULL, 8, 2, 8, 1103),
(19, CONCAT(CONCAT(DATE_FORMAT(NOW() - INTERVAL 17280 MINUTE, '%Y%m'), '-009-E328'), '-L1'), NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 70, NULL, 9, 13, NULL, NULL),
(20, CONCAT(CONCAT(DATE_FORMAT(NOW() - INTERVAL 8640 MINUTE, '%Y%m'), '-010-1905'), '-L1'), NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 165, NULL, 10, 5, NULL, NULL),
(21, CONCAT(CONCAT(DATE_FORMAT(NOW() - INTERVAL 10080 MINUTE, '%Y%m'), '-011-D924'), '-L1'), 'ATTENTE_ECHANTILLON', NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 50, NULL, 11, 1, NULL, NULL);

INSERT INTO validation (id_validation, code, niveau, decision, motif, date_validation, signature, ligne_essai_id, validateur_id) VALUES
(1, 'VAL-E61C1B2C', 1, 'VALIDEE', NULL, (NOW() - INTERVAL 3600 MINUTE), 'aaac0c4cf57233aa26c759a4c027e61d26f645d27e1181f19e4fee22b7e1cf53', 11, 1103),
(2, 'VAL-02534508', 1, 'VALIDEE', NULL, (NOW() - INTERVAL 3600 MINUTE), '8ab5aa2bb60e0bcf0ebb2e4bc39f6f55877b644e62c1884b88714d7836118a04', 12, 1103),
(3, 'VAL-8C43C6C3', 1, 'VALIDEE', NULL, (NOW() - INTERVAL 9360 MINUTE), 'bbec04c00953085ddf50312ce31f1d022a23d79e7189b561fc5ba600fd0d007d', 13, 1103),
(4, 'VAL-EC202935', 2, 'VALIDEE', NULL, (NOW() - INTERVAL 8640 MINUTE), '6f6547c332e84453ba3addadabd6edc292fa5d10528976a5e7a48bfdb86eeebc', 13, 1102),
(5, 'VAL-94FE0847', 1, 'VALIDEE', NULL, (NOW() - INTERVAL 9360 MINUTE), '9c19e914c4930328f86bb1f347a5514e5d6393b6f6e91cb31d2d0fd61936f0d1', 14, 1103),
(6, 'VAL-F29837E8', 2, 'VALIDEE', NULL, (NOW() - INTERVAL 8640 MINUTE), 'f4cb460773a65b1ece32d351564d9344f84232f3c7447e9fb609a72b803a1a2a', 14, 1102),
(7, 'VAL-C9D78332', 1, 'VALIDEE', NULL, (NOW() - INTERVAL 40320 MINUTE), 'dd844781181b295a230613da1dd4bb059bd0aa730babcbbfc911175436c12d06', 15, 1104),
(8, 'VAL-526146B2', 2, 'VALIDEE', NULL, (NOW() - INTERVAL 38880 MINUTE), '1ae463908d4fcd9a09c19109d18ed5be00d6f242b05efc2782ab09b2cf8e873d', 15, 1102),
(9, 'VAL-BF3AB298', 1, 'VALIDEE', NULL, (NOW() - INTERVAL 39168 MINUTE), '3793f6a4023c477ae239433ed212ad088c8e0b5b687461cbaaf4c50af6b26078', 16, 1104),
(10, 'VAL-F35B5A17', 2, 'VALIDEE', NULL, (NOW() - INTERVAL 38880 MINUTE), '8e9e64e6ab2a39c6589522683c948f2a21206b72681ca6a1c10f590fae8f164a', 16, 1102),
(11, 'VAL-D83C6776', 1, 'VALIDEE', NULL, (NOW() - INTERVAL 83520 MINUTE), '817dc9503b87d4422bce89a198dd9f9d48811daa5a19c52e61e5ec15e6f2a3ec', 17, 1103),
(12, 'VAL-A2B6808B', 2, 'VALIDEE', NULL, (NOW() - INTERVAL 82080 MINUTE), 'c7527fa7e5282c1ad56201b19582cf816d8be5272f887256797f9c9baed4573d', 17, 1102),
(13, 'VAL-517BEA80', 1, 'VALIDEE', NULL, (NOW() - INTERVAL 83520 MINUTE), '9e7489b3fd7eb496f4d59a56350723369caa88d84ff6e86a680511a5c3d983f0', 18, 1103),
(14, 'VAL-D4028A2C', 2, 'VALIDEE', NULL, (NOW() - INTERVAL 82080 MINUTE), '2ee97c54b420ef500fb8ebebf966eb4fba63487abfcf9f5c1ce38fe144371657', 18, 1102);

INSERT INTO consommation_lot (ligne_essai_id, lot_id, quantite_consommee) VALUES
(11, 3, 2),
(11, 6, 1),
(12, 6, 1),
(14, 7, 1),
(16, 8, 1),
(16, 9, 1),
(17, 1, 2),
(17, 6, 1),
(18, 3, 2),
(18, 6, 1);

INSERT INTO facture (id_facture, numero, type, date_facture, date_echeance, montant_ht, statut, demande_id, numero_avoir, date_annulation, motif_annulation) VALUES
(1, CONCAT('FAC-', DATE_FORMAT(NOW() - INTERVAL 1152 MINUTE, '%Y%m'), '-001'), 'STANDARD', DATE(NOW() - INTERVAL 1152 MINUTE), (DATE(NOW() - INTERVAL 1152 MINUTE) + INTERVAL 30 DAY), 180, 'IMPAYEE', 2, NULL, NULL, NULL),
(2, CONCAT('FAC-', DATE_FORMAT(NOW() - INTERVAL 4032 MINUTE, '%Y%m'), '-002'), 'STANDARD', DATE(NOW() - INTERVAL 4032 MINUTE), (DATE(NOW() - INTERVAL 4032 MINUTE) + INTERVAL 30 DAY), 230, 'PARTIELLE', 3, NULL, NULL, NULL),
(3, CONCAT('FAC-', DATE_FORMAT(NOW() - INTERVAL 3312 MINUTE, '%Y%m'), '-003'), 'STANDARD', DATE(NOW() - INTERVAL 3312 MINUTE), (DATE(NOW() - INTERVAL 3312 MINUTE) + INTERVAL 30 DAY), 165, 'PAYEE', 4, NULL, NULL, NULL),
(4, CONCAT('FAC-', DATE_FORMAT(NOW() - INTERVAL 5472 MINUTE, '%Y%m'), '-004'), 'STANDARD', DATE(NOW() - INTERVAL 5472 MINUTE), (DATE(NOW() - INTERVAL 5472 MINUTE) + INTERVAL 30 DAY), 115, 'PAYEE', 5, NULL, NULL, NULL),
(5, CONCAT('FAC-', DATE_FORMAT(NOW() - INTERVAL 11232 MINUTE, '%Y%m'), '-005'), 'STANDARD', DATE(NOW() - INTERVAL 11232 MINUTE), (DATE(NOW() - INTERVAL 11232 MINUTE) + INTERVAL 30 DAY), 255, 'PAYEE', 6, NULL, NULL, NULL),
(6, CONCAT('FAC-', DATE_FORMAT(NOW() - INTERVAL 42480 MINUTE, '%Y%m'), '-006'), 'STANDARD', DATE(NOW() - INTERVAL 42480 MINUTE), (DATE(NOW() - INTERVAL 42480 MINUTE) + INTERVAL 30 DAY), 160, 'PAYEE', 7, NULL, NULL, NULL),
(7, CONCAT('FAC-', DATE_FORMAT(NOW() - INTERVAL 85680 MINUTE, '%Y%m'), '-007'), 'STANDARD', DATE(NOW() - INTERVAL 85680 MINUTE), (DATE(NOW() - INTERVAL 85680 MINUTE) + INTERVAL 30 DAY), 110, 'EN_RETARD', 8, NULL, NULL, NULL),
(8, CONCAT('FAC-', DATE_FORMAT(NOW() - INTERVAL 9360 MINUTE, '%Y%m'), '-008'), 'STANDARD', DATE(NOW() - INTERVAL 9360 MINUTE), (DATE(NOW() - INTERVAL 9360 MINUTE) + INTERVAL 30 DAY), 50, 'ANNULEE', 11, CONCAT('AV-', DATE_FORMAT(NOW() - INTERVAL 6480 MINUTE, '%Y%m'), '-001'), (NOW() - INTERVAL 6480 MINUTE), 'Aucun échantillon reçu dans les 48 h suivant l''acceptation, et aucun paiement.');

INSERT INTO facture_ligne (id_ligne, facture_id, ligne_essai_id, designation, montant) VALUES
(1, 1, 4, 'Glycémie à jeun', 50),
(2, 1, 5, 'Hémoglobine glyquée (HbA1c)', 130),
(3, 2, 6, 'pH de l''eau', 40),
(4, 2, 7, 'Coliformes totaux (eau)', 120),
(5, 2, 8, 'Nitrates (eau)', 70),
(6, 3, 9, 'Numération formule sanguine (leucocytes)', 90),
(7, 3, 10, 'Protéine C réactive', 75),
(8, 4, 11, 'Cholestérol total', 60),
(9, 4, 12, 'Créatinine', 55),
(10, 5, 13, 'TSH ultrasensible', 165),
(11, 5, 14, 'Numération formule sanguine (leucocytes)', 90),
(12, 6, 15, 'pH de l''eau', 40),
(13, 6, 16, 'Coliformes totaux (eau)', 120),
(14, 7, 17, 'Glycémie à jeun', 50),
(15, 7, 18, 'Cholestérol total', 60),
(16, 8, 21, 'Glycémie à jeun', 50);

INSERT INTO paiement (id_paiement, code, date_paiement, montant, mode, reference, facture_id, encaisseur_id) VALUES
(1, CONCAT('PAY-', DATE_FORMAT(NOW() - INTERVAL 3888 MINUTE, '%Y%m'), '-001'), (NOW() - INTERVAL 3888 MINUTE), 150, 'VIREMENT', 'VIR-SEN-2290', 2, 1105),
(2, CONCAT('PAY-', DATE_FORMAT(NOW() - INTERVAL 3168 MINUTE, '%Y%m'), '-002'), (NOW() - INTERVAL 3168 MINUTE), 165, 'CARTE', 'TPE-310455', 3, 1105),
(3, CONCAT('PAY-', DATE_FORMAT(NOW() - INTERVAL 5184 MINUTE, '%Y%m'), '-003'), (NOW() - INTERVAL 5184 MINUTE), 115, 'ESPECES', NULL, 4, 1105),
(4, CONCAT('PAY-', DATE_FORMAT(NOW() - INTERVAL 11088 MINUTE, '%Y%m'), '-004'), (NOW() - INTERVAL 11088 MINUTE), 255, 'VIREMENT', 'VIR-AMAL-2207', 5, 1105),
(5, CONCAT('PAY-', DATE_FORMAT(NOW() - INTERVAL 41904 MINUTE, '%Y%m'), '-005'), (NOW() - INTERVAL 41904 MINUTE), 160, 'VIREMENT', 'VIR-SEN-2210', 6, 1105),
(6, CONCAT('PAY-', DATE_FORMAT(NOW() - INTERVAL 85104 MINUTE, '%Y%m'), '-006'), (NOW() - INTERVAL 85104 MINUTE), 40, 'ESPECES', NULL, 7, 1105);

INSERT INTO rapport (id_rapport, numero, version, date_emission, statut, date_signature, cle_pdf, demande_id, signataire_id, date_envoi, date_remise, remis_par, remis_a, remplace_id, motif_revision) VALUES
(1, CONCAT('RAP-', CONCAT(DATE_FORMAT(NOW() - INTERVAL 43200 MINUTE, '%Y%m'), '-007-8956')), 1, (NOW() - INTERVAL 37440 MINUTE), 'ENVOYE', (NOW() - INTERVAL 37440 MINUTE), CONCAT('rapports/lims_nord/', CONCAT('RAP-', CONCAT(DATE_FORMAT(NOW() - INTERVAL 43200 MINUTE, '%Y%m'), '-007-8956')), '_v1_demo.pdf'), 7, 1102, (NOW() - INTERVAL 37440 MINUTE), NULL, NULL, NULL, NULL, NULL),
(2, CONCAT('RAP-', CONCAT(DATE_FORMAT(NOW() - INTERVAL 86400 MINUTE, '%Y%m'), '-008-DE0F')), 1, (NOW() - INTERVAL 80640 MINUTE), 'ENVOYE', (NOW() - INTERVAL 80640 MINUTE), CONCAT('rapports/lims_nord/', CONCAT('RAP-', CONCAT(DATE_FORMAT(NOW() - INTERVAL 86400 MINUTE, '%Y%m'), '-008-DE0F')), '_v1_demo.pdf'), 8, 1102, (NOW() - INTERVAL 80640 MINUTE), NULL, NULL, NULL, NULL, NULL);

INSERT INTO rapport_ligne (rapport_id, ligne_essai_id, essai, methode, resultat, unite, reference, conformite, valide_par) VALUES
(1, 15, 'pH de l''eau', 'Potentiométrie (NM ISO 10523)', '7.6', 'pH', '6.5 – 8.5', 'Conforme', 'Rachid Benali'),
(1, 16, 'Coliformes totaux (eau)', 'Filtration sur membrane (NM ISO 9308-1)', '0', 'UFC/100 mL', '0 – 0', 'Conforme', 'Rachid Benali'),
(2, 17, 'Glycémie à jeun', 'Hexokinase', '1.25', 'g/L', '0.7 – 1.1', 'Non conforme', 'Rachid Benali'),
(2, 18, 'Cholestérol total', 'Enzymatique CHOD-PAP', '1.95', 'g/L', '1.5 – 2', 'Conforme', 'Rachid Benali');

INSERT INTO enquete_satisfaction (id_enquete, code, date_envoi, date_reponse, note_globale, note_delai, note_clarte, note_relation, commentaire, relance_envoyee, demande_id) VALUES
(1, 'SAT-B8EBEC0B', (NOW() - INTERVAL 36720 MINUTE), (NOW() - INTERVAL 34560 MINUTE), 4, 5, 4, 4, 'Service sérieux, à recommander.', 0, 7),
(2, 'SAT-F5F3B768', (NOW() - INTERVAL 79920 MINUTE), NULL, NULL, NULL, NULL, NULL, NULL, 1, 8);

INSERT INTO synthese_ia (id_synthese, code, contenu, date_generation, demande_id) VALUES
(1, 'SYN-6225A7FB', 'Synthèse automatique (non officielle) — pH de l''eau : 7.6 pH; Coliformes totaux (eau) : 0 UFC/100 mL. À interpréter par le médecin au regard du contexte clinique.', (NOW() - INTERVAL 37454 MINUTE), 7),
(2, 'SYN-815831F4', 'Synthèse automatique (non officielle) — Glycémie à jeun : 1.25 g/L (hors valeurs de référence); Cholestérol total : 1.95 g/L. À interpréter par le médecin au regard du contexte clinique.', (NOW() - INTERVAL 80654 MINUTE), 8);

INSERT INTO piece_jointe (id_piece, code, nom_fichier, type_mime, taille, cle_objet, date_ajout, demande_id) VALUES
(1, 'PJ-D741E2AF', 'plan-prelevement-P3.pdf', 'application/pdf', 245760, 'demandes/lims_nord/1/plan-prelevement-P3.pdf', (NOW() - INTERVAL 216 MINUTE), 1);

INSERT INTO evenement_metier (code, type, date_heure, donnees, envoye, nb_tentatives) VALUES
('EVT-91C980BA', 'NOUVELLE_DEMANDE', (NOW() - INTERVAL 216 MINUTE), '{"demandeId": 1, "laboratoire": "nord"}', 1, 1),
('EVT-BB579C85', 'NOUVELLE_DEMANDE', (NOW() - INTERVAL 1440 MINUTE), '{"demandeId": 2, "laboratoire": "nord"}', 1, 1),
('EVT-4EA27A25', 'DEMANDE_ACCEPTEE', (NOW() - INTERVAL 1152 MINUTE), '{"demandeId": 2}', 1, 1),
('EVT-5ECD71E9', 'NOUVELLE_DEMANDE', (NOW() - INTERVAL 4320 MINUTE), '{"demandeId": 3, "laboratoire": "nord"}', 1, 1),
('EVT-EB163C6F', 'DEMANDE_ACCEPTEE', (NOW() - INTERVAL 4032 MINUTE), '{"demandeId": 3}', 1, 1),
('EVT-8E128CF5', 'ECHANTILLON_RECU', (NOW() - INTERVAL 3744 MINUTE), '{"demandeId": 3, "echantillonId": 1}', 1, 1),
('EVT-FA4CE473', 'ESSAI_ATTRIBUE', (NOW() - INTERVAL 3600 MINUTE), '{"ligneEssaiId": 6, "technicienId": 1104}', 1, 1),
('EVT-34B376B0', 'ESSAI_ATTRIBUE', (NOW() - INTERVAL 3600 MINUTE), '{"ligneEssaiId": 7, "technicienId": 1104}', 1, 1),
('EVT-6F266344', 'ESSAI_ATTRIBUE', (NOW() - INTERVAL 3600 MINUTE), '{"ligneEssaiId": 8, "technicienId": 1104}', 1, 1),
('EVT-C35A4FFE', 'NOUVELLE_DEMANDE', (NOW() - INTERVAL 3600 MINUTE), '{"demandeId": 4, "laboratoire": "nord"}', 1, 1),
('EVT-32528B73', 'DEMANDE_ACCEPTEE', (NOW() - INTERVAL 3312 MINUTE), '{"demandeId": 4}', 1, 1),
('EVT-50F1BA52', 'ECHANTILLON_RECU', (NOW() - INTERVAL 3024 MINUTE), '{"demandeId": 4, "echantillonId": 2}', 1, 1),
('EVT-D96F30F3', 'ECHANTILLON_RECU', (NOW() - INTERVAL 3024 MINUTE), '{"demandeId": 4, "echantillonId": 3}', 1, 1),
('EVT-1E19AF9D', 'ESSAI_ATTRIBUE', (NOW() - INTERVAL 2880 MINUTE), '{"ligneEssaiId": 9, "technicienId": 1103}', 1, 1),
('EVT-2BE13A35', 'ESSAI_ATTRIBUE', (NOW() - INTERVAL 2880 MINUTE), '{"ligneEssaiId": 10, "technicienId": 1103}', 1, 1),
('EVT-F6555EC7', 'NOUVELLE_DEMANDE', (NOW() - INTERVAL 5760 MINUTE), '{"demandeId": 5, "laboratoire": "nord"}', 1, 1),
('EVT-94E3D459', 'DEMANDE_ACCEPTEE', (NOW() - INTERVAL 5472 MINUTE), '{"demandeId": 5}', 1, 1),
('EVT-FC439C26', 'ECHANTILLON_RECU', (NOW() - INTERVAL 5184 MINUTE), '{"demandeId": 5, "echantillonId": 4}', 1, 1),
('EVT-E50F72DC', 'ESSAI_ATTRIBUE', (NOW() - INTERVAL 5040 MINUTE), '{"ligneEssaiId": 11, "technicienId": 1103}', 1, 1),
('EVT-A36E078C', 'ESSAI_ATTRIBUE', (NOW() - INTERVAL 5040 MINUTE), '{"ligneEssaiId": 12, "technicienId": 1103}', 1, 1),
('EVT-807D7761', 'NOUVELLE_DEMANDE', (NOW() - INTERVAL 11520 MINUTE), '{"demandeId": 6, "laboratoire": "nord"}', 1, 1),
('EVT-C7DC27A5', 'DEMANDE_ACCEPTEE', (NOW() - INTERVAL 11232 MINUTE), '{"demandeId": 6}', 1, 1),
('EVT-B6457F2A', 'ECHANTILLON_RECU', (NOW() - INTERVAL 10944 MINUTE), '{"demandeId": 6, "echantillonId": 5}', 1, 1),
('EVT-F3FF4F49', 'ECHANTILLON_RECU', (NOW() - INTERVAL 10944 MINUTE), '{"demandeId": 6, "echantillonId": 6}', 1, 1),
('EVT-A150D365', 'ESSAI_ATTRIBUE', (NOW() - INTERVAL 10800 MINUTE), '{"ligneEssaiId": 13, "technicienId": 1103}', 1, 1),
('EVT-0355EA3C', 'ESSAI_ATTRIBUE', (NOW() - INTERVAL 10800 MINUTE), '{"ligneEssaiId": 14, "technicienId": 1103}', 1, 1),
('EVT-EF61A49A', 'NOUVELLE_DEMANDE', (NOW() - INTERVAL 43200 MINUTE), '{"demandeId": 7, "laboratoire": "nord"}', 1, 1),
('EVT-A21D312D', 'DEMANDE_ACCEPTEE', (NOW() - INTERVAL 42480 MINUTE), '{"demandeId": 7}', 1, 1),
('EVT-60F2DD24', 'ECHANTILLON_RECU', (NOW() - INTERVAL 42048 MINUTE), '{"demandeId": 7, "echantillonId": 7}', 1, 1),
('EVT-454669A0', 'ESSAI_ATTRIBUE', (NOW() - INTERVAL 41760 MINUTE), '{"ligneEssaiId": 15, "technicienId": 1104}', 1, 1),
('EVT-610AA1CD', 'ESSAI_ATTRIBUE', (NOW() - INTERVAL 41760 MINUTE), '{"ligneEssaiId": 16, "technicienId": 1104}', 1, 1),
('EVT-86492C43', 'RAPPORT_VALIDE', (NOW() - INTERVAL 37440 MINUTE), '{"rapportId": 1}', 1, 1),
('EVT-9F63C59F', 'DEMANDE_CLOTUREE', (NOW() - INTERVAL 37440 MINUTE), '{"demandeId": 7}', 1, 1),
('EVT-B9ED7AF2', 'NOUVELLE_DEMANDE', (NOW() - INTERVAL 86400 MINUTE), '{"demandeId": 8, "laboratoire": "nord"}', 1, 1),
('EVT-A4FFB4B6', 'DEMANDE_ACCEPTEE', (NOW() - INTERVAL 85680 MINUTE), '{"demandeId": 8}', 1, 1),
('EVT-CB009F4B', 'ECHANTILLON_RECU', (NOW() - INTERVAL 85248 MINUTE), '{"demandeId": 8, "echantillonId": 8}', 1, 1),
('EVT-AEDD2E4E', 'ESSAI_ATTRIBUE', (NOW() - INTERVAL 84960 MINUTE), '{"ligneEssaiId": 17, "technicienId": 1103}', 1, 1),
('EVT-CD05ED44', 'ESSAI_ATTRIBUE', (NOW() - INTERVAL 84960 MINUTE), '{"ligneEssaiId": 18, "technicienId": 1103}', 1, 1),
('EVT-0F682AD0', 'FACTURE_ECHUE', (NOW() - INTERVAL 42480 MINUTE), '{"factureId": 7}', 1, 1),
('EVT-3F967F37', 'RAPPORT_VALIDE', (NOW() - INTERVAL 80640 MINUTE), '{"rapportId": 2}', 1, 1),
('EVT-F115B1B5', 'DEMANDE_CLOTUREE', (NOW() - INTERVAL 80640 MINUTE), '{"demandeId": 8}', 1, 1),
('EVT-4591C682', 'NOUVELLE_DEMANDE', (NOW() - INTERVAL 17280 MINUTE), '{"demandeId": 9, "laboratoire": "nord"}', 1, 1),
('EVT-F3E44153', 'DEMANDE_REFUSEE', (NOW() - INTERVAL 16560 MINUTE), '{"demandeId": 9}', 1, 1),
('EVT-D4A38ADD', 'NOUVELLE_DEMANDE', (NOW() - INTERVAL 8640 MINUTE), '{"demandeId": 10, "laboratoire": "nord"}', 1, 1),
('EVT-B1695BF5', 'NOUVELLE_DEMANDE', (NOW() - INTERVAL 10080 MINUTE), '{"demandeId": 11, "laboratoire": "nord"}', 1, 1),
('EVT-79DB2B8A', 'DEMANDE_ACCEPTEE', (NOW() - INTERVAL 9360 MINUTE), '{"demandeId": 11}', 1, 1);

SET FOREIGN_KEY_CHECKS = 1;
