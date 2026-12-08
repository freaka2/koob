# koob

Aide à la définition des politiques de gestion des stocks (taille de lot, fréquence d'approvisionnement,
stockage magasin / bord de ligne) à partir d'une analyse ABC/XYZ, pour les responsables supply chain
de l'industrie. koob alimente aussi les processus décisionnels de l'entreprise (revue du paramétrage MRP,
S&OP, budget / BFR, obsolescence, achats) et le schéma directeur logistique et industriel (SDLI). Les extractions brutes des ERP (SAP, Sage…) sont chargées dans un entrepôt DuckDB local
interrogé comme un cube OLAP.

## Lancer

```
mvn spring-boot:run
```

Puis ouvrir http://127.0.0.1:8080 et cliquer sur « Charger l'exemple SAP ».
Les données sont stockées dans `~/.koob/koob.duckdb` (propriété `koob.duckdb.url`), les mappings, scénarios
et décisions dans `~/.koob/mappings`, `~/.koob/scenarios` et `~/.koob/decisions` (un fichier JSON par objet) ;
rien ne quitte le poste.

- `/` : tableau de bord (surstock, gains, paramètres actuels → cibles, top 10, matrice ABC/XYZ, Pareto,
  courbe de stock simulée par référence, paramétrage des classes et des politiques).
- `/decisions.html` : journal des décisions (proposition, validation, application, export ERP, mesure des
  gains réalisés) et scénarios de réglages comparés.
- `/reseau.html` : diagnostic multi-sites, mutualisation des stocks, emplacements et surfaces, scénarios de
  schéma directeur (volumes projetés, sites regroupés, coûts, retour sur investissement).
- `/donnees.html` : import des extractions, éditeur de mappings, explorateur du cube.
- `/methode.html` : note de méthode (formules, hypothèses, valeurs par défaut, limites connues), servie depuis
  [`docs/methodologie.md`](docs/methodologie.md).

## Architecture hexagonale

| Couche | Package | Rôle |
|---|---|---|
| domaine | `com.koob.domaine` | modèle (`modele`), ports entrants / sortants (`port`), services métier (`service`). Ne dépend que du JDK. |
| api | `com.koob.api` | adaptateurs entrants REST ; n'utilise que les ports entrants. |
| infra | `com.koob.infra` | adaptateurs sortants : lecture des fichiers (`extraction`), dépôt des mappings (`mapping`), scénarios et décisions en JSON (`json`), entrepôt DuckDB (`duckdb`), assemblage Spring (`config`). |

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
- **Simulation** : la politique cible est rejouée jour par jour sur la consommation réelle ; le stock moyen cible
  est le stock simulé (et non la formule SS + lot / 2), avec le taux de service obtenu (part de la consommation
  servie) et les jours de rupture. Les demandes intermittentes ou erratiques (ADI > 1,32 ou CV > 1) sont signalées.
- **Gains** : surstock (stock final au-delà du stock maximum cible) et son coût de possession,
  économies de possession et de passation, trésorerie libérée, stock dormant.
- **Vérifiabilité** : détail du calcul de chaque article (formule et application numérique) et export CSV pour
  Excel avec toutes les grandeurs intermédiaires. Formules et limites : [`docs/methodologie.md`](docs/methodologie.md).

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
| POST | `/api/analyse/export` | analyse article par article en CSV (Excel), grandeurs intermédiaires comprises |

## Processus décisionnels

Une **décision** fige, au moment où elle est proposée, les paramètres cibles d'un périmètre (toutes les références
à modifier, un segment, une famille, un site, le stock dormant, ou une liste explicite), avec son processus
(revue MRP, S&OP, budget / BFR, obsolescence, achats, SDLI), ses hypothèses et l'effet attendu. Elle passe de
*proposée* à *validée* puis *appliquée* (ou *abandonnée*), chaque étape étant tracée (qui, quand, pourquoi).

- **Export ERP** : fichier CSV des nouveaux paramètres (stock de sécurité, taille de lot, point de commande,
  stock maximum), avec les noms de colonnes et le format de nombre du mapping choisi.
- **Mesure des gains réalisés** : sur les extractions importées ensuite, stock moyen depuis la date
  d'application comparé à la référence figée (au prix figé), et conformité du paramétrage ERP (à 10 % près).

Un **scénario** enregistre un jeu de réglages pour le rejouer et le comparer à d'autres sur les mêmes données ;
une décision peut partir d'un scénario.

## Schéma directeur logistique et industriel

- **Diagnostic multi-sites** : stock, couverture, surstock, dormant, références partagées, transferts, par site.
- **Mutualisation** : pour chaque référence consommée sur plusieurs sites, stocks de sécurité et de cycle site
  par site comparés à un stock unique ; la variabilité de la demande cumulée est mesurée sur les séries réelles.
- **Surfaces** : avec la quantité par palette ou le volume unitaire (champs facultatifs du mapping), stock
  converti en positions palettes et en m², aujourd'hui et avec la cible (magasin / bord de ligne).
- **Scénarios de réseau** : volumes projetés à un horizon (croissance par site et / ou famille), sites regroupés
  sur un site d'accueil existant ou nouveau (stocks et flux fusionnés jour par jour), coûts saisis (transport,
  autres coûts, investissement). Chaque scénario est analysé avec les mêmes calculs que le réseau actuel, puis
  comparé : stock cible, surface, coût annuel total, retour sur investissement.

koob chiffre la part stock, surface et coûts de gestion des choix de réseau ; il ne remplace pas un outil
d'optimisation de réseau de transport.

| Méthode | Chemin | Description |
|---|---|---|
| GET / POST | `/api/scenarios` | lister, créer un scénario |
| GET / PUT / DELETE | `/api/scenarios/{id}` | lire, remplacer, supprimer |
| POST | `/api/scenarios/evaluation` | évaluer un scénario sans l'enregistrer |
| GET | `/api/scenarios/comparaison?ids=` | évaluer plusieurs scénarios, le premier servant de référence |
| GET / POST | `/api/decisions` | lister, proposer une décision |
| GET / DELETE | `/api/decisions/{id}` | lire, supprimer |
| POST | `/api/decisions/{id}/statut` | changer de statut |
| GET | `/api/decisions/{id}/export?mapping=` | fichier de chargement ERP (CSV) |
| GET | `/api/decisions/{id}/mesure` | gains réalisés et conformité ERP |
| POST | `/api/reseau/diagnostic` | indicateurs par site et mutualisation |
| POST | `/api/reseau/surfaces` | emplacements et surfaces par site |
