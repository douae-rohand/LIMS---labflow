# LabFlow LIMS

LabFlow est une plateforme web de **gestion de laboratoires d'analyses** (LIMS — *Laboratory Information Management System*) multi-laboratoires.

La plateforme suit une analyse de bout en bout : la demande du client, la réception des échantillons, la planification, la saisie et la validation des résultats, puis l'émission du rapport signé et la facturation.

Chaque laboratoire travaille dans un espace isolé avec sa propre base de données. Le Super Administrateur gère l'ensemble de la plateforme.

---

## Sommaire

1. [Les espaces de l'application](#les-espaces-de-lapplication)
2. [Architecture et technologies](#architecture-et-technologies)
3. [Structure du projet](#structure-du-projet)
4. [Guide d'installation](#guide-dinstallation)
5. [Démarrage de l'application](#démarrage-de-lapplication)
6. [Configuration](#configuration)
7. [Guide d'utilisation](#guide-dutilisation)
8. [Documentation complémentaire](#documentation-complémentaire)

---

## Les espaces de l'application

LabFlow propose six espaces. Chacun est réservé à un rôle.

| Espace | Utilisateur | Périmètre |
|---|---|---|
| **Super Administrateur** | L'exploitant de la plateforme | Tous les laboratoires |
| **Administrateur du laboratoire** | Le gérant d'un laboratoire | Son laboratoire |
| **Responsable du laboratoire** | Le responsable technique et qualité | La production analytique du laboratoire |
| **Technicien** | Le personnel d'analyse | Les essais qui lui sont affectés |
| **Accueil** | Le personnel de réception | Les clients, les demandes et la caisse sur site |
| **Client** | Un particulier, une entreprise ou un établissement | Ses propres demandes |

> Un patient qui se présente au laboratoire est enregistré par l'Accueil comme **client sur site**. Il n'a pas d'espace séparé.

### Super Administrateur
- **Tableau de bord** de la plateforme : l'activité globale et les indicateurs de chaque laboratoire.
- **Laboratoires**
  - Traitement des demandes d'intégration de nouveaux laboratoires : examen des documents, puis acceptation ou refus motivé.
  - Création, activation et suspension des laboratoires.
  - Fiche détaillée de chaque laboratoire : identité, documents, finances et indicateurs.
- **Commissions** : calcul mensuel des commissions dues par chaque laboratoire, avec un export en CSV, Excel ou PDF.
- **Administrateurs** : comptes des administrateurs de laboratoire, permissions, sessions actives et import en masse.
- **Journal d'audit** : traçabilité des actions sensibles de toute la plateforme, avec des filtres par auteur, action et période.
- **Paramètres** de la plateforme : identité, taux de commission, sécurité et double authentification par rôle.

### Administrateur du laboratoire
- **Tableau de bord** : activité, chiffre d'affaires et alertes du laboratoire.
- **Demandes clients** : vue d'ensemble des demandes reçues et de leur avancement.
- **Catalogue** : essais proposés, domaines d'analyse, tarifs, délais et paramètres mesurés.
- **Employés** : création des comptes du personnel (responsables, techniciens, accueil) et gestion de leurs accès.
- **Facturation** : factures, paiements et suivi des impayés.
- **Stock** : produits et consommables, mouvements, seuils d'alerte et péremptions.
- **Satisfaction** : enquêtes envoyées aux clients et analyse des réponses.
- **Journal d'audit** du laboratoire.
- **Exports** de données : demandes, résultats, factures, etc.
- **Paramètres** : coordonnées, type de laboratoire, localisation sur la carte et horaires d'ouverture.

### Responsable du laboratoire
- **Tableau de suivi** : avancement de toutes les demandes et de tous les échantillons, et repérage des retards.
- **Demandes clients** : consultation et suivi des demandes.
- **Planification** : affectation des essais aux techniciens, selon leur charge et leurs domaines de compétence.
- **Validation des résultats** : contrôle des résultats saisis, puis validation ou renvoi au technicien avec un motif.
- **Rapports** : génération des rapports d'analyse signés électroniquement et diffusion aux clients.
- **Catalogue**, **Employés** et **Exports** en consultation, ainsi que le **Stock** en consultation.

### Technicien
- **Tableau de bord** : essais à faire, essais en cours et échéances.
- **Mes essais** : saisie des résultats de chaque essai. Le technicien peut aussi signaler un échantillon non conforme, ce qui déclenche une demande de nouveau prélèvement.
- **Planning** : vue calendaire des essais affectés.
- **Import CSV** : import des résultats exportés par les automates d'analyse.

### Accueil
- **Tableau de bord** : activité du jour, échantillons attendus et encaissements.
- **Clients et patients** : création et recherche des clients sur site, et contrôle des doublons (CIN, téléphone).
- **Nouvelle demande** : enregistrement d'une demande d'analyses pour un client présent au laboratoire.
- **Réception** : réception et contrôle de conformité des échantillons, puis impression des étiquettes.
- **Caisse** : encaissement des paiements, journal de caisse et annulation des demandes non payées.
- **Suivi des demandes** : état d'avancement et remise des résultats.

### Client
- **Laboratoires** et **Carte** : recherche d'un laboratoire par ville, domaine d'analyse ou horaires, et consultation de son catalogue.
- **Mon panier** : sélection des analyses et envoi de la demande.
- **Mes demandes** : suivi en temps réel de chaque demande et de ses échantillons.
- **Mes rapports** : téléchargement des rapports d'analyse signés.
- **Mes factures** : consultation et téléchargement des factures.
- **Enquêtes** : réponses aux enquêtes de satisfaction.
- **Assistant IA** : réponses aux questions sur les analyses, les demandes et les laboratoires.

### Fonctions communes
- Pages publiques : présentation de la plateforme, annuaire et carte des laboratoires, inscription et connexion.
- Authentification sécurisée par JWT, avec une double authentification par e-mail selon le rôle.
- Notifications en temps réel dans l'application et notifications par e-mail.
- Signature électronique des rapports PDF (PAdES), avec un horodatage.
- Gestion du profil et du mot de passe.
- Interface adaptée aux ordinateurs, aux tablettes et aux mobiles.

---

## Architecture et technologies

| Couche | Technologies |
|---|---|
| Backend | Java 21, Spring Boot 4, Spring Security (JWT), Spring Data JPA, Flyway, Spring AI |
| Frontend | React 19, TypeScript, Vite, TanStack Router, TanStack Query, Tailwind CSS |
| Base de données | MariaDB / MySQL : une base centrale `lims_central` et une base dédiée par laboratoire (`lims_<code>`) |
| Stockage des fichiers | Disque local du serveur |
| Messagerie | SMTP |
| Intelligence artificielle | LLM compatible OpenAI (Groq par défaut) et embeddings calculés en local (ONNX) |
| Automatisation | n8n : relances, rappels et alertes programmées |
| Temps réel | WebSocket / STOMP |
| Documentation de l'API | OpenAPI / Swagger |

---

## Structure du projet

```
LIMS---labflow/
├── backend/            API REST Spring Boot
│   ├── src/main/java/com/backend/
│   │   ├── modules/        modules métier (demande, échantillon, essai, validation, rapport,
│   │   │                   facturation, stock, planification, plateforme, ia…)
│   │   └── integration/    services externes (SMTP, LLM, n8n, notifications push)
│   ├── src/main/resources/
│   │   ├── application.yaml
│   │   ├── db/migration/central/   migrations de la base centrale
│   │   └── db/migration/tenant/    migrations des bases laboratoires
│   └── .env.example        modèle de configuration
├── frontend/           application web React
├── n8n/                workflows d'automatisation et leur guide
└── docs/               documentation complémentaire
```

---

## Guide d'installation

### Prérequis

| Logiciel | Version |
|---|---|
| Java JDK | 21 |
| Node.js | 18 ou supérieure (20 LTS recommandée), avec npm |
| MariaDB ou MySQL | MariaDB 10.6+ ou MySQL 8+ (XAMPP convient) |
| n8n | optionnel, pour les automatisations |

Maven n'a pas besoin d'être installé : le projet fournit son propre wrapper (`mvnw`).

### 1. Récupérer le projet

```powershell
git clone <url-du-depot> LIMS---labflow
```

```powershell
cd LIMS---labflow
```

### 2. Créer la base de données centrale

Démarrez le serveur MariaDB ou MySQL, puis exécutez :

```sql
CREATE DATABASE lims_central CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

L'application crée automatiquement les bases des laboratoires et leur schéma. L'utilisateur de la base doit donc avoir le droit de créer des bases.

### 3. Configurer le backend

```powershell
Copy-Item backend\.env.example backend\.env
```

Renseignez ensuite `backend/.env`. La section [Configuration](#configuration) détaille les variables.

### 4. Installer le frontend

```powershell
Copy-Item frontend\.env.example frontend\.env
```

```powershell
npm --prefix frontend install
```

### 5. Installer les automatisations n8n (optionnel)

```powershell
npx n8n import:workflow --separate --input=n8n/workflows/
```

Dans n8n, créez ensuite deux identifiants :

- un identifiant **Header Auth** nommé `X-Webhook-Secret`, dont la valeur est celle de `N8N_WEBHOOK_SECRET` ;
- un identifiant **SMTP**.

Activez ensuite les workflows. La procédure complète se trouve dans [n8n/GUIDE-n8n.md](n8n/GUIDE-n8n.md).

---

## Démarrage de l'application

Lancez les services dans deux terminaux, depuis la racine du projet.

**Backend**

```powershell
.\backend\mvnw.cmd -f backend\pom.xml spring-boot:run
```

**Frontend**

```powershell
npm --prefix frontend run dev
```

**n8n (optionnel)**

```powershell
npx n8n
```

Au premier démarrage, le backend :

- applique les migrations de la base centrale et des bases des laboratoires ;
- crée le compte Super Administrateur défini dans la configuration ;
- télécharge le modèle d'embeddings utilisé par l'assistant IA.

| Service | Adresse |
|---|---|
| Application web | http://localhost:5173 |
| API REST | http://localhost:8081/api |
| Documentation de l'API | http://localhost:8081/swagger-ui.html |
| n8n | http://localhost:5678 |

**Build de production du frontend**

```powershell
npm --prefix frontend run build
```

Les fichiers générés se trouvent dans `frontend/dist`.

---

## Configuration

Le backend lit sa configuration dans `backend/.env`. Ce fichier contient des secrets et n'est pas versionné. Le modèle commenté est [backend/.env.example](backend/.env.example).

| Variable | Description |
|---|---|
| `DB_CENTRAL_URL`, `DB_CENTRAL_USERNAME`, `DB_CENTRAL_PASSWORD` | Connexion à la base centrale |
| `JWT_SECRET` | Clé de signature des jetons d'authentification (au moins 32 caractères) |
| `SUPER_ADMIN_EMAIL`, `SUPER_ADMIN_PASSWORD` | Compte Super Administrateur créé au premier démarrage |
| `MAIL_MAILER`, `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_ENCRYPTION`, `MAIL_FROM_ADDRESS`, `MAIL_FROM_NAME` | Serveur SMTP pour les e-mails et les codes de connexion |
| `APP_STORAGE_PATH` | Dossier de stockage des documents (rapports, pièces jointes) |
| `LLM_API_URL`, `LLM_API_KEY`, `LLM_MODEL` | Fournisseur du modèle de langage de l'assistant IA |
| `LABFLOW_MODELES_DIR` | Dossier du modèle d'embeddings local |
| `N8N_WEBHOOK_BASE_URL`, `N8N_WEBHOOK_SECRET` | Liaison avec n8n |
| `APP_SIGNATURE_KEYSTORE_PASSWORD` | Certificat de signature électronique des rapports |
| `APP_DEMO_SEED` | Chargement de données de démonstration sur une base vide |
| `APP_COMPTES_DEMO_AUTORISES` | Autorisation de connexion des comptes de démonstration |

Côté frontend, `frontend/.env` définit `VITE_BACKEND_URL`, l'adresse du backend (par défaut `http://localhost:8081`).

---

## Guide d'utilisation

### Premier accès

1. Connectez-vous avec le compte **Super Administrateur** défini dans la configuration.
2. Créez un laboratoire, ou acceptez une demande d'intégration, puis créez son **administrateur**.
3. L'administrateur du laboratoire se connecte et effectue les opérations suivantes :
   - il complète les **paramètres** du laboratoire (coordonnées, localisation, horaires) ;
   - il crée le **catalogue** des essais ;
   - il crée les comptes des **employés** : responsable, techniciens et accueil.
4. Le laboratoire apparaît alors dans l'annuaire public. Les clients peuvent s'inscrire et lui adresser des demandes.

### Parcours d'une analyse

| Étape | Espace | Action |
|---|---|---|
| 1. Demande | Client ou Accueil | Le client compose son panier en ligne, ou l'accueil enregistre la demande d'un client sur site. |
| 2. Réception | Accueil | Les échantillons sont réceptionnés, contrôlés et étiquetés. Le paiement est encaissé en caisse. |
| 3. Planification | Responsable | Les essais sont affectés aux techniciens. |
| 4. Analyse | Technicien | Les résultats sont saisis ou importés par CSV. Les non-conformités sont signalées. |
| 5. Validation | Responsable | Les résultats sont validés, ou renvoyés au technicien pour correction. |
| 6. Rapport | Responsable | Le rapport signé est généré et mis à disposition du client. |
| 7. Facturation | Administrateur / Accueil | La facture est émise et le paiement est suivi. |
| 8. Consultation | Client | Le client télécharge son rapport et sa facture, puis répond à l'enquête de satisfaction. |

À chaque étape, les acteurs concernés reçoivent une notification en temps réel et, si besoin, un e-mail.

### Données de démonstration

Pour une présentation, le backend peut charger un jeu de données de démonstration sur une base vide : deux laboratoires, leur personnel, des clients et des demandes à différents stades. Pour l'activer :

- mettez `APP_DEMO_SEED=true` pour charger les données ;
- mettez `APP_COMPTES_DEMO_AUTORISES=true` pour autoriser la connexion des comptes de démonstration.

Le mot de passe commun des comptes de démonstration est `Labflow2026!`.

| Espace | Laboratoire Atlas | Laboratoire Nord |
|---|---|---|
| Administrateur | `admin.atlas@labflow.ma` | `admin.nord@labflow.ma` |
| Responsable | `resp.atlas@labflow.ma` | `resp.nord@labflow.ma` |
| Technicien | `tech.atlas@labflow.ma` | `tech.nord@labflow.ma` |
| Accueil | `accueil.atlas@labflow.ma` | `accueil.nord@labflow.ma` |
| Client | `client.atlas@labflow.ma` | `eaux.nord@labflow.ma` |

> En production, laissez `APP_COMPTES_DEMO_AUTORISES=false`.

---

## Documentation complémentaire

| Document | Contenu |
|---|---|
| [docs/demarrage.md](docs/demarrage.md) | Procédure de démarrage détaillée |
| [n8n/GUIDE-n8n.md](n8n/GUIDE-n8n.md) | Installation et description des workflows d'automatisation |
| [docs/GUIDE-CHATBOT-IA.md](docs/GUIDE-CHATBOT-IA.md) | Fonctionnement de l'assistant IA |
| [docs/GUIDE-TESTS-ESPACES.md](docs/GUIDE-TESTS-ESPACES.md) | Scénarios de recette par espace |
| [docs/AUDIT-COMPLET.md](docs/AUDIT-COMPLET.md) | Audit fonctionnel et technique |
