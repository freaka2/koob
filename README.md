# koob

Aide à la définition des politiques de gestion des stocks (taille de lot, fréquence d'approvisionnement,
stockage magasin / bord de ligne) à partir d'une analyse ABC/XYZ, pour les responsables supply chain
de l'industrie. Les extractions brutes des ERP (SAP, Sage…) sont chargées dans un entrepôt DuckDB local
interrogé comme un cube OLAP.

## Lancer

```
mvn spring-boot:run
```

Puis ouvrir http://127.0.0.1:8080 et cliquer sur « Charger l'exemple SAP ».
Les données sont stockées dans `~/.koob/koob.duckdb` (propriété `koob.duckdb.url`), les mappings dans
`~/.koob/mappings` ; rien ne quitte le poste.

- `/` : tableau de bord (surstock, gains, paramètres actuels → cibles, top 10, matrice ABC/XYZ, Pareto,
  courbe de stock simulée par référence, paramétrage des classes et des politiques).
- `/donnees.html` : import des extractions, éditeur de mappings, explorateur du cube.

## Architecture hexagonale

| Couche | Package | Rôle |
|---|---|---|
| domaine | `com.koob.domaine` | modèle (`modele`), ports entrants / sortants (`port`), services métier (`service`). Ne dépend que du JDK. |
| api | `com.koob.api` | adaptateurs entrants REST ; n'utilise que les ports entrants. |
| infra | `com.koob.infra` | adaptateurs sortants : lecture des fichiers (`extraction`), dépôt des mappings (`mapping`), entrepôt DuckDB (`duckdb`), assemblage Spring (`config`). |

Ces règles sont vérifiées par `ArchitectureTest` (ArchUnit).

## Import agnostique de l'ERP

Chaque import se fait avec un **mapping** : pour chaque champ du modèle interne (`GET /api/modele-interne`),
une colonne du fichier ou une valeur fixe, plus la table des codes mouvement ERP → type interne, la
convention de signe, le format des dates et des nombres. Deux mappings SAP sont fournis
(`sap-mb51` : en-têtes français MB51 ; `sap-tables` : noms techniques MATNR, BWART, SHKZG…) ;
l'utilisateur crée les siens (Sage, autre ERP) depuis la page Données.

Fichiers acceptés : CSV (`;`, `,`, tabulation) ou liste SAP non convertie (`|`), UTF-8 ou Windows-1252.

## Analyse

- **ABC** sur la valeur consommée (ou quantité, nombre de sorties), bornes par défaut 80 / 95 %.
- **XYZ** sur le coefficient de variation de la demande mensuelle (ou hebdomadaire), bornes 0,5 / 1.
- **Politique cible par segment** : quantité économique (Wilson), couverture en jours ou lot pour lot,
  taux de service → stock de sécurité, emplacement magasin / bord de ligne.
- **Gains** : surstock (stock final au-delà du stock maximum cible) et son coût de possession,
  économies de possession et de passation, trésorerie libérée, stock dormant.

## API

| Méthode | Chemin | Description |
|---|---|---|
| POST | `/api/imports` | multipart `mapping` + `articles` + `mouvements` ; remplace le jeu de données |
| POST | `/api/imports/exemple` | charge le jeu SAP d'exemple fourni |
| GET | `/api/etat` | nombre d'articles, de mouvements, période couverte |
| GET | `/api/cube` | `dimensions` (FAMILLE, ARTICLE, SITE, MAGASIN, TYPE_MOUVEMENT, ANNEE, MOIS), `types`, `du`, `au`, `sousTotaux` |
| GET | `/api/modele-interne` | champs cibles du modèle interne |
| GET / PUT / DELETE | `/api/mappings[/{id}]` | lister, lire, enregistrer, supprimer un mapping (les prédéfinis sont protégés) |
| POST | `/api/mappings/apercu` | multipart `nature` + `fichier` : en-têtes, premières lignes, mapping proposé |
| GET | `/api/analyse/parametres` | paramètres d'analyse par défaut |
| GET / POST | `/api/analyse` | analyse ABC/XYZ complète (POST : avec des paramètres personnalisés) |
| POST | `/api/analyse/courbe?code=&site=` | stock réel et stock simulé avec la politique cible |
