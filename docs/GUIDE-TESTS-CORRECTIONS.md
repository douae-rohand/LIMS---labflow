# Guide de test des corrections de l'audit

Pour chaque modification : **où** tester, **quoi** faire, **résultat attendu**.
Les tests marqués ⚠️ modifient des données : faites-les sur des demandes de démo, pas sur des données réelles.

## 0. Préparation

- Démarrer MySQL (XAMPP), puis le backend : `.\backend\mvnw.cmd -f backend\pom.xml spring-boot:run` (sans profil `dev`).
- Démarrer le frontend : `npm run dev` dans `frontend/` → http://localhost:5173.
- Comptes de démo du laboratoire Atlas (mot de passe : celui de `backend/seed/generer_seeders.py`) :
  `admin.atlas@labflow.ma`, `resp.atlas@labflow.ma`, `tech.atlas@labflow.ma`, `accueil.atlas@labflow.ma`, `client.atlas@labflow.ma`.
- Pour lire la base sans rien modifier :
  `C:\xampp\mysql\bin\mysql.exe -u root -e "SET SESSION TRANSACTION READ ONLY; START TRANSACTION; <requête>; COMMIT;"`

### Tests automatiques (à lancer en premier)

| Commande | Résultat attendu |
|---|---|
| `cd backend` puis `.\mvnw.cmd test` | 93 tests, 0 échec |
| `cd frontend` puis `npx tsc --noEmit` | aucune erreur |
| `cd frontend` puis `npm run build` | « built in … » |

La CI GitHub (`.github/workflows/ci.yml`) lance les mêmes commandes à chaque pull request.

---

## 1. Sécurité

### 1.1 Limite de connexion — ➕ ajouté
- **Où** : page de connexion.
- **Quoi** : saisir 5 fois un mauvais mot de passe pour `tech.atlas@labflow.ma`, puis le bon.
- **Attendu** : à la 6ᵉ tentative, message « Trop de tentatives de connexion. Réessayez dans 15 minutes. » (HTTP 429), même avec le bon mot de passe. Les autres comptes se connectent normalement. Le blocage cesse au redémarrage du backend ou après 15 minutes.

### 1.2 Comptes de démo bloqués hors développement — ➕ ajouté
- **Où** : `backend/.env`, ligne `APP_COMPTES_DEMO_AUTORISES`.
- **Quoi** : mettre `false`, redémarrer, se connecter avec `resp.atlas@labflow.ma`. Remettre ensuite `true` et redémarrer.
- **Attendu** : avec `false`, message « Les comptes de démonstration sont désactivés sur ce serveur. » ; une session déjà ouverte est déconnectée à la requête suivante. Avec `true`, connexion normale. Un compte réel (mot de passe différent) n'est jamais bloqué.
- **Log au démarrage** : « Comptes de démonstration AUTORISÉS… » ou « Comptes de démonstration bloqués. »

### 1.3 Secret JWT vérifié — ➕ ajouté
- **Quoi** : mettre temporairement un `JWT_SECRET` court (ex. `abc`) dans `backend/.env`, démarrer, puis remettre la vraie valeur.
- **Attendu** : le backend refuse de démarrer avec un message sur le secret JWT.

### 1.4 Droits sur les routes de consultation — ✏️ modifié
- **Quoi** : connecté en **technicien**, ouvrir dans le navigateur `http://localhost:8081/api/rapports/travail` (ou passer par l'écran correspondant).
- **Attendu** : 403 pour le technicien et l'accueil ; 200 pour le responsable.

### 1.5 Anciennes routes supprimées — ➖ supprimé
- **Routes** : `POST /api/essais`, `PATCH /api/essais/{id}/resultat`, `POST /api/echantillons`, `PATCH /api/planifications/{id}/statut`, `POST /api/conformite`, `PATCH /api/conformite/{id}/traiter`, `PATCH /api/conformite/{id}/cloturer`.
- **Attendu** : 404 ou 405 au lieu d'une modification. Les écrans normaux (saisie de résultat par le technicien, réception à l'accueil) fonctionnent toujours.

### 1.6 Export des employés limité au laboratoire — ✏️ modifié
- **Où** : administrateur Atlas → **Exports** → « Employés ».
- **Attendu** : le fichier ne contient que des employés d'Atlas (aucun `@…nord`).

---

## 2. Demandes et analyses

### 2.1 Date de soumission conservée — ✏️ modifié
- **Quoi** : ⚠️ accepter une demande soumise (responsable → **Demandes clients**), puis regarder sa date de soumission.
- **Attendu** : la date de soumission ne change pas ; seule la date de décision est remplie.
- **Base** : `SELECT numero, date_soumission, date_decision FROM lims_atlas.demande ORDER BY id_demande DESC LIMIT 5;`

### 2.2 Analyse non réalisable — ➕ ajouté
- **Où** : responsable → **Planification** → bouton « Non réalisable » sur une analyse non démarrée.
- **Quoi** : ⚠️ indiquer un motif et confirmer.
- **Attendu** : l'analyse passe « Non réalisable ». Si c'était la dernière analyse réalisable de la demande, la demande est close, sa facture impayée est annulée par un avoir, et l'accueil reçoit une notification.

### 2.3 Annulation automatique à 48 h — ✏️ modifié
- **Où** : accueil → **Suivi des demandes**, filtre « Annulée ».
- **Portée** : uniquement les demandes de **patients sur site sans compte client**. Les demandes des clients avec compte ne sont jamais annulées automatiquement.
- **Attendu** : les demandes de patients acceptées depuis plus de 48 h sans échantillon ni paiement sont **Annulée** (avant : « Refusée »), avec le motif « Aucun échantillon reçu dans les 48 h suivant l'acceptation, et aucun paiement. ». Leur facture est **Annulée** avec un numéro d'avoir `AV-…`.
- **Base** : `SELECT numero, statut, motif FROM lims_atlas.demande WHERE statut='ANNULEE';`
- **Journal** : action « Annulation automatique de la demande », auteur « Système » si personne n'avait décidé.

### 2.4 Demande à 0 MAD — ❌ supprimé
- Une demande à 0 MAD n'existe pas : le tarif d'un essai est obligatoire et supérieur à 0. Le statut de paiement « Gratuite » a été retiré.

### 2.5 Libellés des analyses — ✏️ modifié
- **Où** : responsable (Planification, panneau d'une demande), technicien (Mes essais), accueil (Suivi).
- **Attendu** : selon l'état réel :
  - « En attente d'échantillon » ;
  - « À affecter » ;
  - « À démarrer » ;
  - « En cours » ;
  - « Résultat saisi » ;
  - « Validée techniquement » ;
  - « Non réalisable ».

  Le même état porte le même libellé dans tous les espaces.

### 2.6 Compteur du technicien — ✏️ modifié
- **Où** : technicien → tableau de bord, compteur « en attente d'échantillon ».
- **Attendu** : il ne compte plus les analyses dont l'échantillon est déjà reçu et conforme.

### 2.7 Désactiver un essai utilisé — ✏️ modifié
- **Où** : administrateur → **Catalogue** → onglet Essais → désactiver un essai déjà demandé.
- **Attendu** : la désactivation réussit (avant : refusée). L'essai disparaît du catalogue public, les demandes existantes le gardent.

### 2.8 Laboratoire sans équipe non proposé — ✏️ modifié
- **Où** : page publique **Laboratoires** et nouvelle demande client.
- **Attendu** : un laboratoire sans administrateur ni responsable actif n'apparaît pas. Le choisir par lien direct affiche « Le laboratoire n'accepte pas encore de demandes : son équipe n'est pas active. »

---

## 3. Factures et caisse

### 3.1 Nouveaux statuts de facture — ✏️ modifié / ➖ « Émise » et « Envoyée » supprimés
- **Où** : administrateur → **Facturation** (filtre statut) ; client → **Factures**.
- **Attendu** : statuts disponibles « Impayée », « Partielle », « En retard », « Payée », « Annulée ». Plus aucune facture « Émise » ou « Envoyée ».
- **Base** : `SELECT statut, COUNT(*) FROM lims_atlas.facture GROUP BY statut;`

### 3.2 Encaissement partiel puis total — ✏️ modifié
- **Où** : accueil → **Caisse**.
- **Quoi** : ⚠️ encaisser une partie d'une facture impayée, puis le reste.
- **Attendu** : après le premier encaissement, « Partielle » avec le bon reste ; après le second, « Payée ». Un montant supérieur au reste est refusé ; un chèque ou un virement sans numéro est refusé.

### 3.3 Annulation d'un encaissement du jour — ✏️ modifié
- **Où** : accueil → **Caisse** → paiement du jour → Annuler, avec un motif.
- **Attendu** : une écriture négative « ANNULATION PAY-… » apparaît, la facture redevient « Impayée » ou « Partielle ». Une seconde annulation, ou l'annulation d'un paiement d'un autre jour, est refusée.

### 3.4 Chiffres de facturation — ✏️ modifié
- **Où** : administrateur → **Facturation** (totaux) ; client → tableau de bord (montant dû).
- **Attendu** : les factures annulées ne sont plus comptées. Le montant dû du client compte « Impayée », « Partielle » et « En retard ». Une facture annulée affiche un reste de 0.

### 3.5 Filtre « À régler » côté client — ➕ ajouté
- **Où** : client → **Factures** → filtre « À régler » (ou lien du tableau de bord).
- **Attendu** : affiche les factures impayées, partielles et en retard.

### 3.6 Numéros sans doublon — ➕ ajouté
- **Quoi** : deux encaissements ou deux réceptions lancés presque en même temps (deux onglets).
- **Attendu** : deux numéros différents (reçus `PAY-…`, échantillons, patients). Une décision simultanée sur la même demande renvoie un conflit (409) au lieu de deux décisions.

### 3.7 Contraintes en base — ➕ ajouté
- **Base** : `SHOW CREATE TABLE lims_atlas.facture;`
- **Attendu** : des `CHECK` sur les statuts (demande, analyse, facture, validation, rapport, lot). Un statut inconnu est refusé par la base.

---

## 4. Rapport

### 4.1 Identité du patient et échantillons sur le PDF — ✏️ modifié
- **Où** : responsable → **Rapports** → Aperçu ou Télécharger.
- **Attendu** : le PDF affiche l'identité du patient et les échantillons analysés.

### 4.2 Données figées à la signature — ➕ ajouté
- **Quoi** : télécharger un rapport signé, modifier ensuite une donnée de la demande, retélécharger.
- **Attendu** : les lignes du rapport (essai, résultat, unité, référence) restent celles de la signature.

### 4.3 Version corrigée — ➕ ajouté
- **Où** : responsable → **Rapports** → rapport signé ou envoyé → bouton **Corriger**.
- **Quoi** : ⚠️ saisir un motif (5 caractères minimum), cocher une analyse à refaire, valider.
- **Attendu** :
  - le rapport affiche « Version corrigée à signer » ;
  - le technicien reçoit « Résultat à corriger » et l'analyse repasse « En cours » ;
  - après nouvelle saisie et validation, la signature produit la **version 2** avec la mention rouge « VERSION CORRIGÉE — annule et remplace la version 1… Motif : … » ;
  - côté client, l'ancienne version est marquée « remplacée » ;
  - sans analyse cochée, la version corrigée se signe tout de suite.
- **Refus attendus** : motif trop court ; rapport non signé ; version déjà remplacée ; bouton refusé pour l'accueil (403).

### 4.4 Remise du rapport au patient — ➕ ajouté
- **Où** : accueil → **Suivi des demandes** → demande d'un **patient sans compte** dont le rapport est envoyé.
- **Quoi** : ⚠️ « Imprimer le rapport », puis « Marquer comme remis » (champ « Remis à » facultatif).
- **Attendu** : « Rapport remis le … à … », bouton « Réimprimer ».
- **Refus attendus** :
  - facture non réglée → « Rapport prêt, à remettre une fois la facture réglée » ;
  - demande d'un client avec compte → la remise est inutile (le client télécharge en ligne) ;
  - seconde remise refusée.

### 4.5 Copie recomposée — ➕ ajouté
- **Quoi** : télécharger un rapport dont le fichier PDF stocké n'existe plus.
- **Attendu** : le PDF est reconstruit avec la mention « COPIE RECOMPOSÉE ».

---

## 5. Traçabilité et temps réel

### 5.1 Journal d'audit — ✏️ modifié
- **Où** : administrateur → **Journal d'audit** ; Super Admin → **Journal**.
- **Attendu** :
  - les entrées sont triées de la plus récente à la plus ancienne ;
  - le laboratoire est toujours indiqué ;
  - les colonnes « avant » et « après » portent les vrais statuts ;
  - les actions automatiques apparaissent avec l'auteur « Système ».

### 5.2 Historique de la demande — ✏️ modifié
- **Où** : panneau d'une demande → Historique.
- **Attendu** : toutes les étapes apparaissent (création, décision, réception, affectation, validation, signature, annulation automatique, révision du rapport).

### 5.3 Rafraîchissement en direct — ➕ ajouté
- **Quoi** : ouvrir le suivi du responsable dans un onglet ; dans un autre, connecté en technicien, démarrer un essai.
- **Attendu** : le premier onglet se met à jour sans recharger. Dans les logs du backend : « Mise à jour directe signalée : … ».

---

## 6. Dashboard Super Admin — ✏️ modifié
- **Où** : Super Admin → tableau de bord.
- **Attendu** :
  - la page s'affiche tout de suite avec la dernière valeur connue ;
  - les contrôles des services durent 1,5 s au plus, même si un service est arrêté ;
  - le stockage local est contrôlé, et non plus MinIO.

---

## 7. Corrections frontend diverses — ✏️ modifié
- **Facturation admin** : les boutons Précédent et Suivant s'affichent correctement.
- **Client → Rapports** : le bouton de téléchargement s'affiche correctement.
- **Client → détail d'une demande → pièce jointe → Télécharger** : le fichier est téléchargé.
- **Super Admin → Laboratoires** : la taille de page propose 7, 10 et 20.

---

## Non couvert (volontairement)

- Point 13 : annulation et remboursement après acceptation.
- n8n : W7 et W10 (binôme), W4 et le fuseau des workflows.
