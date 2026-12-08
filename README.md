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
  courbe de stock simulée par référence, simulateur « Et si… ? », liste complète filtrable exportable vers
  Excel, paramétrage des classes et des politiques).
- `/donnees.html` : import des extractions, éditeur de mappings, explorateur du cube.

## Prise en main (responsable supply chain)

1. **Charger l'exemple SAP** depuis l'accueil, ou importer vos fichiers depuis *Données & mappings* : koob
   reconnaît le format (SAP, Sage, Dynamics, Oracle…) à partir des en-têtes. Sinon, remplissez les modèles
   CSV koob depuis Excel.
2. **Lire le surstock** : montant immobilisé au-delà du besoin, son coût annuel, la trésorerie récupérable.
3. **Jouer avec « Et si… ? »** : taux de possession, coût d'une commande, taux de service ; enregistrer
   chaque variante comme **scénario** pour les comparer.
4. **Explorer** : matrice ABC/XYZ (clic = filtre), top 10, fiche d'une référence avec la courbe de stock
   réelle vs simulée, implantation magasin / bord de ligne.
5. **Adapter la méthode** dans *Paramètres de l'analyse* : bornes des classes, politique de chaque segment.
6. **Fiabiliser l'appro** (facultatif) : importer les réceptions de commandes d'achat dans *Données* ; koob mesure
   le délai réel et l'irrégularité de chaque fournisseur, et en tient compte dans le stock de sécurité.
7. **Agir** : exporter les paramètres cibles vers Excel, ou directement la liste des **corrections à saisir dans
   l'ERP** (délai de livraison PLIFZ, stock de sécurité EISBE, taille de lot BSTFE), imprimer la synthèse en PDF,
   présenter le diagnostic à la direction (bouton *▶ Présenter*).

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
convention de signe (quantités signées, signe selon le type, colonne sens, ou deux colonnes entrée / sortie),
le format des dates et des nombres. Mappings fournis :

| ERP | Mapping | Mouvements | Articles |
|---|---|---|---|
| SAP ECC / S/4HANA | `sap-mb51` | liste MB51 (en-têtes français) | MARA / MARC / MBEW |
| SAP ECC / S/4HANA | `sap-tables` | MSEG (MENGE + SHKZG) | MARA / MARC / MBEW (noms techniques) |
| SAP Business One | `sap-business-one` | OINM (InQty / OutQty) | OITM / OITW |
| Sage X3 | `sage-x3` | STOJOU | ITMMASTER / ITMFACILIT / ITMMVT |
| Sage 100 | `sage-100` | F_DOCLIGNE (sens selon DO_Type) | F_ARTICLE / F_ARTSTOCK / F_ARTFOURNISS |
| Dynamics 365 Business Central | `dynamics-bc` | écritures comptables article | fiche article |
| Dynamics 365 Finance & Supply Chain | `dynamics-fo` | transactions de stock (InventTrans) | produits lancés + couverture |
| Oracle E-Business Suite | `oracle-ebs` | MTL_MATERIAL_TRANSACTIONS | MTL_SYSTEM_ITEMS_B + coûts + stock |
| Tout ERP | `koob-standard` | modèle CSV `/modeles/koob-mouvements.csv` | modèle CSV `/modeles/koob-articles.csv` |

Les codes de mouvement varient selon le paramétrage de chaque entreprise : dupliquez le mapping fourni
depuis la page Données pour l'ajuster. Chaque mapping est testé sur un extrait au format de l'ERP
(`src/test/resources/erp`).

Fichiers acceptés : CSV (`;`, `,`, tabulation) ou liste SAP non convertie (`|`), UTF-8 ou Windows-1252.

## Analyse

- **ABC** sur la valeur consommée (ou quantité, nombre de sorties), bornes par défaut 80 / 95 %.
- **XYZ** sur le coefficient de variation de la demande mensuelle (ou hebdomadaire), bornes 0,5 / 1.
- **Politique cible par segment** : quantité économique (Wilson), couverture en jours ou lot pour lot,
  taux de service → stock de sécurité, emplacement magasin / bord de ligne.
- **Gains** : surstock (stock final au-delà du stock maximum cible) et son coût de possession,
  économies de possession et de passation, trésorerie libérée, stock dormant.
- **Taux de service** : consigne α (par cycle) par segment ou choisie article par article ; taux de remplissage β
  calculé (`β = 1 − σL·G(z)/Q`) ; taux globaux pondérés par la valeur consommée.
- **Service observé** : part des réappros arrivés avant épuisement du stock (stock reconstitué jour par jour) et
  disponibilité, avec la gestion actuelle de l'ERP.
- **Aléa fournisseur** : avec les réceptions de commandes d'achat, délai réel moyen et écart-type par article
  (au moins 3 livraisons) ; `SS = z·√(L·σj² + d²·σL²)` ; ponctualité, dérive par rapport au délai ERP et stock de
  sécurité imposé par l'irrégularité de chaque fournisseur.
- Formules et hypothèses détaillées dans l'application (« Comment koob calcule-t-il ces chiffres ? »).

## Pilotage par métier

Page `/pilotage.html`, une vue par métier, à partir du référentiel d'organisation (`~/.koob/organisation.json`,
conservé d'un import à l'autre, chargé depuis « Données & mappings » puis ajusté dans l'atelier) :

- **Approvisionneur** : commandes du jour (urgentes, point de commande atteint) et à venir dans l'horizon,
  regroupées par fournisseur ; commandes en cours à reporter ou annuler (stock au-delà du maximum) ; stocks dormants.
  Quantités en lots entiers arrondis au conditionnement ; lignes cochées « traitées » ; export CSV.
- **Manager appro** : tous les portefeuilles (stock, surstock, dormant, service obtenu / visé, charge d'actions),
  déséquilibres de charge, fournisseurs à recadrer.
- **Logisticien · magasinier** : bord de ligne en double bac par poste (bac = consommation entre deux tournées, en
  contenants entiers) ; si la place manque, koob resserre les tournées par pas de 30 min ou signale le poste saturé ;
  lots fournisseurs incohérents avec le conditionnement ; réglage du poste et du conditionnement en direct.
- **Goulots** : utilisation = charge / capacité, attente = encours / débit (loi de Little) ; le poste le plus chargé
  est le goulot, recommandations tambour-tampon-corde.
- **Cariste** : tournées par poste, goulot en premier, prélèvements dans l'ordre des allées, alertes de stock magasin.
- **Opérateur** : cartes kanban imprimables (deux par article).
- **Direction · contrôle de gestion** : valeur, rotation et couverture, trésorerie libérable, gain annuel,
  coût de possession par famille, stock dormant à examiner pour dépréciation.

Limite : koob ne connaît pas les commandes d'achat en cours ; l'approvisionneur les vérifie avant de commander.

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
| GET | `/api/receptions/champs` | colonnes attendues pour les réceptions de commandes d'achat |
| POST | `/api/receptions/apercu` | multipart `fichier` : en-têtes, premières lignes, colonnes reconnues |
| POST | `/api/receptions` | multipart `fichier` (+ un paramètre par champ, ex. `ARTICLE=Code produit`, sinon reconnaissance automatique) |
| GET | `/api/organisation` | référentiel : affectations des articles et postes de travail |
| POST | `/api/organisation/affectations` · `/postes` | multipart `fichier` : remplace les affectations ou les postes |
| PUT | `/api/organisation/poste` · `/affectation` | ajuste un poste ou l'affectation d'un article |
| POST | `/api/pilotage/appro?horizon=10` | corps : paramètres d'analyse ; suggestions de commande et portefeuilles |
| POST | `/api/pilotage/atelier` | corps : paramètres d'analyse ; bord de ligne, tournées, goulots |
