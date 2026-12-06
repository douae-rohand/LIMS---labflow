# Audit complet LabFlow LIMS

| | |
|---|---|
| Date | 24 novembre 2026 |
| Branche | `super-admin-gestion-labo` (commit `2ba5e0d`) |
| Périmètre | Backend, frontend, migrations, base réelle, n8n, IA, tous les espaces |
| Code modifié | **Aucun** (ce fichier est le seul ajouté) |

## Sommaire

1. [Méthode et limites](#1-méthode-et-limites)
2. [Résumé](#2-résumé)
3. [Dashboard Super Admin lent](#3-dashboard-super-admin-lent)
4. [Problèmes critiques](#4-problèmes-critiques)
5. [Statuts métier](#5-statuts-métier)
6. [Flux métier et ruptures entre espaces](#6-flux-métier-et-ruptures-entre-espaces)
7. [Audit par espace](#7-audit-par-espace)
8. [Sécurité et droits](#8-sécurité-et-droits)
9. [Audit, historique et temps réel](#9-audit-historique-et-temps-réel)
10. [n8n](#10-n8n)
11. [IA](#11-ia)
12. [Base de données et migrations](#12-base-de-données-et-migrations)
13. [Qualité et exploitation](#13-qualité-et-exploitation)
14. [Ce qui est correct](#14-ce-qui-est-correct)
15. [Plan de correction](#15-plan-de-correction)
16. [Corrections apportées au premier audit](#16-corrections-apportées-au-premier-audit)

---

## 1. Méthode et limites

**Niveau de preuve indiqué dans ce document**

| Marque | Signification |
|---|---|
| 🔬 **Constaté** | Observé sur l'application, la base ou n8n en fonctionnement |
| 📖 **Code** | Établi par lecture du code, non rejoué |

**Ce qui a été fait**

- Services actifs : MySQL (3306), backend (8081), n8n (5678), frontend (5173). **MinIO (9000) était arrêté.**
- Base lue en transaction `READ ONLY` : `lims_central`, `lims_atlas`, `lims_nord`, `lims_laboratoire_oasis`.
- Base n8n lue en lecture seule : 10 workflows et 30 exécutions.
- 113 routes `GET` appelées sans connexion et avec 6 comptes de démo (administrateur, responsable, technicien, accueil, client d'Atlas, technicien de Nord).

**Effets de l'audit sur les données**

- Les connexions de test ont créé des lignes `refresh_token`. Une déconnexion a été envoyée pour chaque session.
- `GET /api/planifications/suivi` recalcule les scores d'anomalie et les écrit en base s'ils ont changé (défaut IA-2). Les scores n'ont pas été comparés avant et après.

**Ce qui n'a pas été testé**

- L'espace Super Admin connecté : son mot de passe n'est pas une valeur de démo, il n'a pas été utilisé. La durée du dashboard n'a donc pas été mesurée de bout en bout ; ses sondes l'ont été.
- Les actions d'écriture (accepter, encaisser, valider, signer…).
- Les écrans dans un navigateur. Les constats d'interface viennent du code et des réponses de l'API.
- Les appels au modèle d'IA, les exports et les PDF.

---

## 2. Résumé

Le parcours nominal existe et s'enchaîne : demande → acceptation → facture → paiement → réception → affectation → saisie → validation → rapport. Les droits par rôle sont bien posés sur la majorité des routes.

Les 10 problèmes les plus graves :

| # | Problème | Preuve |
|---|---|---|
| 1 | La **date de soumission est écrasée** quand le statut change | 🔬 |
| 2 | L'export des employés **mélange tous les laboratoires** | 🔬 requête, 📖 code |
| 3 | Un technicien peut **fixer un résultat ou un statut sans contrôle** par d'anciennes routes | 📖 |
| 4 | Les **chiffres de facturation sont faux** (factures annulées comptées) | 🔬 |
| 5 | Les **relances de factures n8n échouent toutes** | 🔬 |
| 6 | Les **alertes de stock n8n ne partent jamais** | 🔬 |
| 7 | L'**historique de la demande** perd presque toutes ses étapes | 🔬 |
| 8 | Une demande tout en NON_REALISABLE ou à 0 MAD est **bloquée définitivement** | 📖 |
| 9 | Le **rapport n'affiche pas l'identité du patient** | 📖 |
| 10 | Des **comptes de démo à mot de passe public** sont actifs | 🔬 |

---

## 3. Dashboard Super Admin lent

### 3.1 Cause

Après la connexion, la page attend une réponse unique. Pour la construire, le backend teste 5 services externes **l'un après l'autre**, puis attend le tout **sans délai maximum**.

| Étape | Emplacement |
|---|---|
| Sondes en série : base, n8n, MinIO, SendGrid, SMTP | [TableauBordService.java:337](backend/src/main/java/com/backend/modules/plateforme/service/TableauBordService.java#L337) |
| Attente sans délai : `services.join()` | [TableauBordService.java:207](backend/src/main/java/com/backend/modules/plateforme/service/TableauBordService.java#L207) |
| Verrou : les autres requêtes attendent la première | [TableauBordService.java:140](backend/src/main/java/com/backend/modules/plateforme/service/TableauBordService.java#L140) |
| Connexion et identification Gmail réelles | [SmtpMailClient.java:121](backend/src/main/java/com/backend/integration/smtp/SmtpMailClient.java#L121) |
| Abandon côté navigateur après 10 s | [axios.ts:120](frontend/src/api/axios.ts#L120) |
| Toute la page cachée pendant l'attente | [TableauDeBord.tsx:53](frontend/src/features/super-admin/TableauDeBord.tsx#L53) |

### 3.2 Mesures 🔬

| Sonde | n8n arrêté (1er audit) | n8n démarré (aujourd'hui) |
|---|---|---|
| n8n | 2,12 s | **0,002 s** |
| MinIO (arrêté) | 2,04 s | **2,25 s** |
| SMTP Gmail, sans l'identification | non mesuré | **0,6 à 0,8 s** |
| Total minimal | 4,2 s + SMTP | **environ 3 s + identification Gmail** |

**Aujourd'hui, la part mesurée la plus longue est MinIO arrêté** (2,25 s). Le vrai danger reste SMTP : délai de 10 s **par phase** (connexion, lecture, écriture). n8n a déjà reçu 5 « Connection closed unexpectedly » à l'envoi d'e-mail le 23 novembre.

### 3.3 Scénario du pire 📖

1. La construction dépasse 10 s : axios abandonne.
2. React Query réessaie 3 fois (1 + 2 + 4 s d'attente). Chaque essai attend derrière le verrou.
3. Le squelette reste affiché jusqu'à **environ 47 s**, puis « n'a pas pu être chargé ».

### 3.4 Ce qui aggrave

- **Connexions** 🔬 : 41 connexions MySQL pour 3 laboratoires (10 par schéma, central compris). Limite : 151. Saturation vers **14 laboratoires**. `spring.datasource.hikari.*` n'est pas appliqué aux pools des laboratoires ([TenantDataSourceRegistry.java](backend/src/main/java/com/backend/common/tenant/TenantDataSourceRegistry.java)).
- **4 threads partagés** entre les sondes et les lectures des laboratoires ([ligne 96](backend/src/main/java/com/backend/modules/plateforme/service/TableauBordService.java#L96)). Le délai de 3 s démarre dès la mise en file : un laboratoire sain peut être affiché « INACCESSIBLE » et le rester 45 s.
- **Démarrage** : migrations et indexation IA de tous les laboratoires juste avant le premier login.
- **Temps réel** : les événements sur les demandes, analyses, factures ou la plateforme invalident ce cache côté navigateur ([TempsReel.tsx](frontend/src/features/shell/TempsReel.tsx)).

### 3.5 Affichage correct attendu

1. Trois appels séparés : statistiques, activité des laboratoires, état des services. Chacun a son squelette et son erreur.
2. Sondes en parallèle, 1,5 s maximum chacune. Pas d'identification SMTP pendant la requête.
3. Rafraîchissement planifié côté serveur ; la dernière valeur connue s'affiche tout de suite.
4. `retry: 1` pour cet appel.
5. Petits pools par laboratoire (minimum 0, maximum 3).

### 3.6 Erreurs de contenu du dashboard 📖

- Le taux de clôture divise par **toutes** les demandes, refusées et annulées comprises ([ligne 237](backend/src/main/java/com/backend/modules/plateforme/service/TableauBordService.java#L237)).
- Domaines affichés en codes ; mois sans demande absents de la courbe.
- Laboratoires SUSPENDU non comptés dans les statistiques.
- Message n8n fixe, sans lien avec l'état réel.

---

## 4. Problèmes critiques

### C1. La date de soumission est écrasée 🔬 (nouveau)

`demande.date_soumission` est une colonne `TIMESTAMP ... ON UPDATE CURRENT_TIMESTAMP`. MariaDB ajoute cette règle seul, car `explicit_defaults_for_timestamp = 0`. Toute mise à jour SQL qui ne fixe pas cette colonne la remplace par l'heure courante.

**Déclencheurs**

- [DemandeRepository.java:107](backend/src/main/java/com/backend/modules/demande/repository/DemandeRepository.java#L107), [140](backend/src/main/java/com/backend/modules/demande/repository/DemandeRepository.java#L140) et [153](backend/src/main/java/com/backend/modules/demande/repository/DemandeRepository.java#L153) : annulation, EN_COURS, EN_VALIDATION.
- [DelaiEchantillonsPatient.java:108](backend/src/main/java/com/backend/modules/accueil/service/DelaiEchantillonsPatient.java#L108) : refus à 48 h.
- Migration tenant V37 : reclassement des statuts.

**Preuves dans `lims_atlas`**

| Demande | Statut | Date de décision | Date de soumission (fausse) |
|---|---|---|---|
| 202611-009-A7E1 | EN_VALIDATION | 05/11 03:51 | **20/11 13:18** |
| 202611-018-0540 | EN_VALIDATION | 20/11 13:14 | **20/11 14:06** |
| 202611-001-FFEA | PLANIFIEE | 10/11 16:56 | **23/11 11:41** |
| 202611-014-D35A | ECHANTILLONS_RECUS | 11/11 10:28 | **23/11 11:41** |
| 202611-013, 015 et 017 | REFUSEE | — | **égale à l'heure du refus** |

Pour 202611-018-0540, le journal donne la vraie heure de dépôt : **13:14:39**. La colonne contient 14:06:22, l'heure exacte du passage EN_VALIDATION.

**Conséquences** : tri des listes, statistiques mensuelles, délais et dates montrées au client faux. La demande paraît déposée après avoir été acceptée.

**Même règle sur** `validation.date_validation`, `paiement.date_paiement`, `journal_audit.date_action`, `synthese_ia.date_generation`, `evenement_metier.date_heure`, `notification.date_creation`, `demande_integration.date_demande`. Je n'ai pas trouvé d'écriture en masse sur ces tables dans le code, mais un `UPDATE` direct y aurait le même effet.

### C2. Export des employés de tous les laboratoires

`listeEmployes` n'a aucun filtre laboratoire ([ProduitRepository.java:26](backend/src/main/java/com/backend/modules/produit/repository/ProduitRepository.java#L26), appelé par [ExportService.java:204](backend/src/main/java/com/backend/export/service/ExportService.java#L204)). Le rôle ADMINISTRATEUR possède `EXPORT_EMPLOYES` 🔬.

🔬 La requête équivalente, exécutée en base, renvoie ensemble les employés d'Atlas **et** de Nord (avec leurs e-mails). Le téléchargement lui-même n'a pas été lancé, pour ne pas écrire dans le journal.

### C3. Anciennes routes qui contournent les règles 📖

| Route | Rôles qui ont le droit | Effet |
|---|---|---|
| `PATCH /api/essais/{id}/resultat` ([EssaiService.java:71](backend/src/main/java/com/backend/modules/essai/service/EssaiService.java#L71)) | technicien, responsable | Passe **n'importe quelle** analyse à TERMINE. Ni propriétaire ni état vérifiés. Les limites viennent du navigateur. |
| `POST /api/essais` ([EssaiService.java:52](backend/src/main/java/com/backend/modules/essai/service/EssaiService.java#L52)) | technicien, responsable | Ajoute une analyse à 0 MAD |
| `PATCH /api/planifications/{id}/statut` ([PlanificationService.java:146](backend/src/main/java/com/backend/modules/planification/service/PlanificationService.java#L146)) | technicien, responsable, admin | Change l'état sans paiement ni échantillon |
| `POST /api/echantillons` ([EchantillonService.java:48](backend/src/main/java/com/backend/modules/echantillon/service/EchantillonService.java#L48)) | accueil | Deuxième réception, non liée aux analyses |
| `/api/conformite` (écriture) | technicien, responsable, admin | Bascule la conformité et écrase le motif, sans historique |

Je n'ai trouvé aucun appel à ces routes dans le frontend : elles peuvent être supprimées.

### C4. Chiffres de facturation faux 🔬

Les factures ANNULEE restent comptées ([FactureRepository.java:115-132](backend/src/main/java/com/backend/modules/facturation/repository/FactureRepository.java#L115)). Mesuré sur Atlas :

| Indicateur | Admin affiche | Valeur correcte | Accueil affiche |
|---|---|---|---|
| Facturé | **2 665 MAD** | 2 470 MAD | — |
| Reste à encaisser | **2 075 MAD** | 1 880 MAD | **1 880 MAD** |
| Factures impayées | **14** | 12 | **12** |

L'admin et l'accueil **se contredisent** pour le même laboratoire. L'écart (195 MAD, 2 factures) correspond exactement aux deux factures annulées.

### C5. Demande bloquée si toutes les analyses sont NON_REALISABLE 📖

- Aucun rapport possible ([RapportService.java:195](backend/src/main/java/com/backend/modules/rapport/service/RapportService.java#L195)).
- EN_VALIDATION n'est atteint que depuis EN_COURS ([TechnicienService.java:902](backend/src/main/java/com/backend/modules/technicien/service/TechnicienService.java#L902)).
- Ni clôture, ni avoir, ni notification.

### C6. Demande à 0 MAD impossible à affecter 📖

Pas de facture si le total est 0, mais un paiement est exigé pour affecter ([AffectationAnalysesService.java:115](backend/src/main/java/com/backend/modules/planification/service/AffectationAnalysesService.java#L115)).

### C7. Rapport sans identité du patient

📖 Le PDF n'imprime que la ligne « Client » ([RapportPdfService.java:91](backend/src/main/java/com/backend/modules/rapport/service/RapportPdfService.java#L91)). Patient sur place : « — ». Patient d'une clinique : seul le nom de la clinique. La date et la référence du prélèvement manquent aussi.

🔬 Les 4 rapports ENVOYE d'Atlas (données de démo) n'ont **pas de PDF stocké** (`cle_pdf` NULL). Le téléchargement recompose alors un PDF **non signé** 📖.

### C8. Comptes de démo actifs 🔬

Les comptes `@labflow.ma` de la migration centrale V21 sont actifs, et le mot de passe écrit dans le dépôt permet de se connecter (6 connexions réussies sur 6). Cette migration s'applique à **tous** les environnements.

### C9. Aucun verrou sur les opérations sensibles 📖

Aucun `@Version`. Accepter ou refuser, encaisser et numéroter (MAX+1) peuvent s'exécuter deux fois en parallèle : double paiement, numéros en double refusés par la base.

### C10. Laboratoire actif sans aucun utilisateur 🔬 (nouveau)

« Laboratoire Oasis » est **ACTIF** et publié dans le catalogue public avec 5 analyses en base, mais son seul compte est **inactif**. Un client pourrait y déposer une demande que personne ne peut traiter. Il faut publier un laboratoire seulement après l'activation de son administrateur et d'un responsable.

### C11. Historique de la demande incomplet 🔬

Voir la [section 9](#9-audit-historique-et-temps-réel).

### C12. Relances et alertes n8n en échec 🔬

Voir la [section 10](#10-n8n).

---

## 5. Statuts métier

### 5.1 Demande

Liste : NOUVEAU → ACCEPTEE → ECHANTILLONS_RECUS → PLANIFIEE → EN_COURS → EN_VALIDATION → TERMINEE, plus REFUSEE et ANNULEE. Frontend et backend utilisent la même liste ✅.

| Verdict | Constat | Preuve |
|---|---|---|
| ❌ | Règle des 48 h : REFUSEE sur une demande **déjà ACCEPTEE**. Le bon statut est ANNULEE. | 🔬 3 cas |
| ❌ | Cette règle ignore les demandes des clients avec compte : elles n'expirent jamais. | 📖 |
| ❌ | Un patient ayant payé en partie n'expire jamais non plus. | 📖 |
| ❌ | Après acceptation, personne ne peut annuler ni rembourser. | 📖 |
| ❌ | Indicateur « acceptées » : **3** affichées, pour 15 demandes acceptées puis avancées (3 + 1 + 1 + 2 + 3 + 5). | 🔬 |
| ❌ | EN_VALIDATION inaccessible depuis PLANIFIEE. | 📖 |
| ⚠️ | Frise client : un refus s'affiche toujours à l'étape 1 ([FriseStatuts.tsx:37](frontend/src/components/demandes/client/FriseStatuts.tsx#L37)). | 📖 |
| ⚠️ | Réception partielle : la demande reste ACCEPTEE. Cas réel : demande 6, avec un échantillon conforme et un non conforme. | 🔬 |
| ⚠️ | 4 demandes NOUVEAU depuis 13 à 15 jours : aucune relance ni expiration. | 🔬 |

### 5.2 Analyse

| Statut | Responsable / accueil | Technicien / client | Verdict |
|---|---|---|---|
| `NULL` (17 lignes sur 50 à Atlas) 🔬 | déduit | déduit | ⚠️ vrai statut manquant |
| ATTENTE_ECHANTILLON | « À affecter » / « Planifiée » | « En attente d'échantillon » **même reçu** | ❌ |
| EN_COURS | En cours | En cours | ✅ |
| TERMINE | « Résultat saisi » | « Terminé » | ❌ signifie *validé techniquement* |
| NON_REALISABLE | Non réalisable | Non réalisable | ⚠️ bloque la demande (C5) |

🔬 **Preuve** : les analyses 39 et 16 du technicien ont un échantillon **conforme reçu**. Son tableau de bord les compte pourtant dans `enAttenteEchantillonCount: 2`.

🔬 **Données incohérentes** : la demande 7 (Atlas) et la demande 3 (Nord) contiennent une analyse TERMINE **sans validation technique**. Elles viennent des données de démo, mais l'ancienne route `resultat` (C3) produit le même état. Une telle analyse n'est comptée ni « à saisir » ni « à valider ».

Autres défauts :

- **Échéance** : date d'affectation + durée de l'analyse, sans tenir compte de la date prévue ([LigneTravailAssembleur.java:124](backend/src/main/java/com/backend/modules/planification/service/LigneTravailAssembleur.java#L124)). 🔬 La NFS de la demande 7 était prévue le 10/11 ; son échéance calculée est le **08/11 à 07:00**, 45 minutes après l'affectation.
- « En retard » masque le vrai statut côté responsable 📖.
- `date_debut` sert à la fois de date prévue et de début réel 📖.
- Trois règles différentes pour CRITIQUE ; une valeur non numérique devient « CONFORME » 📖.
- Libellés « Hors norme » et « Non conforme » mélangés 📖.

### 5.3 Indicateurs du responsable 🔬 (nouveau)

| Indicateur | Affiché | Constat |
|---|---|---|
| Analyses à affecter | **10** | Compte toute analyse sans technicien. Le badge du menu vaut **0** : rien n'a à la fois un paiement et un échantillon conforme. |
| Analyses en cours | **5** | Seulement **2** sont EN_COURS ; 3 ne sont pas démarrées |
| État du paiement | `null` dans le suivi | La planification, elle, renvoie `NON_PAYEE` |

Le clic sur « 10 à affecter » mène donc à une liste où rien n'est affectable ([SuiviResponsableService.java:37](backend/src/main/java/com/backend/modules/planification/service/SuiviResponsableService.java#L37)).

### 5.4 Facture

| Statut | Constat | Verdict |
|---|---|---|
| EMISE | Jamais écrit. Le filtre renvoie **0** résultat 🔬 | ❌ à supprimer |
| IMPAYEE | Statut de départ | ✅ |
| PARTIELLE | N'existe pas. FAC-202611-008 : **50 / 150 payés, reste IMPAYEE** 🔬 | ❌ |
| EN_RETARD | FAC-202610-009 : EN_RETARD avec 100 / 230 payés 🔬. L'API client ne renvoie jamais EN_RETARD 📖 | ❌ |
| PAYEE | Deux chemins : l'admin paie tout, la caisse accepte du partiel 📖 | ⚠️ |
| ANNULEE | L'API sait filtrer (2 résultats 🔬), mais l'écran refuse la valeur ([index.tsx:44](frontend/src/routes/app/facturation/index.tsx#L44)) | ❌ |

- Le tableau affiche EMISE comme « Impayée » ; le panneau affiche « Émise » 📖.
- Une facture annulée empêche d'en émettre une nouvelle 📖.
- 🔬 La demande 15 est facturée **245 MAD, dont 120 MAD d'analyse NON_REALISABLE**, sans avoir (données de démo).
- 🔬 Encaisseur affiché « Encaisseur #1006 » au lieu du nom.
- 🔬 Un client de deux laboratoires voit deux factures **FAC-202611-003** différentes.

### 5.5 Autres objets

| Objet | Constat | Verdict |
|---|---|---|
| Rapport | BROUILLON et ARCHIVE jamais utilisés ; version toujours 1 ; date d'envoi non stockée | ❌ |
| Validation | EN_ATTENTE jamais utilisé | ⚠️ |
| Lot de stock | Le code ne pose jamais PERIME ni EPUISE. Les lots visibles dans ces états viennent de la démo 🔬 | ❌ |
| Non-conformité | 🔬 Le filtre CLOTUREE renvoie des **échantillons conformes** (ECH-202611-001, 003, 004…) | ❌ |
| Planification | Statut fictif, conversion avec perte | ❌ |
| Demande d'intégration | EN_ATTENTE réutilisé après compléments | ⚠️ |
| Laboratoire | « ACTIF » ne vérifie pas qu'un compte est utilisable (C10) | ⚠️ |
| Employé, notification | Cohérents | ✅ |

Tous les statuts sont du texte libre en base, sans contrainte CHECK.

---

## 6. Flux métier et ruptures entre espaces

| # | De → vers | Rupture | Preuve |
|---|---|---|---|
| F1 | Public → laboratoire | Laboratoire commandable sans personnel | 🔬 |
| F2 | Client → accueil | Demande enregistrée avant ses pièces jointes : recommencer crée un doublon | 📖 |
| F3 | Responsable → client | E-mail de décision confié à n8n seul. Si n8n est arrêté, aucun e-mail ([DemandeService.java:678](backend/src/main/java/com/backend/modules/demande/service/DemandeService.java#L678)) | 📖 |
| F4 | Accueil → responsable | Échantillon reçu, facture impayée : l'analyse compte « à affecter » sans l'être | 🔬 |
| F5 | Accueil → technicien | Échantillon reçu, mais « En attente d'échantillon » | 🔬 |
| F6 | Accueil → client | Échantillon non conforme : l'analyse attend sans fin | 🔬 demande 6 |
| F7 | Technicien → responsable | Pas de notification après la validation technique | 📖 |
| F8 | Technicien → caisse | NON_REALISABLE sans correction de facture | 📖, 🔬 demande 15 |
| F9 | Responsable → technicien | Analyse corrigée encore comptée « à corriger » | 🔬 |
| F10 | Responsable → patient | Patient sans compte : aucun circuit de remise du rapport | 📖 |
| F11 | Laboratoire → client | Relance de facture jamais envoyée | 🔬 |
| F12 | Stock → admin | Alerte de stock jamais envoyée | 🔬 |
| F13 | Tous → tous | Mises à jour directes sans événement temps réel propre | 📖 |

**Détail F9** 🔬 : l'analyse 20 a été revalidée le 20/11 (`TECHNIQUE_VALIDEE`). Le tableau de bord du technicien l'affiche toujours dans `essaisRetournesCorrectionIds: [20]`.

---

## 7. Audit par espace

Gravité : 🔴 critique, 🟠 majeur, 🟡 moyen, ⚪ mineur. Sauf mention 🔬, les constats viennent du code.

### 7.1 Public et connexion

| Gravité | Constat |
|---|---|
| 🟠 | Aucune limite de tentatives sur le login. Inscription et réinitialisation en ont une. |
| 🟠 | Deux onglets renouvelant la session ensemble ferment toutes les sessions ([RefreshTokenService.java:91](backend/src/main/java/com/backend/modules/auth/service/RefreshTokenService.java#L91)) |
| 🟠 | Confirmation d'intégration envoyée **pendant** la requête : le formulaire peut échouer alors que la demande est enregistrée |
| 🟠 | La déconnexion ne vide pas le cache de données |
| 🟡 | 🔬 Swagger et `/v3/api-docs` publics (réponse 200) |
| ⚪ | « Laboratoire désactivé » affiché comme une erreur générique ; page 404 en anglais |

### 7.2 Super Admin

| Gravité | Constat |
|---|---|
| 🔴 | Dashboard lent (section 3) |
| 🟠 | Laboratoire créé dans la transaction centrale : base orpheline en cas d'échec ; pas de verrou contre un double traitement |
| 🟡 | Réception des compléments jamais auditée : l'acteur n'est pas un utilisateur |
| 🟡 | Ne reçoit pas les événements DEMANDES en temps réel |
| ⚪ | Faute dans `MODIFIER_ADMINISTRATE_LABORATOIRE` |

### 7.3 Administrateur du laboratoire

| Gravité | Constat |
|---|---|
| 🔴 | 🔬 Chiffres de facturation faux (C4) |
| 🔴 | Export des employés de tous les laboratoires (C2) |
| 🟠 | Un essai utilisé **ne peut pas être désactivé**. Le message dit pourtant qu'il « ne peut être que désactivé » ([CatalogueAdminService.java:180](backend/src/main/java/com/backend/modules/catalogue/service/CatalogueAdminService.java#L180)) |
| 🟠 | 🔬 Journal d'audit **non trié** : la première page commence en septembre 2026, ni par le plus ancien ni par le plus récent. Aucun tri dans [AuditAdminController.java:47](backend/src/main/java/com/backend/common/audit/controller/AuditAdminController.java#L47) ni dans la requête |
| 🟠 | Un RETOUR de stock **remplace** la quantité ([StockAdminService.java:149](backend/src/main/java/com/backend/modules/produit/service/StockAdminService.java#L149)) |
| 🟠 | Changer le rôle d'un technicien laisse ses analyses ouvertes et ses sessions actives |
| 🟠 | 🔬 L'administrateur possède `VALIDATION_GERER` et `RAPPORTS_GERER` : pas de séparation entre gestion et décision sur les résultats |
| 🟡 | 🔬 2 techniciens sur 3 à Atlas n'ont aucun domaine |
| 🟡 | Suppression d'essai : compare les identifiants entre laboratoires, d'où de faux blocages |
| 🟡 | Impossible de vider une limite ; le filtre par domaine ignore la recherche |
| 🟡 | L'alerte « factures en retard » ouvre une liste non filtrée |
| 🟡 | Routes facturation, satisfaction et paramètres liées au rôle : une permission déléguée ne sert pas |
| ⚪ | Export « Montant TTC » contenant le HT |

### 7.4 Accueil et caisse

| Gravité | Constat |
|---|---|
| 🟠 | 🔬 Analyse à échantillon non conforme : reste en attente (demande 6) ; aucune action de clôture dans le code |
| 🟠 | Annuler un paiement reste possible après affectation ou envoi du rapport, sans informer le client |
| 🟠 | Nature de l'échantillon non comparée aux exigences |
| 🟠 | Échec de la facture automatique : seulement un log |
| 🟠 | 🔬 L'accueil peut lire `/api/validations/essai/{id}`, `/api/essais/{id}`, `/api/rapports/{id}` |
| 🟠 | Patient sans compte : rapport non remis |
| 🟡 | Consentement CNDP enregistré « oui » sans preuve |
| 🟡 | Création client et laboratoire non atomique |

### 7.5 Responsable

| Gravité | Constat |
|---|---|
| 🟠 | 🔬 Indicateurs contradictoires (5.3) |
| 🟠 | Validation en un clic d'un résultat critique, sans confirmation |
| 🟠 | Plus de 5 affectations : erreur affichée alors qu'elles sont enregistrées, si n8n est arrêté (2 s par ligne) |
| 🟠 | Rapport envoyable impayé ; limites, unités et méthode non figées ; pas de version corrigée |
| 🟡 | Réaffecter une analyse EN_COURS garde l'ancien état |
| 🟡 | Pas de notification quand un rapport est prêt |
| 🟡 | « Renvoi transmis à n8n » affiché même n8n arrêté |

### 7.6 Technicien

| Gravité | Constat |
|---|---|
| 🔴 | Anciennes routes d'écriture sans contrôle (C3) |
| 🟠 | 🔬 Libellé « En attente d'échantillon » faux |
| 🟠 | 🔬 Compteur « à corriger » faux |
| 🟠 | 🔬 Lit les factures (`/api/factures/{id}`) et les demandes de tout le laboratoire |
| 🟠 | L'import CSV refuse les valeurs commençant par « - » : résultats négatifs impossibles |
| 🟠 | Le motif partagé entre commentaire et non-réalisation s'écrase |
| 🟠 | Deux validations techniques différentes ; celle utilisée ne prévient pas le responsable |
| 🟡 | Filtrage après pagination ; temps déclaré irréversible |
| 🟡 | Sans domaine : affiché « Tous » côté responsable, alors que le backend refuse l'affectation |

### 7.7 Client

| Gravité | Constat |
|---|---|
| 🔴 | 🔬 Date de dépôt fausse sur ses demandes (C1) |
| 🟠 | 🔬 Historique incomplet (section 9) |
| 🟠 | Type et taille des fichiers non vérifiés côté serveur |
| 🟠 | Synthèse IA visible sans validation humaine |
| 🟡 | 🔬 Anciennes routes sans en-tête de laboratoire : **erreur 500** (`/api/demandes`, `/api/factures/mes`, `/api/rapports/{id}`…) au lieu d'une erreur claire |
| 🟡 | Actions affichées en code brut : 4 libellés seulement |

---

## 8. Sécurité et droits

**Matrice testée** 🔬 : 113 routes `GET`, 6 comptes et l'anonyme.

| Contrôle | Résultat |
|---|---|
| Routes protégées sans connexion | ✅ 401 |
| Routes Super Admin avec les autres rôles | ✅ 403 |
| Routes client avec le personnel | ✅ 403 |
| Employé d'un autre laboratoire | ✅ lit seulement son propre schéma |
| Routes `GET` sans droit précis | ❌ voir ci-dessous |

**Routes lisibles par tout le personnel, quel que soit le rôle** 🔬

`/api/demandes/{id}`, `/api/echantillons/{id}`, `/api/echantillons/demande/{id}`, `/api/essais/{id}`, `/api/essais/echantillon/{id}`, `/api/factures/{id}`, `/api/planifications/{id}`, `/api/planifications/demande/{id}`, `/api/rapports/{id}`, `/api/rapports/demande/{id}`, `/api/validations/essai/{id}`.

Ce n'est pas une fuite entre laboratoires, mais un manque de droit par rôle.

**Autres points**

- Secrets par défaut dans `application.yaml` : clé JWT, MinIO, keystore de signature 📖.
- `app.demo-seed` actif par défaut 📖.
- `N8N_WEBHOOK_BASE_URL` en double dans `backend/.env` 🔬.
- Le filtre JWT lit la base à chaque requête et absorbe les exceptions 📖.

---

## 9. Audit, historique et temps réel

### 9.1 Historique de la demande incomplet 🔬

Demande **202611-018-0540**, vue par le client et par l'accueil : **2 étapes** (soumise, acceptée). Le journal contient aussi réception, encaissement, affectation, démarrage, saisie, validation technique et passage EN_VALIDATION.

| Cause | Emplacement |
|---|---|
| Écriture avec `Demande#24` | [AvancementDemandeService.java:47](backend/src/main/java/com/backend/modules/demande/service/AvancementDemandeService.java#L47), [TechnicienService.java:644](backend/src/main/java/com/backend/modules/technicien/service/TechnicienService.java#L644) et [911](backend/src/main/java/com/backend/modules/technicien/service/TechnicienService.java#L911) |
| Lecture avec `lims_atlas/Demande#24` | [DemandeService.java:459](backend/src/main/java/com/backend/modules/demande/service/DemandeService.java#L459), [SuiviAccueilService.java:92](backend/src/main/java/com/backend/modules/accueil/service/SuiviAccueilService.java#L92) |
| Événements non rattachés à la demande | objets `LigneEssai#`, `Echantillon#`, `Facture#` |

### 9.2 Statuts avant et après toujours vides 🔬 (nouveau)

Côté client, `extraireStatut` cherche `"statut":"` ([DemandeService.java:1228](backend/src/main/java/com/backend/modules/demande/service/DemandeService.java#L1228)). La base contient `{"statut": "NOUVEAU"}` **avec une espace** : la recherche échoue. Sur la demande testée, l'API renvoie `statutAvant` et `statutApres` à `null` pour toutes les étapes, côté client comme côté accueil.

### 9.3 Statut précédent inventé 🔬

`DEMANDE_EN_COURS` note toujours « ACCEPTEE » comme statut précédent. Dans le journal, la ligne 335 pose PLANIFIEE et la ligne 336 écrit `ACCEPTEE → EN_COURS`.

### 9.4 Laboratoire absent

- 🔬 Les demandes créées par un client ont `laboratoire_id` NULL (lignes 251 et 287). [JournalAuditService.java:62](backend/src/main/java/com/backend/common/audit/JournalAuditService.java#L62) retire `lims_` avant de chercher le schéma, donc ne trouve rien. Elles restent visibles de l'admin grâce au préfixe de l'objet.
- 📖 **17 actions de laboratoire** écrivent sans laboratoire **ni** préfixe : l'admin ne les voit pas.

| Fichier (lignes) | Actions invisibles |
|---|---|
| `CatalogueAdminService` (112, 153, 169, 190, 213, 242, 263, 285) | Essais et domaines |
| `StockAdminService` (69, 90, 108, 141, 175) | Produits, lots, ajustements |
| `FacturationAdminService` (262) | Encaissement par l'admin |
| `ExportService` (89) | Exports de données |
| `LaboratoireParametresService` (131) | Paramètres du laboratoire |
| `MotDePasseService` (73) | Changement de mot de passe |

### 9.5 Autres

- Le filtre par type d'objet ne reconnaît pas `schema/Facture#` ([JournalAuditRepository.java:53](backend/src/main/java/com/backend/common/audit/JournalAuditRepository.java#L53)) 📖.
- Audit perdu si l'acteur est absent ou inconnu ([JournalAuditEcriture.java:35](backend/src/main/java/com/backend/common/audit/JournalAuditEcriture.java#L35)) 📖.
- 🔬 Le journal contient deux cycles complets de la demande 6 (23/11) jusqu'à TERMINEE, alors qu'elle est ACCEPTEE en base. Le journal et la base ne concordent plus, sans doute après un essai suivi d'une restauration.
- Temps réel : seules les écritures d'entités émettent un événement ([EcouteurChangements.java](backend/src/main/java/com/backend/common/tempsreel/EcouteurChangements.java)). Les `UPDATE` directs n'en émettent pas 📖.

---

## 10. n8n

**État réel** 🔬 : les **10 workflows sont actifs** dans votre n8n. Dans le dépôt, W2, W3 et W6 sont `active:false` : une nouvelle installation les laisserait arrêtés.

| Workflow | Exécutions | Constat |
|---|---|---|
| W1 demande soumise | 1 succès (manuel) | Vrai flux non observé |
| W2 acceptée, W3 refusée | 1 succès chacun (manuel) | Vrai flux non observé |
| W4 échantillon reçu | 2 succès (manuels) | ❌ Le vrai flux ne le déclenche jamais : seul l'ancien [EchantillonService.java:86](backend/src/main/java/com/backend/modules/echantillon/service/EchantillonService.java#L86) le publie |
| W5 rapport signé | 1 succès (manuel) | Vrai flux non observé |
| W6 rappel de validation | 6 succès, 12 échecs | ⚠️ Échecs : 3 identifiants absents, 5 coupures à l'envoi d'e-mail, 4 backend injoignable |
| **W7 relance factures** | **2 échecs sur 2** | ❌ « **No recipients defined** » |
| W8 essai affecté | 1 succès (manuel) | Vrai flux non observé |
| W9 satisfaction | 1 en attente | Attente de 7 jours, normale |
| **W10 alertes stock** | 2 « succès » | ❌ **2 laboratoires reçus, 0 e-mail** : sortie du filtre `[0, 2]` |

**Aucune exécution en mode `webhook` n'est enregistrée.** Le lien réel backend → n8n n'a donc pas été observé.

### Causes exactes

| Workflow | Lit | Le backend envoie |
|---|---|---|
| W7 | `$json.clientEmail` | `email` ([N8nController.java:92](backend/src/main/java/com/backend/integration/n8n/N8nController.java#L92)) |
| W10 | `$json.laboratoireNom` | `nomLaboratoire` ([ligne 137](backend/src/main/java/com/backend/integration/n8n/N8nController.java#L137)) |
| W10 | `d.adminEmails` | `emailsAdministrateurs` |

🔬 Conséquence : 3 factures échues reçues, aucune relance ; `date_derniere_relance` est vide sur toutes les factures d'Atlas.

### Autres points

- **Heure** 🔬 : W7, prévu à 9 h, s'est déclenché à **14:00 UTC**, soit 9 h à New York. Le fuseau n8n n'est pas réglé sur le Maroc. Il faut `GENERIC_TIMEZONE=Africa/Casablanca`.
- W6 ne relance que si l'attente est un multiple exact du seuil : une heure d'arrêt fait perdre le rappel 📖.
- Aucun workflow d'erreur 🔬.
- `localhost:8081` et une adresse Gmail personnelle écrits en dur 🔬.

---

## 11. IA

| # | Gravité | Constat |
|---|---|---|
| IA-1 | 🟠 | Détection d'anomalies : charge tout l'historique TERMINE sans limite, résultats non validés compris |
| IA-2 | 🟠 | Écriture des scores en base pendant une **lecture** |
| IA-3 | 🟠 | Synthèse montrée au client sans validation humaine |
| IA-4 | 🟡 | Index en mémoire reconstruit à chaque démarrage ; tarifs et essais désactivés périmés jusqu'à 30 min |
| IA-5 | 🟡 | Quota décompté même si le modèle échoue |
| ✅ | | La synthèse est anonymisée ; la valeur saisie est masquée dans le journal 🔬 |

---

## 12. Base de données et migrations

| Gravité | Constat | Preuve |
|---|---|---|
| 🔴 | `ON UPDATE CURRENT_TIMESTAMP` non voulu (C1) | 🔬 |
| 🔴 | Données de démo dans les migrations (central V21, tenant V22) | 🔬 |
| 🟠 | Aucun index sur `demande.statut`, `demande.date_soumission`, `ligne_essai.statut`, `ligne_essai.technicien_id`, `facture.statut` | 🔬 |
| 🟠 | Aucune unicité facture/demande ni rapport/demande | 🔬 |
| 🟠 | Migration V26 : supprime des échantillons | 📖 |
| 🟡 | `technicien_id`, `encaisseur_id`, `signataire_id` sans clé étrangère (utilisateurs dans la base centrale) | 🔬 |
| 🟡 | `TIMESTAMP` et `DATETIME` mélangés (`echantillon.date_reception`) | 🔬 |
| 🟡 | JDBC en UTC et MySQL en heure du Maroc : identiques aujourd'hui (UTC+0), décalés si le pays repasse à UTC+1 | 🔬 |
| 🟡 | Numéro de facture lu sur 3 chiffres : numérotation cassée au-delà de 999 par mois | 📖 |
| 🟡 | Table `evenement_metier` des laboratoires (76 lignes à Atlas) sans lecteur dans le code | 🔬 📖 |
| ✅ | Migrations centrales : aucune en échec, version 41 | 🔬 |

---

## 13. Qualité et exploitation

| Gravité | Constat |
|---|---|
| 🟠 | File asynchrone de 100 tâches, sans politique de repli : au-delà, e-mails et audits sont rejetés ([AsyncConfig.java:29](backend/src/main/java/com/backend/config/AsyncConfig.java#L29)) |
| 🟠 | Aucun test frontend ; 24 classes de test backend ; aucune CI |
| 🟡 | Planificateur à un seul thread |
| ⚪ | Logs en DEBUG par défaut |
| ✅ | 🔬 Temps de réponse des `GET` testés : au plus 0,13 s (hors Super Admin) |

---

## 14. Ce qui est correct

- Isolation entre laboratoires sur les routes testées 🔬.
- Accès anonyme, client et Super Admin bien séparés 🔬.
- Liste des statuts de demande identique entre frontend et backend.
- Le calcul des validations couvre les analyses sans historique : pas de validation prématurée.
- Avoir émis à l'annulation automatique d'une facture 🔬.
- Annulation de paiement par contre-passation 🔬.
- Protection des exports contre les formules.
- Filtre du secret n8n en temps constant.
- Acceptation d'un laboratoire avec un délai adapté (120 s).
- Réception : e-mail envoyé en arrière-plan.

---

## 15. Plan de correction

### Lot 1 — Immédiat : données et sécurité

1. Retirer `ON UPDATE` des colonnes de date (une migration centrale, une migration laboratoire). Restaurer `date_soumission` depuis le journal (`CREATION_DEMANDE`).
2. Filtrer l'export des employés par laboratoire.
3. Supprimer les anciennes routes (C3).
4. Exclure ANNULEE des statistiques de facturation.
5. Désactiver les comptes de démo hors développement.

### Lot 2 — Dashboard Super Admin

6. Appliquer la section 3.5. En attendant, **démarrer MinIO** retire environ 2,25 s.

### Lot 3 — n8n (rapide)

7. W7 : `email`. W10 : `nomLaboratoire`, `emailsAdministrateurs`.
8. Publier W4 depuis la vraie réception, ou le supprimer.
9. Fuseau `Africa/Casablanca`, workflow d'erreur, e-mail de secours côté backend.

### Lot 4 — Blocages métier

10. NON_REALISABLE total : clôture, avoir, notification.
11. Demande à 0 MAD : pas de paiement exigé.
12. Échantillon non conforme : nouvelle collecte ou clôture.
13. Annulation et remboursement après acceptation.
14. Désactivation d'un essai utilisé.
15. Publication d'un laboratoire seulement s'il a un responsable actif.

### Lot 5 — Statuts

16. Un seul fichier de libellés pour tous les espaces.
17. Facture : supprimer EMISE, ajouter PARTIELLE, unifier EN_RETARD.
18. Analyse : vrais statuts A_AFFECTER, PLANIFIEE, A_VALIDER, VALIDEE.
19. 48 h : ANNULEE au lieu de REFUSEE, pour tous les demandeurs.
20. Contraintes CHECK en base.

### Lot 6 — Rapport

21. Identité du patient, prélèvement, données figées, version corrigée, remise au patient.

### Lot 7 — Traçabilité

22. Un seul format d'objet `schema/Type#id` ; lecture JSON par un analyseur, pas par recherche de texte.
23. Laboratoire obligatoire dans l'audit ; tri par date décroissante.
24. Événements temps réel pour les mises à jour directes.

### Lot 8 — Solidité

25. `@Version`, verrous, unicités, index.
26. Droits sur les routes `GET` ; limite du login ; secrets.
27. Tests des flux et CI.

---

## 16. Corrections apportées au premier audit

La vérification sur les services démarrés a corrigé ces points :

| Premier audit | Constat réel |
|---|---|
| W2, W3, W6 arrêtés | Actifs dans votre n8n ; arrêtés seulement dans le dépôt |
| Journal admin « presque vide » | 270 lignes visibles ; ce sont 17 actions précises qui manquent |
| Demandes clients invisibles dans le journal | Visibles grâce au préfixe, mais sans laboratoire |
| Alerte « lots périmés » toujours vide | Affiche les lots de démo PERIME ; un lot réel n'y arrivera jamais |
| Dashboard : n8n et MinIO en cause | n8n démarré, MinIO arrêté est la part mesurée la plus longue |
| Mélange UTC et Casablanca | Aucun décalage aujourd'hui ; risque si le pays repasse à UTC+1 |

**Nouveaux constats** : C1 (date de soumission), C10 (laboratoire sans personnel), indicateurs du responsable (5.3), statuts avant et après vides (9.2), journal non trié, erreurs 500 des anciennes routes client, fuseau n8n.
