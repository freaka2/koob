# Publier koob en ligne

La version hébergée permet de donner une simple adresse à quelqu'un pour qu'il essaie koob avec ses propres
extractions, sans installation. Elle s'active avec le profil Spring `heberge` (déjà positionné dans l'image Docker).
Le mode poste local, lui, ne change pas.

## Principe

- **Pas de comptes utilisateurs.** L'accès se donne par **code d'accès**, créé dans `/admin.html` et transmis à la
  main (mail, message). Un code fixe une durée (jours), un nombre d'espaces et une taille maximale d'envoi (Mo).
  Le serveur ne garde que l'empreinte SHA-256 du code.
- **Un espace par visiteur**, chiffré (AES-256-GCM) avec une clé générée à l'ouverture et **montrée une seule
  fois**. Le serveur ne la conserve pas : sans elle, les fichiers de l'espace sont illisibles, y compris pour
  l'administrateur ou en cas de vol du disque. Perdue, elle ne peut pas être régénérée.
- Le cube de chaque espace est une **base DuckDB sur disque, chiffrée par DuckDB** (AES-256-GCM, clé dérivée de
  celle de l'espace) : fichier de base, journal et fichiers temporaires de débordement. Les autres données
  (mappings, scénarios, organisation…) sont des fichiers chiffrés par koob.
- La clé voyage dans le fragment d'URL (`#k=…`), qui n'est jamais envoyé au serveur ni écrit dans les journaux ;
  le navigateur la mémorise ensuite et la transmet dans l'en-tête `X-Koob-Acces`.
- **Démonstration libre** (désactivable) : sans code, un visiteur obtient un espace de 24 h limité à l'exemple
  fourni ; il ne peut pas envoyer de fichiers.
- **Demande de code d'essai** : si `KOOB_CONTACT` est renseigné (adresse e-mail ou formulaire `https://`), un
  bouton « Demander un code d'essai » apparaît sur la page d'accueil de l'espace, dans un bandeau en haut des pages
  d'un espace de démonstration, et dans le message qui refuse l'envoi de fichiers en démonstration. Avec une
  adresse e-mail, le bouton ouvre un message pré-rempli (société, ERP, nombre d'articles).
- **Purge automatique** : espaces expirés, inactifs depuis 30 jours ou dont le code a été révoqué.

## Ce que le chiffrement protège, et ce qu'il ne protège pas

| Situation | Protégé ? |
|---|---|
| Disque, sauvegarde ou volume du serveur copié | Oui : tout est chiffré, noms de fichiers compris |
| Administrateur qui parcourt `/data` | Oui |
| Autre visiteur | Oui : chaque espace a sa propre clé |
| Serveur compromis **pendant** qu'un visiteur travaille | En partie : il voit quantités, dates, prix et sites, mais pas les références (voir ci-dessous) |
| Clé perdue par le visiteur | Données irrécupérables (c'est voulu) |

### Références pseudonymisées dans le navigateur

Dans un espace ouvert avec un code (pas en démonstration), le navigateur tire une seconde clé, placée après
`&p=` dans le lien d'accès, que le serveur ne reçoit jamais. Avant chaque envoi de fichier, il remplace les
colonnes qui identifient l'entreprise par des pseudonymes `ZK…` (HMAC-SHA-256 de la valeur avec cette clé) :
codes article, désignations, familles, fournisseurs, numéros de commande, approvisionneurs. Les colonnes sont
reconnues par leurs en-têtes (mêmes synonymes que le serveur) et par les mappings.

- Le serveur calcule sur les pseudonymes : un même article a le même pseudonyme dans tous les fichiers
  (`000123` et `123` compris), les rapprochements articles / mouvements / réceptions / affectations tiennent.
- La table pseudonyme → valeur réelle est chiffrée dans le navigateur (AES-256-GCM, clé dérivée de `p`), puis
  confiée au serveur (`/api/espace/correspondances`), qui la chiffre une seconde fois avec la clé de l'espace.
- Le navigateur remet les vraies valeurs dans les réponses JSON et les exports CSV, et retraduit en
  pseudonymes les valeurs que la page renvoie (taux par article, affectations…), y compris un code ou une
  désignation écrits dans un texte libre (titre d'action, fiche A3, observation), pris comme mot entier. Tout se fait dans
  [`espace.js`](../src/main/resources/static/espace.js) ; le module est testé sous Node (`node --test 'src/test/js/*.test.mjs'`).
- Restent en clair pour le serveur : quantités, dates, prix, sites, magasins, types de mouvement, postes.
  Le tri alphabétique fait par le serveur suit les pseudonymes.
- Un lien sans `&p=` ouvre l'espace mais affiche les pseudonymes, avec un message qui demande le lien complet.

Il faut donc encore faire confiance à l'hébergeur pour les quantités et les prix. Pour des données très
sensibles, utiliser la version poste local.

## Choisir un hébergement

Un serveur avec Docker suffit. Pour des données d'entreprises européennes, préférer un hébergeur européen
(RGPD, pas de soumission au Cloud Act) :

- **Scaleway** ou **OVHcloud** : petite instance (2 vCPU, 4 à 8 Go de mémoire) avec Docker, environ 10 à 25 € par mois ;
- **Clever Cloud** : plateforme gérée qui construit directement le `Dockerfile` (prévoir un volume persistant
  monté sur `/data`).

Mémoire : chaque espace ouvert garde au plus 512 Mo de son cube en cache (`koob.hebergement.memoire-espace-mo`) ;
le reste est lu sur disque au besoin. Les espaces inutilisés depuis 10 minutes sont refermés et libèrent leur
mémoire ; les rouvrir est immédiat (moins d'une seconde, même pour plusieurs millions de mouvements).

## Installation sur un serveur (Docker Compose + HTTPS automatique)

1. Faire pointer le nom de domaine vers l'adresse IP du serveur (enregistrements DNS A et AAAA).
2. Ouvrir les ports 80 et 443 ; fermer tout le reste (SSH excepté).
3. Sur le serveur :

   ```sh
   git clone https://github.com/freaka2/koob.git && cd koob/deploiement
   cp .env.exemple .env
   openssl rand -base64 32        # à recopier dans KOOB_ADMIN_JETON
   nano .env                      # KOOB_DOMAINE, KOOB_ADMIN_JETON…
   docker compose up -d --build
   ```

Caddy obtient le certificat HTTPS et le renouvelle seul. koob n'est joignable que par Caddy.

Mise à jour : `git pull && docker compose up -d --build`. Les espaces sont conservés dans le volume `koob-donnees`.

Avec une image construite par la CI de votre forge (voir [`mise-en-ligne.md`](mise-en-ligne.md), partie C) :
renseigner `KOOB_IMAGE` (ex. `git.koob.fr/koob/koob:0.5.0`), puis `docker compose pull koob && docker compose up -d
--no-build`. Le serveur ne compile plus rien.

### Site de présentation sur le même serveur

Caddy sert aussi les sites décrits dans `deploiement/sites/*.caddy` (aucun par défaut). Pour un site statique sur
le domaine principal, `www` redirigé vers lui :

1. `KOOB_VITRINE=koob.fr` dans `.env`, et les enregistrements DNS de `koob.fr` et `www.koob.fr` ;
2. les pages dans `deploiement/vitrine/` (`index.html`…) ;
3. `cp sites/vitrine.caddy.exemple sites/vitrine.caddy && docker compose up -d`.

`/.well-known/security.txt` du site de présentation est celui de koob. `sites/*.caddy`, `vitrine/` et `.env` restent
hors du dépôt (`deploiement/.gitignore`).

### Variables

| Variable | Rôle | Défaut |
|---|---|---|
| `KOOB_DOMAINE` | Nom de domaine servi en HTTPS | obligatoire |
| `KOOB_ADMIN_JETON` | Secret de `/admin.html`, 24 caractères minimum ; vide = administration désactivée | obligatoire en compose |
| `KOOB_DEMO_LIBRE` | Espaces de démonstration sans code | `true` |
| `KOOB_CONTACT` | Où demander un code d'essai : adresse e-mail ou adresse `https://` d'un formulaire ; vide = pas de bouton | vide |
| `KOOB_SECURITE` | Où signaler une faille : adresse e-mail ou `https://` ; publie `/.well-known/security.txt` (RFC 9116, expiration recalculée à un an à chaque lecture) | vide = pas de fichier |
| `KOOB_CODE_SOURCE` | Dépôt du code source, en `https://` : lien « Code source (AGPL) » des pages, que l'AGPL impose pour une version en ligne | `https://github.com/freaka2/koob` |
| `KOOB_VITRINE` | Domaine du site de présentation (voir ci-dessus) | vide |
| `KOOB_IMAGE` | Image à utiliser au lieu d'une construction sur le serveur | vide (`koob:local`, construite) |
| `KOOB_ESPACES_MAX` | Nombre maximal d'espaces sur le serveur | `200` |
| `KOOB_MEMOIRE` | Mémoire du conteneur koob | `4g` |
| `KOOB_DONNEES` | Répertoire des données dans le conteneur | `/data` |

## Donner un accès

1. Ouvrir `https://<domaine>/admin.html` et saisir le jeton d'administration (gardé le temps de l'onglet seulement).
2. Créer un code : libellé (pour s'y retrouver, ex. « Usine de Lyon »), durée, nombre d'espaces, taille d'envoi.
3. Copier le message proposé et l'envoyer à la personne. **Le code n'est affiché qu'une fois.**
4. La personne ouvre `https://<domaine>/espace.html`, saisit le code, obtient son lien personnel avec la clé
   et doit l'enregistrer (gestionnaire de mots de passe, fichier).

Un code peut être révoqué à tout moment : ses espaces sont supprimés au passage suivant de la purge.

## Gros fichiers

- **Le navigateur compresse chaque envoi** (gzip, au fil de la lecture, pseudonymisation comprise) : une
  extraction CSV pèse 5 à 10 fois moins à l'envoi. Les limites d'envoi (200 Mo au total, et celle de chaque code)
  portent sur la taille **compressée**. Une fois décompressé, un fichier ne peut dépasser
  `koob.import.decompresse-max-mo` (2 Go par défaut en version hébergée).
- **Les mouvements vont du fichier à la base au fil de la lecture** : ni le fichier ni les mouvements ne sont
  gardés en entier en mémoire, et la base de chaque espace est sur disque. Le volume d'une extraction n'est donc
  plus borné par la mémoire. Seul le fichier envoyé (compressé) reste en mémoire le temps de l'import, pour ne
  jamais être écrit en clair sur le disque : prévoir au moins 2 à 3 fois la taille d'envoi maximale en mémoire Java
  (le conteneur en réserve 60 % de la sienne). Un import qui échoue, même en cours de lecture, laisse les données
  précédentes en place. Repères mesurés en version hébergée (extraction MB51, 180 articles) :

  | Mouvements | CSV | Envoyé | Mémoire Java du serveur | Import | Analyse famille × mois |
  |---|---|---|---|---|---|
  | 6,5 millions | 342 Mo | 30 Mo | 256 Mo suffisent | ~16 s | 0,2 s |
  | 19,4 millions | 1,1 Go | 127 Mo | 512 Mo suffisent | ~43 s | 0,3 s |

  Dans le navigateur, la pseudonymisation de 342 Mo prend une dizaine de secondes avec ~110 Mo de mémoire.
- **Place sur disque** : 40 Mo de base chiffrée pour 6,5 millions de mouvements, jusqu'à 2 fois plus après des
  imports successifs (DuckDB réutilise la place libérée sans rendre le fichier plus petit).

## Durcissement déjà en place

- En-têtes de sécurité : CSP, `X-Content-Type-Options`, `X-Frame-Options: DENY`, `Referrer-Policy: no-referrer`,
  HSTS derrière HTTPS, `Cache-Control: no-store` sur l'API.
- Limitation de débit par adresse IP : 600 requêtes par minute, 10 créations d'espace par heure,
  20 échecs d'authentification par quart d'heure.
- Cubes DuckDB en mémoire, sans accès aux fichiers ni au réseau ; fichiers envoyés gardés en mémoire (jamais écrits
  en clair sur le disque).
- Exports CSV protégés contre l'injection de formules Excel.
- Conteneur : utilisateur sans privilèges, système de fichiers en lecture seule, aucune capacité Linux.
- Messages d'erreur sans détail technique.
- CI GitHub : tests à chaque modification, construction de l'image ; Dependabot pour les mises à jour de sécurité.

## Limites connues

- La CSP autorise encore les scripts en ligne (`'unsafe-inline'`), présents dans les pages.
- La limitation de débit est tenue en mémoire : elle vaut pour un seul serveur et repart à zéro au redémarrage.
- Pas de sauvegarde automatique : sauvegarder le volume `koob-donnees` (il est chiffré, la sauvegarde peut être
  confiée à un tiers). Sans la clé du visiteur, une sauvegarde ne permet de rien relire.

## Avant d'ouvrir au public

- Compléter `confidentialite.html` (éditeur, hébergeur, contact, durée de conservation) : les champs
  `[à compléter]` sont des exigences légales (LCEN, RGPD).
- Tester une sauvegarde puis une restauration du volume.
