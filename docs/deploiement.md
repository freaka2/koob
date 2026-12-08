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
- La clé voyage dans le fragment d'URL (`#k=…`), qui n'est jamais envoyé au serveur ni écrit dans les journaux ;
  le navigateur la mémorise ensuite et la transmet dans l'en-tête `X-Koob-Acces`.
- **Démonstration libre** (désactivable) : sans code, un visiteur obtient un espace de 24 h limité à l'exemple
  fourni ; il ne peut pas envoyer de fichiers.
- **Purge automatique** : espaces expirés, inactifs depuis 30 jours ou dont le code a été révoqué.

## Ce que le chiffrement protège, et ce qu'il ne protège pas

| Situation | Protégé ? |
|---|---|
| Disque, sauvegarde ou volume du serveur copié | Oui : tout est chiffré, noms de fichiers compris |
| Administrateur qui parcourt `/data` | Oui |
| Autre visiteur | Oui : chaque espace a sa propre clé |
| Serveur compromis **pendant** qu'un visiteur travaille | Non : les données sont déchiffrées en mémoire le temps de l'analyse |
| Clé perdue par le visiteur | Données irrécupérables (c'est voulu) |

Il faut donc faire confiance à l'hébergeur du serveur pendant l'utilisation. Pour des données très sensibles,
conseiller d'anonymiser les références avant envoi, ou d'utiliser la version poste local.

## Choisir un hébergement

Un serveur avec Docker suffit. Pour des données d'entreprises européennes, préférer un hébergeur européen
(RGPD, pas de soumission au Cloud Act) :

- **Scaleway** ou **OVHcloud** : petite instance (2 vCPU, 4 à 8 Go de mémoire) avec Docker, environ 10 à 25 € par mois ;
- **Clever Cloud** : plateforme gérée qui construit directement le `Dockerfile` (prévoir un volume persistant
  monté sur `/data`).

Mémoire : chaque espace ouvert peut utiliser jusqu'à 512 Mo pour son cube (`koob.hebergement.memoire-espace-mo`).
Les espaces inutilisés depuis 10 minutes sont refermés et libèrent leur mémoire.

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

### Variables

| Variable | Rôle | Défaut |
|---|---|---|
| `KOOB_DOMAINE` | Nom de domaine servi en HTTPS | obligatoire |
| `KOOB_ADMIN_JETON` | Secret de `/admin.html`, 24 caractères minimum ; vide = administration désactivée | obligatoire en compose |
| `KOOB_DEMO_LIBRE` | Espaces de démonstration sans code | `true` |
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
