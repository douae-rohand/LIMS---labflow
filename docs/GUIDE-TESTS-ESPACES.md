# Guide de test par espace — jeu de démonstration

Ce guide sert à tester chaque espace de LabFlow avec les données semées au premier démarrage
(`backend/seed/README.md`). Le détail technique de chaque correction (➕ ajouté, ✏️ modifié,
➖ supprimé) reste dans [GUIDE-TESTS-CORRECTIONS.md](GUIDE-TESTS-CORRECTIONS.md) : les renvois
« → §x.y » pointent vers ce guide.

Notez vos remarques au fil de l'eau dans le **tableau final** : je les corrigerai ensuite.

---

## 0. Avant de commencer

- **Mot de passe de tous les comptes de démo** : `Labflow2026!` (fonctionne car `APP_COMPTES_DEMO_AUTORISES=true` en local).
- **Super Admin** : votre compte du `.env`.
- Les numéros de demande dépendent de la date du semis : repérez les demandes par leur **titre** (colonne « Titre »).
- Les dates sont relatives au moment du semis : « il y a 2 jours » reste vrai seulement quelques jours.
  Pour repartir de zéro : supprimer les bases `lims_*`, recréer `lims_central` vide, redémarrer le backend
  (je peux le refaire pour vous).
- ⏱ **Règle des 48 h (patients sans compte uniquement)** : « Glycémie à jeun — M. Ouali » (Atlas) a été acceptée
  1,4 jour avant le semis, sans échantillon ni paiement. Si personne ne la réceptionne ni ne l'encaisse, elle sera
  **annulée automatiquement** environ 14 h après le semis. C'est voulu (test → §2.3).
  Les demandes des clients avec compte (« Bilan préopératoire — Mme Idrissi », « Bilan glycémique » de Youssef Kettani)
  ne sont jamais annulées automatiquement.
  ⚠️ « Glycémie à jeun — M. Ouali » n'existe qu'après un nouveau semis des bases (le jeu actuel ne l'a pas).
- Testez de préférence dans deux navigateurs (ou une fenêtre privée) : un espace « labo » et un espace client,
  pour voir le rafraîchissement en direct (→ §5.3).

| Espace | Atlas (Casablanca) | Nord (Tanger) |
|---|---|---|
| Admin labo | admin.atlas@labflow.ma | admin.nord@labflow.ma |
| Responsable | resp.atlas@labflow.ma | resp.nord@labflow.ma |
| Technicien | tech.atlas@ (biochimie) · tech2.atlas@ (hématologie) · tech3.atlas@ (microbiologie, eau) | tech.nord@ · tech2.nord@ |
| Accueil | accueil.atlas@labflow.ma | accueil.nord@labflow.ma |
| Clients | client.atlas@ (Clinique Al Amal, 2 labos) · hopital.ibnrochd@ · amina.benjelloun@ | client.atlas@ · eaux.nord@ · youssef.kettani@ |

(tous en `@labflow.ma`)

---

## 1. Super Admin

| Où | Quoi faire | Attendu |
|---|---|---|
| Tableau de bord | Regarder les chiffres | 2 laboratoires actifs, demandes d'intégration en attente, activité récente (→ §6) |
| Laboratoires → demandes d'intégration | Ouvrir **Laboratoire Oasis** (en attente) | 6 documents téléchargeables (PDF de démo) ; boutons Accepter / Refuser / Demander des compléments |
| idem | Ouvrir **Sahara Analyses** | Statut « compléments demandés », autorisation d'exploitation manquante, motif affiché |
| idem | Ouvrir **Rif Express Labo** | Refusée, motif visible |
| idem | **Accepter Oasis** | Laboratoire créé sans blocage, base `lims_laboratoire_oasis` créée, administrateur invité par e-mail en arrière-plan |
| Laboratoires → Laboratoire du Nord | Historique des statuts | Actif → Suspendu (autorisation expirée) → Actif |
| Administrateurs | Liste | Sara Bennani (Atlas), Hanae Chraibi (Nord) |
| Journal | Filtrer par laboratoire / action | Actions plateforme + actions des labos ; les annulations 48 h apparaissent avec l'auteur **« Système »** (→ §5.1) |

---

## 2. Administrateur de laboratoire (admin.atlas)

| Où | Quoi faire | Attendu |
|---|---|---|
| Tableau de bord | Regarder | Chiffre d'affaires, factures en retard, alertes stock |
| Facturation | Filtre statut | Les 5 statuts : **Impayée, Partielle, En retard, Payée, Annulée** ; plus de « Émise »/« Envoyée » (→ §3.1) |
| idem | Ouvrir une facture **Annulée** (« Dosage CRP », « ECBU — service d'urologie ») | Numéro d'avoir `AV-AAAAMM-NNN`, date et motif d'annulation |
| idem | Ouvrir « Bilan thyroïdien et NFS — M. Tazi » | En retard : 100 payés sur 230, échéance dépassée ; bouton de relance |
| idem | Totaux en haut de page | Cohérents avec la liste : les factures annulées ne comptent pas dans le dû (→ §3.4) |
| Catalogue → Essais | Liste | 14 essais, **Glycémie postprandiale désactivée** ; exigences d'échantillon par essai |
| idem | Désactiver un essai déjà demandé (ex. Créatinine) | Désactivé pour les nouvelles demandes, les demandes existantes ne bougent pas (→ §2.7) |
| Stock | Lots | `LOT-CRP-A` **périmé**, `LOT-GLU-B` **épuisé**, Réactif cholestérol **sous le seuil** et péremption dans 20 jours |
| Satisfaction | Enquêtes | 3 réponses (notes 5/5, 3/5, 4/5 avec commentaires) et 2 relances |
| Employés | Liste | Meryem Zaki : **invitation en attente** ; Omar Kabbaj : **désactivé** ; domaines des techniciens visibles |
| Journal d'audit | Ouvrir des lignes | Objets du laboratoire seulement ; réception, affectation, validation, encaissement, annulation… (→ §5.1) |
| Exports | Exporter « Employés » | Seulement les employés d'Atlas (→ §1.6) |

---

## 3. Responsable (resp.atlas)

### 3.1 Décider les nouvelles demandes — Demandes clients
| Demande | Quoi faire | Attendu |
|---|---|---|
| « Bilan lipidique et rénal — M. Alami » | Ouvrir, voir l'ordonnance jointe, **Accepter** | Facture créée (Impayée), statut Acceptée, client notifié |
| « Contrôle qualité de l'eau de dialyse » | **Refuser** avec un motif | Statut Refusée, motif visible côté client |

### 3.2 Affecter — Planification
| Demande | Quoi faire | Attendu |
|---|---|---|
| « Bilan sanguin — M. Ouali » (échantillons reçus, acompte payé) | Affecter NFS à tech2, CRP à tech | Affectation acceptée (paiement partiel suffit) → statut **Planifiée** |
| « Suivi diabète — M. Tazi » (aucun paiement) | Essayer d'affecter la glycémie | **Refusé** : paiement requis |
| idem | HbA1c (échantillon non conforme) → **Non réalisable** avec motif | La ligne passe Non réalisable (→ §2.2) |
| « Bilan préopératoire — Mme Idrissi » | Essayer d'affecter | Refusé : aucun échantillon reçu |
| « Bilan inflammatoire — Salma Chakir » | Regarder | Déjà Planifiée, rien démarré |

### 3.3 Valider (niveau 2) — Validation résultats
| Demande | Quoi faire | Attendu |
|---|---|---|
| « Bilan métabolique — M. Tazi » | Regarder la glycémie **3,20 g/L** | Signalée **critique** ; valider les 3 résultats → demande prête pour le rapport |
| « Bilan rénal » (Mme Benjelloun) | Glycémie validée N1 | Valider → la créatinine (retournée) reste à refaire, la demande reste En cours |
| n'importe quel résultat | **Retourner** au technicien avec un motif | Le technicien le revoit dans « Mes essais » (→ §3.3 du tech) |

### 3.4 Rapports — Rapports
| Demande | Quoi faire | Attendu |
|---|---|---|
| « Analyse de l'eau du réseau interne » | Aperçu puis **Signer** (mot de passe demandé) | Rapport Signé ; données figées (→ §4.2) |
| « Bilan inflammatoire — Mme Idrissi » (signé) | **Envoyer** | Rapport Envoyé, demande **Terminée**, client notifié et peut télécharger |
| « Glycémie et HbA1c — M. Tazi » | Ouvrir | **Version 2 à signer** (v1 archivée : date de naissance erronée) ; signer → PDF avec « annule et remplace la version 1 » |
| « Bilan glycémique de contrôle » | Voir les versions | v1 archivée (créatinine **86**), v2 envoyée (**8,6**) (→ §4.3) |
| « Bilan annuel » (envoyé) | **Corriger** avec un motif, sans choisir d'analyse | v1 archivée, demande En validation, nouvelle version à signer |
| idem, en choisissant une analyse à refaire | | La demande repasse En cours, l'analyse retourne au technicien |
| un rapport semé | **Télécharger** | PDF avec la mention « COPIE RECOMPOSÉE » (normal : PDF de démonstration, → §4.5) |

### 3.5 Tableau de suivi
| Quoi | Attendu |
|---|---|
| Compteurs | Demandes à décider (2), à affecter, résultats à valider, rapports à préparer — chiffres = listes |
| Analyses en retard | « Bilan lipidique — M. Alami » : glycémie en cours depuis plus longtemps que prévu |

---

## 4. Technicien

### tech.atlas (biochimie)
| Analyse | Quoi faire | Attendu |
|---|---|---|
| Créatinine — « Bilan rénal » | Lire le motif de retour, ressaisir (ex. 9,2), valider (N1) | Repart en validation N2 chez le responsable |
| Cholestérol — « Bilan lipidique — M. Alami » | Résultat 2,10 déjà saisi → **valider (N1)** | Passe en attente N2 |
| Glycémie — même demande | En cours, **en retard** | Badge retard ; saisir un résultat, terminer |
| CRP — « Bilan inflammatoire — Salma Chakir » | **Démarrer** | Demande passe En cours |

### tech2.atlas (hématologie) / tech3.atlas (microbiologie, eau)
| Analyse | Attendu |
|---|---|
| tech2 : NFS et VS de Salma Chakir | À démarrer ; compteur « en attente d'échantillon » cohérent (→ §2.6) |
| tech3 : Coproculture en cours, ECBU à démarrer (« Coproculture et ECBU ») | Saisie qualitative pour la coproculture |
| Planning / Import CSV | Analyses affectées par jour ; import d'un CSV de résultats |

---

## 5. Accueil (accueil.atlas)

| Où | Quoi faire | Attendu |
|---|---|---|
| Tableau de bord | Regarder | Demandes à réceptionner, factures à encaisser |
| Réception | « Bilan préopératoire — Mme Idrissi » : réceptionner 2 tubes conformes + 1 non conforme | Statut reste Acceptée tant qu'un échantillon manque ; non-conforme notifié au responsable |
| idem | Même demande : à l'ouverture, aucune carte. Cliquer sur **« À recevoir »** (vert) de chaque analyse déposée | Une carte par analyse, pré-remplie (nature, conservation, quantité attendues) ; le bouton devient « En saisie · retirer » (orange) : rien n'est enregistré avant « Enregistrer la réception » |
| Réception | « Suivi diabète — M. Tazi » : nouveau tube EDTA conforme | Demande passe **Échantillons reçus** |
| Caisse | « Bilan sanguin — M. Ouali » | Historique : 80 encaissés **puis annulés** (ligne négative « ANNULATION PAY-… — Erreur de montant saisi »), 50 encaissés ; reste 100 |
| Caisse | Encaisser 50 puis le solde sur « Suivi diabète » | Partielle → Payée (→ §3.2) ; paiement du jour annulable avec motif (→ §3.3) |
| Caisse | « Créatinine — M. Alami » (20 / 50) | Encaisser le solde → débloque la remise du rapport |
| Suivi des demandes | « NFS de contrôle — Salma Chakir » | Rapport envoyé, payé : bouton **Remettre** (personne qui récupère) (→ §4.4) |
| idem | « Bilan prénatal — Mme Idrissi » | Déjà remis : date, agent, « Fatima Zahra Idrissi (patiente) » |
| idem | « Créatinine — M. Alami » | Remise **bloquée** tant que la facture n'est pas soldée |
| idem | Filtre **Annulée** | « Dosage CRP — Mlle Chakir » et « Bilan lipidique — Mme Benjelloun » (patients sans compte) : annulées par la règle des 48 h, facture annulée (→ §2.3) |
| Clients et patients | Liste | 6 patients, 4 clients ; Ghita Sefrioui : compte créé à l'accueil, activation en attente |
| Nouvelle demande | Patient sur place (ex. Rachid Ouali) | Demande créée et acceptée directement, facture créée |

---

## 6. Clients

| Compte | Où | Attendu |
|---|---|---|
| **amina.benjelloun** | Mes demandes | Refusée (TSH, motif « prescription manquante »), Annulée par elle, Bilan rénal En cours, Bilan annuel Terminée |
| idem | Mes rapports | « Bilan glycémique de contrôle » **v2** + **v1 remplacée** ; « Bilan annuel » ; téléchargement du PDF |
| idem | Mes factures / Enquêtes / Mon panier | Bilan annuel payé (2 paiements), enquête répondue 5/5 ; panier avec 2 essais → passer commande |
| **client.atlas** (Clinique Al Amal) | Mes demandes | Atlas **et** Nord ; Nouvelle (avec ordonnance), Acceptée, Planifiée, En validation, Terminées ; « Bilan complet » avec une analyse non réalisable |
| idem | Mes factures | « Bilan thyroïdien » **En retard** (reste 130) ; filtre **À régler** (→ §3.5) ; montant dû au tableau de bord |
| idem | Mes rapports | « Bilan inflammatoire — Mme Idrissi » n'apparaît **qu'après l'envoi** par le responsable (signé ≠ envoyé) |
| **hopital.ibnrochd** | Mes demandes / Factures | Eau potable bâtiment B : Terminée, pH 8,9 et coliformes **non conformes**, facture En retard ; ECBU urologie : Annulée, facture annulée (avoir) |
| Tous | Laboratoires / Carte / nouvelle demande | Seuls les laboratoires avec une équipe sont proposés (→ §2.8) |

Nord : **youssef.kettani** (Acceptée, En validation, Terminée partielle avec relance d'enquête, TSH annulée) ;
**eaux.nord** (forage P3 Nouvelle avec plan joint, Malabata En cours, station de pompage Terminée, sol Refusée).

---

## 7. Laboratoire du Nord (rapide)

| Compte | Attendu |
|---|---|
| resp.nord | 1 demande à décider (forage P3) ; « Bilan lipidique et rénal » à valider N2 ; « Bilan thyroïdien — Mme Amrani » : rapport à signer (TSH 5,6 hors norme) |
| tech2.nord | Contrôle Malabata : pH terminé, coliformes en cours, nitrates à démarrer |
| accueil.nord | « Bilan glycémique » (Kettani, client avec compte) à réceptionner, jamais annulée automatiquement ; « Glycémie — M. Tahiri » (patient sans compte) annulée 48 h |
| Tarifs | Les essais Nord sont 10 % plus chers qu'Atlas |

---

## 8. Parcours complets (de bout en bout)

1. **Demande client → rapport** : amina.benjelloun ajoute 2 essais au panier et commande → resp.atlas accepte →
   accueil réceptionne et encaisse → resp affecte → tech démarre, saisit, valide N1 → resp valide N2 → signe → envoie
   → amina télécharge le rapport et reçoit l'enquête.
   *À vérifier à chaque étape : statut de la demande, historique (→ §5.2), notifications, rafraîchissement en direct.*
2. **Patient sans compte au guichet** : accueil crée la demande d'un patient → réception → paiement partiel →
   … → rapport envoyé → remise **refusée** → solde encaissé → remise acceptée.
3. **Correction de rapport** : sur un rapport envoyé, Corriger (avec et sans analyse à refaire) → client voit « v1 remplacée ».
4. **Retour de résultat** : resp retourne un résultat → tech le corrige → resp valide.
5. **Rien de réalisable** : réception non conforme → resp passe toutes les analyses Non réalisable → demande Annulée →
   admin émet l'avoir sur la facture.
6. **Intégration d'un laboratoire** : Super Admin accepte Oasis → l'administrateur active son compte → crée un essai
   et un employé → le laboratoire apparaît côté client dès qu'il a une équipe.

---

## 9. Vos remarques

Ajoutez une ligne par remarque (bug, texte, ergonomie, règle métier). Une capture d'écran aide beaucoup.

| N° | Espace / compte | Écran | Ce que j'ai fait | Attendu | Obtenu |
|---|---|---|---|---|---|
| 1 | | | | | |
| 2 | | | | | |
| 3 | | | | | |
