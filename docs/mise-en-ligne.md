# Mettre koob en ligne : liste des choses à faire

Tout ce qu'il faut faire pour ouvrir la version hébergée au public, puis pour héberger le code sur sa propre forge.
L'installation technique du serveur est détaillée dans [`deploiement.md`](deploiement.md) ; cette page en est la
liste de contrôle, du nom de domaine aux sauvegardes.

Les tarifs sont des ordres de grandeur, à vérifier chez chaque fournisseur. La disponibilité des noms de domaine
se vérifie chez le registraire.

## A. Noms de domaine et adresses

**Domaine principal**, par ordre de préférence :

1. `koob.fr` : clientèle française, registre Afnic (titulaire résidant dans l'Union européenne) ;
2. `koob.eu` ou `koob.app` (le `.app` impose HTTPS, ce que koob fait déjà) ;
3. si `koob` est pris : `koob-stock.fr`, `koob-appro.fr`, `getkoob.fr`, `koob-supply.eu`.

Avant d'acheter, vérifier que « koob » n'est pas une marque déposée dans le même domaine d'activité (base des marques
de l'INPI) ; envisager de la déposer.

**Plan d'adresses** (avec `koob.fr`) :

| Adresse | Rôle | Machine |
|---|---|---|
| `https://koob.fr` (et `www.koob.fr` redirigé) | Site de présentation statique : essai, téléchargement, contact | serveur appli (`KOOB_VITRINE`) |
| `https://app.koob.fr` | Version hébergée (`KOOB_DOMAINE`) : `/espace.html`, `/admin.html` | serveur appli |
| `https://git.koob.fr` | Forge : code, tickets, versions publiées, registre d'images | serveur forge |
| `https://docs.koob.fr` | Facultatif : méthodologie et déploiement, publiés depuis `docs/` | serveur forge |
| `https://statut.koob.fr` | Facultatif : page d'état (Uptime Kuma) | **pas** le serveur appli |
| `contact@koob.fr` | Demandes de code d'essai (`KOOB_CONTACT`) | messagerie |
| `securite@koob.fr` | Signalement de failles (`KOOB_SECURITE`, publié dans `/.well-known/security.txt`) | messagerie |

## B. Mettre l'application en ligne

### 1. Juridique (avant l'ouverture au public)

- [ ] Statut de l'éditeur (micro-entreprise, société…).
- [ ] Compléter les passages `[à compléter]` de `confidentialite.html` : éditeur, hébergeur (nom, adresse,
      téléphone), contact, durée de conservation.
- [ ] Mentions légales (LCEN) et conditions d'utilisation de l'essai.
- [ ] Registre des traitements (RGPD) ; accepter le contrat de sous-traitance (DPA) de l'hébergeur.
- [ ] Cookies : la clé d'espace gardée par le navigateur est strictement nécessaire au service ; pas de bandeau
      tant qu'aucune mesure d'audience n'est ajoutée.

### 2. Domaine et DNS

- [ ] Acheter le domaine ; double authentification sur le compte du registraire, verrouillage du domaine,
      renouvellement automatique.
- [ ] Activer DNSSEC.
- [ ] Enregistrements A / AAAA de `koob.fr`, `www`, `app` et `git`.
- [ ] Enregistrement CAA : `0 issue "letsencrypt.org"` (seul Let's Encrypt, utilisé par Caddy, peut émettre un
      certificat).
- [ ] Messagerie : MX, SPF, DKIM, DMARC (`p=quarantine`). Boîte incluse chez le registraire, ou Infomaniak,
      Proton…

### 3. Serveur de l'application

- [ ] VPS européen : 2 à 4 vCPU, 8 Go de mémoire, 80 Go de disque ou plus (OVHcloud, Scaleway, Hetzner…), environ
      8 à 20 € HT par mois.
- [ ] Debian 13 ou Ubuntu 24.04 LTS ; connexion SSH par clé seulement (`PasswordAuthentication no`,
      `PermitRootLogin no`) ; un utilisateur avec sudo.
- [ ] Pare-feu : 22, 80 et 443 seulement ; `unattended-upgrades` pour les correctifs de sécurité.
- [ ] Docker et son extension Compose, depuis le dépôt officiel de Docker.

### 4. Déploiement (voir [`deploiement.md`](deploiement.md))

- [ ] `deploiement/.env` : `KOOB_DOMAINE=app.koob.fr`, `KOOB_ADMIN_JETON` (`openssl rand -base64 32`),
      `KOOB_CONTACT=contact@koob.fr`, `KOOB_SECURITE=securite@koob.fr`, `KOOB_ESPACES_MAX` et `KOOB_MEMOIRE` selon
      la machine.
- [ ] `KOOB_CODE_SOURCE` : l'adresse du dépôt public. L'AGPL impose de proposer le code source aux utilisateurs
      d'une version en ligne ; le lien « Code source (AGPL) » des pages y mène.
- [ ] `docker compose up -d --build`.
- [ ] Site de présentation : `KOOB_VITRINE=koob.fr`, pages dans `deploiement/vitrine/`,
      `sites/vitrine.caddy.exemple` copié en `sites/vitrine.caddy`.

### 5. Exploitation

- [ ] Sauvegarde du volume `koob-donnees` (déjà chiffré) chaque nuit avec `restic`, vers un stockage objet **chez
      un autre fournisseur** que le serveur.
- [ ] Restauration testée une fois de bout en bout.
- [ ] Instantanés du VPS chez l'hébergeur, en plus.
- [ ] Surveillance de `app.koob.fr` (disponibilité, expiration du certificat) et de la place sur disque.

### 6. Vérifications avant l'ouverture

- [ ] SSL Labs, securityheaders.com, Mozilla Observatory.
- [ ] `https://app.koob.fr/.well-known/security.txt` répond avec la bonne adresse.
- [ ] Parcours complet depuis l'extérieur : démonstration libre, code créé dans `/admin.html`, espace ouvert avec
      le code, import, export.
- [ ] Démonstration libre ouverte ou non (`KOOB_DEMO_LIBRE`) ; limites de chaque code.

## C. Héberger le code sur sa propre forge

GitHub n'existe pas en version libre (GitHub Enterprise Server est payant et propriétaire). Les deux forges libres
courantes sont **Forgejo** et **GitLab CE** ; Forgejo est recommandé pour koob :

| | Forgejo | GitLab CE |
|---|---|---|
| Mémoire | environ 1 Go | 8 Go au moins en pratique |
| CI | Forgejo Actions, syntaxe de GitHub Actions : [`.forgejo/workflows/ci.yml`](../.forgejo/workflows/ci.yml) est prêt | `.gitlab-ci.yml` à écrire |
| Dépôt au format SHA-256 (celui de koob) | pris en charge | expérimental, à vérifier sur la version installée |
| Registre d'images, versions publiées, miroir vers GitHub | oui | oui |
| Licence, gouvernance | GPL, association Codeberg e.V. | « open core », fonctions avancées payantes |

### 1. Machine

- [ ] Un VPS **séparé** du serveur de l'application : la CI exécute du code, le serveur de l'application garde des
      données de clients.
- [ ] 4 vCPU et 8 Go : le lanceur compile avec Maven et ouvre Chromium pour les tests de pages. Environ 10 à
      25 € HT par mois.

### 2. Installation

- [ ] Forgejo, PostgreSQL et Caddy en Docker Compose, sur `git.koob.fr`.
- [ ] Inscriptions fermées, double authentification pour l'administrateur.
- [ ] Git en SSH sur le port 22, administration SSH du serveur sur un autre port (ou Git sur 2222).
- [ ] SMTP pour les notifications.

### 3. Migration

- [ ] *Nouvelle migration › GitHub*, avec un jeton en lecture : code, tickets, PR, versions publiées, wiki.
      Vérifier que l'historique SHA-256 est repris à l'identique (`git rev-parse HEAD` des deux côtés).

### 4. CI

- [ ] `forgejo-runner` installé et enregistré, étiquette
      `ubuntu-latest:docker://ghcr.io/catthehacker/ubuntu:act-24.04`, accès au démon Docker pour le job `image`
      (`container.docker_host: automount`).
- [ ] Secret `REGISTRE_JETON` du dépôt : jeton d'application avec le droit `write:package`.
- [ ] Remplacer ce qui n'existe que sur GitHub :
  - CodeQL → Semgrep (`semgrep scan --config p/java --config p/javascript`) ;
  - Dependabot → Renovate auto-hébergé ;
  - installateurs macOS et Windows (`publication.yml`) : pas de lanceur macOS auto-hébergé ; les garder sur le
    miroir GitHub.

### 5. Réglages de koob qui pointent vers la forge

- [ ] `KOOB_CODE_SOURCE=https://git.koob.fr/koob/koob` sur le serveur de l'application (lien AGPL).
- [ ] Application de bureau : `koob.code-source` et
      `koob.version.source=https://git.koob.fr/api/v1/repos/koob/koob/releases/latest` (ou les variables
      `KOOB_CODE_SOURCE` et `KOOB_VERSION_SOURCE`). La recherche de mise à jour lit l'API de Forgejo comme celle
      de GitHub et n'accepte que les pages de version de ce dépôt.
- [ ] Liens du README, de `deploiement.md` (`git clone`) et de `CLAUDE.md` (livraison par PR sur GitHub).

### 6. Registre d'images et déploiement

- [ ] Une étiquette `vX.Y.Z` posée par le mainteneur pousse `git.koob.fr/koob/koob:X.Y.Z` et `:latest`.
- [ ] Sur le serveur de l'application : `KOOB_IMAGE=git.koob.fr/koob/koob:X.Y.Z`, puis
      `docker compose pull koob && docker compose up -d --no-build`.

### 7. Miroir GitHub (conseillé)

- [ ] Miroir en écriture de Forgejo vers `github.com/freaka2/koob` (ou l'inverse : GitHub principal, miroir en
      lecture dans Forgejo). Il garde la visibilité du projet, les installateurs macOS / Windows et les sessions
      Claude Code, qui ne travaillent qu'avec GitHub.

### 8. Sauvegarde et surveillance de la forge

- [ ] `forgejo dump` et `pg_dump` chaque nuit, envoyés par `restic` hors de la machine.
- [ ] Uptime Kuma sur ce serveur pour `statut.koob.fr` (surveille `app.koob.fr`), et un service externe pour la
      forge elle-même.

## D. Ordre conseillé et budget

1. Semaine 1 : marque, domaine, DNS, messagerie ; serveur de l'application ; mentions légales ; ouverture de
   `app.koob.fr`, sauvegardes testées.
2. Semaine 2 : forge, migration, lanceur de CI, GitHub gardé en parallèle.
3. Semaine 3 : CodeQL et Dependabot remplacés, déploiement par image, bascule de la source principale.

| Poste | Par mois, HT |
|---|---|
| Domaine (10 à 15 € par an) | environ 1 € |
| Messagerie | 0 à 5 € |
| Serveur de l'application | 8 à 20 € |
| Serveur de la forge | 10 à 25 € |
| Sauvegardes externes | 1 à 5 € |
| **Total** | **environ 20 à 55 €** |
