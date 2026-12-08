# Guide de démarrage — LabFlow LIMS

Ce guide décrit l'installation complète du projet sur un poste Windows, puis son lancement au quotidien.

- La **partie A** (installation) se fait une seule fois.
- La **partie B** (lancement) se fait à chaque session de travail.

> **Important :** chaque commande de ce guide est dans son propre bloc. Copiez et exécutez les commandes **une par une**. Si vous collez deux commandes sur la même ligne, PowerShell les exécute comme une seule commande et Maven échoue avec `Could not find goal 'run.\backend\mvnw.cmd'`.

---

## Vue d'ensemble

| Service | Rôle | Adresse | Obligatoire |
|---|---|---|---|
| MySQL / MariaDB (XAMPP) | Bases de données | `localhost:3306` | Oui |
| Backend Spring Boot | API REST et WebSocket | http://localhost:8081 | Oui |
| Frontend React (Vite) | Interface web | http://localhost:5173 | Oui |
| n8n | Automatisations (relances, rappels) | http://localhost:5678 | Non |

Les services se lancent toujours dans cet ordre : **MySQL → backend → frontend → n8n**.

---

## Partie A — Installation (une seule fois)

### A1. Prérequis

| Logiciel | Version | Vérification |
|---|---|---|
| Java JDK | 21 | `java -version` |
| Node.js | 18 ou supérieure (20 LTS recommandée) | `node -v` |
| npm | fourni avec Node.js | `npm -v` |
| XAMPP (MySQL/MariaDB) | MariaDB 10.6+ ou MySQL 8+ | panneau de contrôle XAMPP |
| Git | récent | `git --version` |

Maven n'a pas besoin d'être installé : le projet fournit son propre wrapper (`backend\mvnw.cmd`).

Vérifiez Java :

```powershell
java -version
```

La version affichée doit commencer par `21`. Sinon, installez le JDK 21, puis faites pointer `JAVA_HOME` vers ce JDK.

### A2. Récupérer le projet

```powershell
git clone <url-du-depot> LIMS---labflow
```

```powershell
cd LIMS---labflow
```

Pour travailler sur une branche précise :

```powershell
git checkout <nom-de-la-branche>
```

### A3. Créer la base de données centrale

1. Ouvrez le panneau de contrôle XAMPP et cliquez sur **Start** en face de **MySQL**.
2. Ouvrez phpMyAdmin (http://localhost/phpmyadmin), allez dans l'onglet **SQL** et exécutez :

```sql
CREATE DATABASE lims_central CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

La collation `utf8mb4_unicode_ci` est requise.

Ne créez pas les bases des laboratoires (`lims_atlas`, `lims_nord`…) : le backend les crée et les migre lui-même au démarrage.

### A4. Configurer le backend

Depuis la racine du projet :

```powershell
Copy-Item backend\.env.example backend\.env
```

Ouvrez `backend\.env` et renseignez au minimum :

| Variable | À renseigner |
|---|---|
| `DB_CENTRAL_USERNAME`, `DB_CENTRAL_PASSWORD` | Identifiants MySQL. Avec XAMPP : `root` et un mot de passe vide. |
| `JWT_SECRET` | Une clé Base64 d'au moins 64 caractères (voir ci-dessous) |
| `SUPER_ADMIN_EMAIL`, `SUPER_ADMIN_PASSWORD` | Le compte Super Administrateur créé au premier démarrage |
| `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM_ADDRESS` | Le compte SMTP. Pour Gmail, utilisez un *mot de passe d'application*. |
| `LLM_API_KEY` | La clé du fournisseur LLM (Groq), pour l'assistant IA |
| `N8N_WEBHOOK_SECRET` | Un secret partagé avec n8n, si vous l'utilisez |
| `APP_SIGNATURE_KEYSTORE_PASSWORD` | Le mot de passe des certificats de signature des rapports |

Pour générer une valeur de `JWT_SECRET` :

```powershell
[Convert]::ToBase64String((1..64 | ForEach-Object { Get-Random -Maximum 256 }))
```

> Le fichier `backend\.env` contient des secrets : il ne doit jamais être commité.

### A5. Installer le frontend

```powershell
Copy-Item frontend\.env.example frontend\.env
```

```powershell
npm --prefix frontend install
```

La valeur par défaut `VITE_BACKEND_URL=http://localhost:8081` convient en local.

### A6. Installer n8n (optionnel)

À faire seulement si vous voulez les automatisations. Importez d'abord les workflows :

```powershell
npx n8n import:workflow --separate --input=n8n/workflows/
```

Ensuite, dans l'interface n8n :

1. Créez un identifiant **Header Auth** nommé `X-Webhook-Secret`, dont la valeur est celle de `N8N_WEBHOOK_SECRET`.
2. Créez un identifiant **SMTP**.
3. Activez les workflows.

Le détail des workflows se trouve dans [n8n/GUIDE-n8n.md](../n8n/GUIDE-n8n.md).

---

## Partie B — Lancement (à chaque session)

Ouvrez un terminal PowerShell **par service** et placez-vous à la racine du projet dans chacun :

```powershell
cd C:\chemin\vers\LIMS---labflow
```

### B1. MySQL

Dans XAMPP, cliquez sur **Start** en face de **MySQL**. Le module doit passer au vert.

### B2. Backend (terminal 1)

```powershell
.\backend\mvnw.cmd -f backend\pom.xml spring-boot:run
```

Si vous êtes déjà dans le dossier `backend`, cette commande équivalente fonctionne aussi :

```powershell
.\mvnw.cmd spring-boot:run
```

Le backend est prêt quand le terminal affiche `Started BackendApplication`.

Le premier démarrage est plus long, car le backend :

- applique les migrations Flyway sur `lims_central` et sur chaque base de laboratoire ;
- crée le compte Super Administrateur ;
- charge les données de démonstration si la base est vide ;
- télécharge le modèle d'embeddings de l'assistant IA (environ 120 Mo).

> N'ajoutez pas le profil `dev` (`-Dspring-boot.run.profiles=dev`) : il désactive les migrations Flyway.

### B3. Frontend (terminal 2)

```powershell
npm --prefix frontend run dev
```

L'interface est prête quand Vite affiche `Local: http://localhost:5173/`. Les appels `/api` et `/ws` sont redirigés vers le backend.

### B4. n8n (terminal 3, optionnel)

```powershell
npx n8n
```

### B5. Vérifier que tout fonctionne

| Vérification | Adresse | Résultat attendu |
|---|---|---|
| Application | http://localhost:5173 | La page d'accueil LabFlow s'affiche |
| Documentation de l'API | http://localhost:8081/swagger-ui.html | La liste des endpoints s'affiche |
| Connexion | http://localhost:5173/login | Le compte Super Administrateur de `backend\.env` se connecte |

Pour vous connecter avec les **comptes de démonstration** (mot de passe `Labflow2026!`), il faut `APP_COMPTES_DEMO_AUTORISES=true` dans `backend\.env`. La liste des comptes se trouve dans le [README](../README.md#données-de-démonstration).

### B6. Arrêter l'application

1. Dans chaque terminal (frontend, backend, n8n), appuyez sur `Ctrl+C`.
2. Arrêtez MySQL dans XAMPP (**Stop**).

---

## Mettre à jour le projet après un `git pull`

1. Arrêtez le backend et le frontend.
2. Récupérez les modifications :

   ```powershell
   git pull
   ```

3. Réinstallez les dépendances du frontend, au cas où elles ont changé :

   ```powershell
   npm --prefix frontend install
   ```

4. Comparez `backend\.env` avec `backend\.env.example` et ajoutez les nouvelles variables.
5. Relancez le backend, puis le frontend. Les nouvelles migrations s'appliquent automatiquement.

---

## Repartir d'une base vide

À utiliser si la base est dans un état incohérent, par exemple après une migration interrompue. **Toutes les données locales sont supprimées.**

1. Arrêtez le backend.
2. Dans phpMyAdmin (onglet **SQL**), supprimez la base centrale et recréez-la :

   ```sql
   DROP DATABASE lims_central;
   CREATE DATABASE lims_central CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
   ```

3. Supprimez aussi les bases des laboratoires (`lims_atlas`, `lims_nord`, et toute autre base `lims_…`) :

   ```sql
   DROP DATABASE IF EXISTS lims_atlas;
   DROP DATABASE IF EXISTS lims_nord;
   ```

4. Relancez le backend : il recrée tout, données de démonstration comprises.

---

## Erreurs au démarrage

| Message | Cause | Solution |
|---|---|---|
| `Could not find goal 'run.\backend\mvnw.cmd'` | Deux commandes collées sur la même ligne | Exécutez une seule commande par ligne : `.\backend\mvnw.cmd -f backend\pom.xml spring-boot:run` |
| `Port 8081 was already in use` | Un ancien backend tourne encore | Arrêtez-le avec la commande ci-dessous |
| `Communications link failure` / `Connection refused` | MySQL n'est pas démarré | Démarrez MySQL dans XAMPP |
| `Unknown database 'lims_central'` | La base centrale n'existe pas | Suivez l'étape A3 |
| `Illegal mix of collations` | La base a été créée sans `utf8mb4_unicode_ci` | Suivez la section « Repartir d'une base vide » |
| `Could not resolve placeholder 'LLM_API_KEY'` | Une variable manque dans `backend\.env` | Comparez votre fichier avec `backend\.env.example` |
| `release version 21 not supported` | Le JDK utilisé n'est pas la version 21 | Installez le JDK 21 et faites pointer `JAVA_HOME` vers lui |
| L'interface affiche « Le serveur LabFlow est arrêté ou redémarre » | Le backend n'est pas encore prêt | Attendez `Started BackendApplication` dans le terminal 1 |

Pour libérer le port 8081 :

```powershell
Get-NetTCPConnection -LocalPort 8081 -State Listen | Select-Object -ExpandProperty OwningProcess | ForEach-Object { Stop-Process -Id $_ -Force }
```
