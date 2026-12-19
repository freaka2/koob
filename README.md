# koob

Aide à la définition des politiques de gestion des stocks (taille de lot, fréquence d'approvisionnement,
stockage magasin / bord de ligne) à partir d'une analyse ABC/XYZ, pour les responsables supply chain
de l'industrie. koob alimente aussi les processus décisionnels de l'entreprise (revue du paramétrage MRP,
S&OP, budget / BFR, obsolescence, achats) et le schéma directeur logistique et industriel (SDLI). Les extractions brutes des ERP (SAP, Sage…) sont chargées dans un entrepôt DuckDB local
interrogé comme un cube OLAP.

## Lancer

**Le plus simple : l'application de bureau**, avec son propre Java, sans rien d'autre à installer. Dans la dernière
[Release](https://github.com/freaka2/koob/releases/latest), télécharger le fichier de son système :

- **Windows** : `koob-windows-x64.zip`. Décompresser, puis double-cliquer sur `koob.exe` dans le dossier `koob`.
  Pas besoin de droits d'administrateur.
- **macOS** (Apple Silicon) : `koob-macos-arm64.dmg`. Glisser koob dans Applications. L'application n'est pas
  signée : au premier lancement, autoriser son ouverture dans Réglages Système › Confidentialité et sécurité ›
  « Ouvrir quand même ».
- **Linux** : `koob-linux-x64.deb` (Ubuntu 24.04 et plus récent, Debian 13) ou `koob-linux-x64.tar.gz`
  (décompresser, puis lancer `koob/bin/koob`).

Une petite fenêtre « koob est lancé » s'ouvre, puis le navigateur affiche koob. Fermer la fenêtre arrête koob.
Relancer koob quand il tourne déjà rouvre simplement le navigateur. Le journal est dans `~/.koob/koob.log`.
Pour être prévenu des nouvelles versions, cochez « Prévenir des nouvelles versions » dans le menu des profils :
koob demande alors à GitHub, au plus une fois par jour, le numéro de la dernière version (aucune de vos données
n'est envoyée) et affiche un bandeau avec le lien de téléchargement. Rien n'est demandé tant que la case n'est pas
cochée.
Pour construire ces applications soi-même : `installateur/construire.sh` (sur le système visé). L'icône (des cartons en cube sur une palette, la couche du dessus soulevée comme une coupe du cube OLAP) est dessinée par `installateur/icone/generer.py`, qui en tire aussi les formats de chaque système et l'icône des pages.

**Avec Java 21 déjà installé** : télécharger `koob.jar` depuis la même Release, puis dans un terminal, dans le
dossier du fichier :

```
java -jar koob.jar
```

**Depuis le dépôt cloné** (Java 21 nécessaire) : le Maven Wrapper télécharge lui-même la bonne version de Maven au premier lancement.

```
./mvnw spring-boot:run        # macOS, Linux
mvnw.cmd spring-boot:run      # Windows
```

Puis ouvrir http://127.0.0.1:8080 et cliquer sur « Charger l'exemple SAP », ou sur « Visite guidée (2 min) » pour
une démonstration pas à pas : surstock, matrice ABC/XYZ, fiche d'une référence, « Et si… ? », export vers l'ERP.
Le lien http://127.0.0.1:8080/?visite lance directement la visite (pratique à envoyer avant un rendez-vous).
Chaque profil (direction, supply chain, approvisionneur, logistique, schéma directeur, données, consultant) a aussi
sa visite, qui enchaîne ses écrans : bouton « ▶ Visite guidée » de son bandeau de parcours, ou lien
`/?visite=<profil>` (par exemple `/?visite=direction`).
Les données sont stockées dans `~/.koob/koob.duckdb` (propriété `koob.duckdb.url`), les mappings, scénarios,
décisions, notes, actions, auto-évaluations et fiches A3 dans `~/.koob/mappings`, `~/.koob/scenarios`,
`~/.koob/decisions`, `~/.koob/notes`, `~/.koob/actions`, `~/.koob/maturite` et `~/.koob/a3` (un fichier JSON par
objet) ;
rien ne quitte le poste.

- `/` : tableau de bord (surstock, gains, paramètres actuels → cibles, top 10, matrice ABC/XYZ, Pareto,
  courbe de stock simulée par référence, simulateur « Et si… ? », liste complète filtrable exportable vers
  Excel, paramétrage des classes et des politiques). La fiche d'une référence garde ses **notes** : la décision
  prise et sa raison (« stock gonflé volontairement : arrêt fournisseur en août »), une date à laquelle la revoir,
  pour ce site ou tous ; le cube les signale (✎) à côté du code article, texte en infobulle.
- `/commandes.html` : proposition de commandes du jour (position = stock + commandes ouvertes sous le point de
  commande, quantités au minimum, au multiple et à la palette, corrections à la main, export au format du mapping ERP).
- `/prevision.html` : prévision de la consommation mensuelle (moyenne mobile, lissage, saisonnalité) rejouée sur le
  passé, et comparée à la simple moyenne pour savoir si elle vaut mieux.
- `/fournisseurs.html` : fiabilité fournisseurs (délai réel des réceptions face au délai ERP, ponctualité,
  stock de sécurité dû aux écarts, article par article ; export des délais à corriger au format du mapping ERP).
- `/decisions.html` : journal des décisions (proposition, validation, application, export ERP, mesure des
  gains réalisés), scénarios de réglages comparés et **arbitrage taux de service / stock** (courbe par classe ABC du
  stock de sécurité qu'exige chaque taux, coût d'un point de service, taux cible à essayer sur le tableau de bord).
- `/revue.html` : **revue mensuelle des stocks**, trois pages A4 à imprimer ou enregistrer en PDF (indicateurs et
  écart à l'import précédent, ce qu'il faut retenir, changements de classe, dérives et nouveaux dormants, commandes
  urgentes, surstocks, fournisseurs à recadrer, notes à revoir, décisions en cours) ; site, auteur et commentaire
  se saisissent sur la page et restent dans le navigateur.
- `/rituels.html` : **rituels** nourris par les données, à imprimer ou à projeter. **Point quotidien** (15 minutes,
  une page A4 : ordre du jour minuté, indicateurs sécurité, qualité, coût, délai, plan ; ruptures menacées, réceptions
  à relancer, actions en retard ou dues d'ici demain) et **revue hebdomadaire** appro et planning (45 minutes, deux
  pages : indicateurs et tendance, commandes par fournisseur, fournisseurs à recadrer, commandes à rééchelonner,
  dérives, décisions, plan d'actions, escalade vers la revue mensuelle). Les actions décidées se saisissent sur la
  page ; l'équipe, l'animateur et les indicateurs saisis à la main restent dans le navigateur. Le **kit Excel**
  (calendrier et ordres du jour des rituels, grilles du point quotidien et des indicateurs hebdomadaires préremplies,
  plan d'actions, fiches A3, escalades) et la **présentation PowerPoint** de la revue hebdomadaire se téléchargent
  depuis la page ; ils sont produits dans le navigateur, modifiables dans Excel et PowerPoint.
- `/actions.html` : **plan d'actions** partagé par les rituels (quoi, qui, pour quand, réunion d'origine, article
  concerné) : actions ouvertes, en retard, à échéance dans la semaine, échéances tenues sur 30 jours, charge par
  responsable. La revue mensuelle en reprend les retards. L'exemple pose quelques actions de démonstration.
- `/a3.html` : **résolution de problème A3**, sur une feuille A4 paysage : contexte, situation chiffrée, objectif,
  « 5 pourquoi » jusqu'à la cause racine, contre-mesures, vérification, standardisation. Les contre-mesures sont des
  actions du plan, suivies dans les rituels ; la phase PDCA se déduit de leur avancement et du verdict. Ouverte depuis
  la fiche d'un article (« Résoudre un problème (A3) »), la feuille reprend ses chiffres. L'exemple pose une fiche en
  cours.
- `/suivi.html` : **suivi d'accompagnement**, pour le suivi mensuel à distance vendu dans la proposition : référence de
  départ et cibles (valeur du stock, surstock, dormant, service), avancement de chaque objectif face à la trajectoire
  attendue, mesuré à chaque import du client, et compte rendu de la revue du mois (faits marquants préremplis depuis
  koob, lecture du consultant, priorités, prochaine revue) sur une page A4 ou en présentation PowerPoint. L'exemple
  pose un accompagnement commencé trois mois avant les données.
- `/prospects.html` : **prospects** du consultant, du premier contact à la signature : étape de chaque entreprise,
  prochaine action et relance, montant en jeu et pondéré par l'étape, taux de transformation ; préremplissage depuis
  l'estimation, le pré-diagnostic et la proposition en cours ; export Excel. Gardés dans le navigateur.
- `/demo.html` : **compte rendu de démonstration** : chiffres vus sur les données, réactions, priorités, questions et
  suite convenue deviennent l'e-mail de suite (copié ou ouvert dans la messagerie) ; le prospect passe à
  « démonstration faite » avec sa relance datée.
- `/portefeuille.html` : **portefeuille clients** du consultant : une fiche par accompagnement (ajoutée depuis le suivi,
  ou reçue en JSON d'un client qui tient koob sur son poste), revues à tenir, renouvellements à préparer, données à
  redemander, objectifs en retard, revenu mensuel récurrent ; export Excel. Les fiches restent dans le navigateur et ne
  contiennent aucune donnée article.
- `/cas-client.html` : **cas client anonymisé**, le résultat d'un accompagnement sur une page à montrer au prochain
  prospect : secteur et taille à la place du nom, montants arrondis (ou retirés), écarts avant / après, ce qui a été
  fait, témoignage ; les textes sont relus contre une liste de noms à ne jamais citer. Impression A4, diapositive
  PowerPoint ou texte à copier.
- `/gemba.html` : **gemba walk**, la tournée terrain préparée par les données : articles en surstock, dormants, en
  rupture, mal placés et contrôles de classe A, sur un site, dans l'ordre des magasins. Sur place (téléphone ou feuille
  imprimée), stock constaté et observations ; écarts chiffrés, exactitude des stocks, et chaque constat devient une
  action du plan en un clic. Export Excel.
- `/audit-5s.html` : **audit 5S du bord de ligne**, mené pendant le gemba walk : vingt critères notés de 0 à 4 par
  zone, constat et photo ; score par pilier et niveau, avant/après entre le premier et le dernier audit d'une zone,
  critères faibles ajoutés au plan d'actions. Gardé dans le navigateur.
- `/estimation.html` : **estimation express**, sans extraction : cinq chiffres connus du dirigeant (chiffre d'affaires,
  stock, références, délai fournisseur, taux de service) donnent un ordre de grandeur de la trésorerie récupérable,
  avec des ratios prudents affichés, et un texte d'accroche à copier dans un e-mail.
- `/maturite.html` : **auto-évaluation de maturité** (vingt affirmations notées de 0 à 4 sur cinq axes : données,
  pilotage, approvisionnement, rituels, terrain) : score par axe et global, niveau, radar, priorités avec l'écran de
  koob et l'accompagnement qui y répondent, évolution depuis l'évaluation précédente de la même entreprise.
  **À distance** : koob génère un questionnaire en un fichier HTML à joindre à un e-mail ; le répondant l'ouvre sans
  connexion, voit son résultat et renvoie un code de réponses, que l'on colle dans koob (le code seul ou l'e-mail
  entier). Rien ne transite par un serveur.
- `/prediagnostic.html` : **pré-diagnostic** d'une page A4 à laisser au dirigeant avant la démonstration : chiffres
  clés, constats tirés des données, matrice ABC/XYZ, maturité déclarée et ordre du jour de l'heure de démonstration.
- `/proposition.html` : **proposition d'accompagnement** de deux pages A4 : constats, modules retenus (préchoisis
  d'après les priorités de l'auto-évaluation), prestations chiffrées en jours et forfaits, **retour sur
  investissement** (mois de retour, gain net et multiple à l'horizon, couverture par la trésorerie, courbe des gains
  et coûts cumulés) avec un taux de réalisation et un délai de démarrage réglables, et un bon pour accord.
- `/lettre-mission.html` : **lettre de mission** tirée de la proposition acceptée : parties, prestations, durée et date
  de fin, honoraires HT/TVA/TTC, échéancier (acompte, solde des journées, mensualités du suivi), clauses modifiables
  (engagements, données et confidentialité, résiliation). Un modèle à adapter, gardé dans le navigateur.
- `/reseau.html` : diagnostic multi-sites, mutualisation des stocks, emplacements et surfaces, scénarios de
  schéma directeur (volumes projetés, sites regroupés, coûts, retour sur investissement).
- `/donnees.html` : import des extractions, éditeur de mappings, exploration des mouvements :
  - questions toutes prêtes, axes cliqués dans l'ordre, désignations, sous-totaux, export ;
  - clic sur une ligne pour voir les mouvements qui la composent ;
  - filtres « ne garder que » / « exclure » posés depuis le tableau ;
  - axes issus de l'analyse : classe ABC, classe XYZ, segment, situation du stock ;
  - tableau croisé (un axe en colonnes), graphique, comparaison avec la période précédente ou l'année d'avant ;
  - questions enregistrées et lien qui rouvre la même vue ;
  - question posée en français (« consommation par famille et par mois en 2025 »), comprise sur place, sans
    service extérieur, par des règles simples ;
  - console SQL en lecture seule pour les utilisateurs avancés : une requête SELECT sur `articles`, `mouvements`,
    `receptions` et `commandes_ouvertes`, 1 000 lignes et 15 secondes au plus ; fonctions de fichier, réglages et
    tables internes refusés.
- `/methode.html` : note de méthode (formules, hypothèses, valeurs par défaut, limites connues), servie depuis
  [`docs/methodologie.md`](docs/methodologie.md).

## Vérifier avant de livrer

La CI (GitHub Actions, gratuite pour ce dépôt public) joue les mêmes vérifications à chaque PR :

```
./mvnw -B verify                             # compilation sans avertissement, tests Java, seuils de couverture
node --test 'src/test/js/*.test.mjs'         # pseudonymisation, classeurs et présentations dans le navigateur
node --test 'src/test/e2e/*.test.mjs'        # chaque page dans Chromium (Playwright), sur l'exemple fourni
```

- **Compilation stricte** : tout avertissement du compilateur Java fait échouer la construction.
- **Couverture** (JaCoCo, rapport dans `target/site/jacoco/index.html`) : au moins 80 % des lignes et 70 % des
  branches, 90 % des lignes du domaine (`com.koob.domaine.service`). Relever les seuils quand la couverture monte.
- **Pages** : une page échoue si elle lève une erreur JavaScript, écrit une erreur en console ou reçoit une
  erreur serveur.
- **Image Docker** : construite, démarrée en version hébergée, parcourue (espace de démonstration, exemple), puis
  analysée par Trivy (vulnérabilités critiques ou élevées ayant un correctif).
- **CodeQL** : analyse de sécurité du code Java et JavaScript (onglet « Security » du dépôt).
- **Tests de mutation** (PIT, chaque lundi, ou à la main depuis l'onglet Actions) : PIT introduit des erreurs dans
  le code du domaine et vérifie que les tests les détectent ; au moins 60 % des mutants doivent l'être (65 % en
  décembre 2026). En local : `./mvnw -B test-compile org.pitest:pitest-maven:mutationCoverage`, rapport dans
  `target/pit-reports/index.html`.
- **Publication** : publier une Release sur github.com (*Releases › Draft a new release*, nouvelle étiquette
  `v0.1.0` dans *Choose a tag*, *Publish release*), ou pousser une étiquette (`git tag v0.1.0 && git push origin
  v0.1.0`) : le JAR est construit, testé et joint à la Release, prêt à télécharger.
- **Dependabot** : mises à jour hebdomadaires des dépendances Maven, de l'image et des actions.

### Tenue sur gros volumes

`node src/test/perf/volumes.mjs` (après `./mvnw -B package -DskipTests`) génère une extraction SAP réaliste
(1 million de mouvements sur deux ans, 10 000 références sur deux divisions, soit 15 874 articles-sites, et
60 000 réceptions), la charge dans une instance neuve limitée à 2 Go de mémoire (`-Xmx2g`), puis chronomètre chaque
écran. `KOOB_MOUVEMENTS`, `KOOB_ARTICLES`, `KOOB_XMX` changent la taille du jeu ou la mémoire, `KOOB_JFR` enregistre
un profil Java Flight Recorder. Mesures sur 4 cœurs, avant et après les corrections de décembre 2026 :

| Étape | Avant | Après |
|---|---:|---:|
| Import articles + mouvements (analyse et note de qualité comprises) | 29 s | 8,4 s |
| Import des réceptions | 7,5 s | 5,4 s |
| Analyse avec d'autres paramètres (« Et si… ? ») | 6,2 s | 2,0 s |
| Proposition de commandes, fiabilité fournisseurs, arbitrage, réseau | 5,7 à 6,6 s chacun | 0,1 à 0,2 s |
| Prévision | 6,3 s | 0,3 s |
| Cube par article, site et classe ABC | 6,0 s | 1,4 s |
| Page tableau de bord / pilotage manager / revue mensuelle | 9,4 / 11,3 / 10,3 s | 2,9 / 1,1 / 1,7 s |
| Mémoire résidente maximale de la JVM | 1,9 Go | 1,7 Go |

Ce qui ralentissait, et ce qui a changé :

- **Chaque écran refaisait l'analyse complète.** Le dernier calcul est gardé tant que les données et les paramètres
  ne changent pas : l'entrepôt porte une version, tirée au hasard à l'ouverture et à chaque écriture, propre à
  chaque espace hébergé (un espace ne réutilise jamais le calcul d'un autre). Les mouvements lus sont gardés de même
  tant que l'entrepôt ne change pas : un « Et si… ? » ne relit plus la base. Les deux sont tenus par référence
  souple, que la JVM peut libérer si la mémoire manque.
- **Le calendrier était refait article par article.** Jours ouvrés et mailles (semaines, mois) de la période sont
  calculés une fois par analyse ; la consommation de chaque jour est un tableau, et le stock jour par jour se lit en
  parcourant les flux plutôt qu'en cherchant chaque jour. Résultats identiques au chiffre près.
- **Les articles s'inséraient ligne à ligne** (lot JDBC, que DuckDB exécute ligne par ligne) : ils passent
  désormais, comme les mouvements, par l'appender colonnaire de DuckDB.
- Au passage, le total du classement ABC est sommé dans l'ordre du classement : le dernier chiffre des parts
  cumulées variait d'une exécution à l'autre.

## Version hébergée

Pour donner une adresse à quelqu'un qui veut essayer koob avec ses propres extractions : profil `heberge`
(`SPRING_PROFILES_ACTIVE=heberge`, déjà positionné dans l'image Docker).

- **Codes d'accès** à la place des comptes : créés dans `/admin.html` (durée, nombre d'espaces, taille d'envoi)
  et transmis à la main.
- **Un espace chiffré par visiteur** (AES-256-GCM), avec une clé montrée une seule fois et jamais conservée par
  le serveur. Démonstration libre de 24 h sur l'exemple, sans envoi de fichiers.
- Purge automatique, limitation de débit, en-têtes de sécurité, exports CSV protégés contre l'injection de formules.

Installation (Docker Compose + HTTPS automatique), hébergeurs, variables et limites :
[`docs/deploiement.md`](docs/deploiement.md). Page de confidentialité à compléter : `/confidentialite.html`.
Liste de tout ce qu'il faut faire pour ouvrir au public (domaine, adresses, serveur, obligations légales, sauvegardes)
et pour héberger le code sur sa propre forge : [`docs/mise-en-ligne.md`](docs/mise-en-ligne.md).

## Prise en main (responsable supply chain)

1. **Charger l'exemple SAP** depuis l'accueil, ou importer vos fichiers depuis *Données & mappings* : koob
   reconnaît le format (SAP, Sage, Dynamics, Oracle…) à partir des en-têtes. Sans extraction de l'ERP, remplissez
   le **modèle Excel** de la page *Importer* (articles et consommations mensuelles) et déposez-le tel quel.
2. **Lire le surstock** : montant immobilisé au-delà du besoin, son coût annuel, la trésorerie récupérable.
3. **Jouer avec « Et si… ? »** : taux de possession, coût d'une commande, taux de service ; enregistrer
   chaque variante comme **scénario** pour les comparer.
4. **Explorer** : matrice ABC/XYZ (clic = filtre), top 10, fiche d'une référence avec la courbe de stock
   réelle vs simulée, implantation magasin / bord de ligne.
5. **Adapter la méthode** dans *Paramètres de l'analyse* : bornes des classes, politique de chaque segment.
6. **Fiabiliser l'appro** (facultatif) : importer les réceptions de commandes d'achat dans *Données* ; koob mesure
   le délai réel et l'irrégularité de chaque fournisseur, et en tient compte dans le stock de sécurité.
7. **Rééchelonner les commandes en cours** (facultatif) : importer les commandes d'achat ouvertes dans *Données* ;
   l'assistant (`/echelonnement.html`) propose, échéance par échéance, de décaler, avancer, réduire ou annuler,
   avec la courbe de stock avant / après, des ajustements à la main et un export CSV.
8. **Agir** : exporter les paramètres cibles vers Excel, ou directement la liste des **corrections à saisir dans
   l'ERP** (délai de livraison PLIFZ, stock de sécurité EISBE, taille de lot BSTFE), imprimer la synthèse en PDF,
   présenter le diagnostic à la direction (bouton *▶ Présenter*).
9. **Remettre le rapport de diagnostic** (`/rapport.html`, bouton *Rapport de diagnostic*) : huit pages A4 à
   enregistrer en PDF et à laisser au client (synthèse et messages clés, fiabilité des données, matrice ABC/XYZ,
   références prioritaires avec les paramètres à saisir, stock dormant et fournisseurs, plan d'actions, méthode).
   Le nom du client, l'auteur et les notes se modifient directement dans la page.

10. **Installer les rituels** (`/rituels.html`) : le point quotidien et la revue hebdomadaire se tiennent sur les
   chiffres du jour, et chaque action décidée rejoint le plan d'actions (`/actions.html`), suivi jusqu'à sa clôture.
   Le kit Excel et la présentation PowerPoint se laissent au client pour tenir les rituels sans koob ouvert.
   Le **gemba walk** (`/gemba.html`) emmène l'équipe voir sur le terrain les articles que les données signalent.
11. **Coacher la résolution de problèmes** (`/a3.html`) : une feuille A3 par problème qui revient, des « 5 pourquoi »
   à la solution généralisée, contre-mesures suivies au plan d'actions.
12. **Suivre l'accompagnement** (`/suivi.html`) : chaque mois, l'import du client fait avancer la trajectoire face aux
   objectifs, et le compte rendu de la revue se remet au dirigeant.
13. **Tenir le portefeuille** (`/portefeuille.html`) : tous les clients accompagnés sur un tableau, du plus urgent au
   moins urgent.
14. **Montrer un cas client** (`/cas-client.html`) : l'avant / après d'un client, anonymisé, pour convaincre le suivant.

Les **prospects** (`/prospects.html`) gardent la trace de chaque entreprise approchée jusqu'à la signature. Pour décrocher un rendez-vous : l'**estimation express** (`/estimation.html`) chiffre un ordre de grandeur avant
même d'avoir des données. Pour le préparer : faire remplir l'**auto-évaluation de maturité** (`/maturite.html`) par le dirigeant,
sur place ou à distance (bouton *Questionnaire à distance*, puis *Importer des réponses* au retour), importer ses
extractions, puis lui laisser le **pré-diagnostic** (`/prediagnostic.html`) qui met côte à côte ce que
disent ses données et ce qu'il a déclaré. Le jour même, le **compte rendu de démonstration** (`/demo.html`) part par e-mail. Après la démonstration, la **proposition** (`/proposition.html`) chiffre
l'accompagnement et son retour sur investissement ; une fois acceptée, elle devient la **lettre de mission**
(`/lettre-mission.html`) à signer. Six mois plus tard, une nouvelle évaluation montre le chemin parcouru.

L'exemple existe dans quatre **secteurs** : mécanique de précision (par défaut), agroalimentaire, négoce de matériel
électrique et de chauffage, bâtiment. Choisir le secteur dans le menu des profils (« Exemple : ») ou sur la page
*Données*, puis remettre la démo à zéro : désignations, familles, fournisseurs, postes de travail, actions et
auto-évaluations d'exemple prennent le vocabulaire du secteur (le négoce vend au lieu de consommer en production). Les
quantités, les dates et les prix ne changent pas, donc les chiffres de la démonstration non plus
(`POST /api/imports/exemple?secteur=agroalimentaire`).

Entre deux démonstrations, **↺ Remettre la démo à zéro** (bandeau « Par où commencer ? », menu des profils ou page
*Données*) recharge l'exemple et efface scénarios, décisions, notes, plan d'actions, fiches A3, auto-évaluations et réglages du navigateur ; les
mappings sont gardés.

## Architecture hexagonale

| Couche | Package | Rôle |
|---|---|---|
| domaine | `com.koob.domaine` | modèle (`modele`), ports entrants / sortants (`port`), services métier (`service`). Ne dépend que du JDK. |
| api | `com.koob.api` | adaptateurs entrants REST (`rest`) et filtres web d'accès et de sécurité (`web`) ; n'utilise que les ports entrants. |
| infra | `com.koob.infra` | adaptateurs sortants : lecture des fichiers (`extraction`), dépôt des mappings (`mapping`), scénarios et décisions en JSON (`json`, chiffrement compris), entrepôt DuckDB (`duckdb`), espaces chiffrés de la version hébergée (`hebergement`), assemblage Spring (`config`). |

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
| Sans ERP (Excel) | `koob-standard` | feuille *Consommations* du modèle Excel (mois en colonnes) | feuille *Articles* du modèle Excel |

Les codes de mouvement varient selon le paramétrage de chaque entreprise : dupliquez le mapping fourni
depuis la page Données pour l'ajuster. Chaque mapping est testé sur un extrait au format de l'ERP
(`src/test/resources/erp`).

Fichiers acceptés : CSV (`;`, `,`, tabulation) ou liste SAP non convertie (`|`), UTF-8 ou Windows-1252, et
classeurs Excel `.xlsx`. Un classeur est lu dans le navigateur (`classeur.js`, sans dépendance) et part en CSV :
la feuille qui porte le nom du fichier attendu (Articles, Mouvements…), sinon la première. Le modèle Excel
(page *Importer*) a une feuille *Consommations* mensuelle convertie en mouvements : voir la
[note de méthode](docs/methodologie.md#modèle-excel--consommations-mensuelles).

### Note de qualité des données

Après chaque import, la page **Qualité** (`/qualite.html`) note les données chargées : la part des articles sans
anomalie qui fausse leurs chiffres, et un verdict (fiables, à vérifier, insuffisantes), rappelé en tête du tableau
de bord. Chaque anomalie dit ce qu'elle fausse dans l'analyse, ce qu'il faut corriger dans l'ERP, et liste les
articles concernés, les plus gros stocks d'abord ; l'export CSV donne la liste complète à corriger.

| Gravité | Contrôles |
|---|---|
| Critique | prix à zéro, stock final négatif ; aucun mouvement, aucune consommation ni vente |
| Importante | mouvements incohérents avec le stock final (stock reconstitué sous zéro), stock final absent, délai absent, délai nul ou de plus d'un an ; historique de moins de six mois, aucune réception |
| Information | stock sans aucun mouvement, stock de sécurité et taille de lot absents, famille absente, désignation ou unité absente ; historique de moins d'un an |

## Analyse

- **ABC** sur la valeur consommée (ou quantité, nombre de sorties), bornes par défaut 80 / 95 %.
- **XYZ** sur le coefficient de variation de la demande mensuelle (ou hebdomadaire), bornes 0,5 / 1 ; ou, au choix,
  sur des **tranches de prix unitaire** (reflet de la taille, du poids ou de la criticité des pièces), par exemple
  croisées avec l'ABC du nombre de mouvements. Toutes les bornes se règlent au curseur dans les paramètres.
- **Politique cible par segment** : quantité économique (Wilson), couverture en jours ou lot pour lot,
  taux de service → stock de sécurité, emplacement magasin / bord de ligne.
- **Contraintes fournisseur** : si l'extraction des articles donne le minimum de commande (MOQ, SAP `BSTMI`) et le
  multiple de commande (valeur d'arrondi, SAP `BSTRF`), la taille de lot cible les respecte, tout comme les quantités
  réduites du rééchelonnement des commandes ouvertes.
- **Simulation** : la politique cible est rejouée jour par jour sur la consommation réelle ; le stock moyen cible
  est le stock simulé (et non la formule SS + lot / 2), avec le taux de service obtenu (part de la consommation
  servie) et les jours de rupture. Les demandes intermittentes ou erratiques (ADI > 1,32 ou CV > 1) sont signalées,
  et leur stock de sécurité couvre au moins le quantile α de la demande réellement observée sur un délai (fenêtres
  glissantes de la période, option activée par défaut).
- **Gains** : surstock (stock final au-delà du stock maximum cible) et son coût de possession,
  économies de possession et de passation, trésorerie libérée, stock dormant.
- **Taux de service** : consigne α (par cycle) par segment ou choisie article par article ; taux de remplissage β
  calculé (`β = 1 − σL·G(z)/Q`) ; taux globaux pondérés par la valeur consommée.
- **Service observé** : part des réappros arrivés avant épuisement du stock (stock reconstitué jour par jour) et
  disponibilité, avec la gestion actuelle de l'ERP.
- **Aléa fournisseur** : avec les réceptions de commandes d'achat, délai réel moyen et écart-type par article
  (au moins 3 livraisons) ; `SS = z·√(L·σj² + d²·σL²)` ; ponctualité, dérive par rapport au délai ERP et stock de
  sécurité imposé par l'irrégularité de chaque fournisseur.
- **Jours ouvrés** : lundi à vendredi, moins les jours fériés nationaux (France par défaut ; Belgique, Luxembourg,
  Allemagne, Espagne, Italie, Royaume-Uni) et les fermetures de l'entreprise saisies dans les paramètres (congés,
  ponts, inventaire). Ils comptent la demande par jour ouvré, la disponibilité du stock et datent les projections.
- Formules et hypothèses détaillées dans l'application (« Comment koob calcule-t-il ces chiffres ? »).
- **Vérifiabilité** : détail du calcul de chaque article (formule et application numérique) et export CSV pour
  Excel avec toutes les grandeurs intermédiaires. Formules et limites : [`docs/methodologie.md`](docs/methodologie.md).
- **Petits écrans** (`petit-ecran.css`, chargé en dernier par chaque page) : sur téléphone ou tablette en portrait,
  en-tête compact, menu en bande qui défile, grilles sur une colonne, tableaux larges qui défilent dans leur carte.
- **Version anglaise (bêta)** : lien « 🌐 English » dans le menu du profil. `i18n.js` traduit les écrans à la volée
  à partir du dictionnaire `i18n/en.json` (libellés, messages d'erreur du serveur, nombres et dates au format
  anglais) ; la note de méthode a sa version anglaise (`docs/methodologie.en.md`, mêmes ancres) ; les données du
  client restent telles quelles. Pour ajouter un libellé : la clé est le texte français, chiffres remplacés par `{#}`.
- **Pastilles « ? »** à côté des indicateurs (surstock, gain annuel, trésorerie, dormant, α, β, matrice, stock de
  sécurité, couverture…) : la définition en une phrase et un lien vers la section de la note de méthode
  (`aide.js`, glossaire unique pour toutes les pages).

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
  coût de possession par famille, stock dormant à examiner pour dépréciation. **Évolution d'un import à l'autre** :
  chaque import photographie la valeur du stock, le surstock, le dormant, le service obtenu et la note de qualité
  (réglages par défaut, pour rester comparables) ; réimporter la même extraction met son point à jour
  (`~/.koob/historique`). **Ce qui a changé, article par article** entre deux imports au choix : matrices de
  transition ABC et XYZ, articles qui changent de classe, dérives de consommation (± 30 %), nouveaux dormants,
  dormants qui repartent, références apparues ou disparues.

**Échelonnement des commandes ouvertes** (`/echelonnement.html`) : avec l'extraction des commandes d'achat non
soldées (SAP ME2M / ME2N, EKPO / EKET), chaque échéance est replacée au jour où le stock projeté atteindrait la
sécurité sans elle, et réduite à ce que le stock maximum cible peut absorber ; sans besoin sur l'horizon, elle est
annulée. Zone figée, tolérance, horizon, réduction et annulation sont réglables (note de méthode, §7).

Les suggestions de commande du pilotage raisonnent sur la position de stock (stock physique + commandes ouvertes
chargées) : ce qui est déjà en route n'est pas recommandé une seconde fois.

**Proposition de commandes** (`/commandes.html`) : les références passées sous leur point de commande, avec la
quantité à commander en lots cibles entiers, remontée au minimum de commande, arrondie au multiple, complétée à la
palette si l'ajout reste sous une tolérance (10 % par défaut) ; horizon d'anticipation pour grouper les envois d'un
fournisseur ; quantités corrigibles ligne par ligne ; export CSV avec les noms de colonnes, le séparateur décimal et le
format de date du mapping ERP choisi (note de méthode, §7).

**Fiabilité fournisseurs** (`/fournisseurs.html`) : avec les réceptions de commandes d'achat, le délai réel moyen
et son écart-type, par fournisseur et par article, face au délai de l'ERP ; le stock de sécurité qu'impose l'écart
(délai réel et irrégularité, au taux de service visé) ; dès trois livraisons et deux jours d'écart, le délai réel
arrondi est proposé pour l'ERP et s'exporte au format du mapping. L'analyse utilise déjà ce délai réel quand
l'option « aléa fournisseur » est active (note de méthode, §7).

## API

| Méthode | Chemin | Description |
|---|---|---|
| POST | `/api/imports` | multipart `mapping` + `articles` + `mouvements` ; remplace le jeu de données |
| POST | `/api/imports/exemple` | charge le jeu SAP d'exemple fourni ; `?secteur=` agroalimentaire, negoce ou btp pour son vocabulaire (mecanique par défaut) |
| POST | `/api/imports/exemple/reinitialiser` | remet la démonstration à zéro : supprime scénarios, décisions, notes et historique, recharge l'exemple (même paramètre `secteur`) |
| GET | `/api/etat` | nombre d'articles, de mouvements, période couverte |
| GET | `/api/notes?code=&site=` | notes sur les articles (toutes, ou celles d'un article, notes « tous sites » comprises) |
| POST | `/api/notes` | corps `{code, site, texte, aRevoir}` : ajoute une note (site vide : tous les sites) |
| PUT / DELETE | `/api/notes/{id}` | modifie le texte et la date à revoir, ou supprime la note |
| GET | `/api/historique` | indicateurs clés de chaque extraction importée, du plus ancien au plus récent |
| GET | `/api/historique/evolution?avant=&apres=` | ce qui a changé article par article entre deux imports (par défaut les deux derniers) |
| DELETE | `/api/historique` | vide l'historique des imports |
| GET / DELETE | `/api/suivi` | suivi d'accompagnement (engagement, objectifs, trajectoire, comptes rendus) / fin de l'accompagnement |
| PUT | `/api/suivi/engagement` | corps `{client, consultant, debut, dureeMois, reference, cibles}` : pose ou modifie l'engagement |
| PUT / DELETE | `/api/suivi/comptes-rendus/{aaaa-mm}` | corps `{faits, commentaire, recommandations, prochaineRevue}` : compte rendu du mois |
| GET | `/api/version` | version installée (application de bureau) et adresse du code source (`KOOB_CODE_SOURCE`), sans rien demander à l'extérieur ; ouverte sans clé en version hébergée |
| POST | `/api/version/verifier` | compare à la dernière version publiée sur la forge (`KOOB_VERSION_SOURCE`, GitHub par défaut ; sur demande de l'utilisateur) |
| GET | `/.well-known/security.txt` | où signaler une faille (RFC 9116), si `KOOB_SECURITE` est renseigné ; 404 sinon |
| GET | `/api/qualite` | note de qualité des données chargées : score, verdict, anomalies et articles concernés |
| GET | `/api/qualite/export` | toutes les anomalies article par article, en CSV (Excel) |
| GET | `/api/cube` | `dimensions` (FAMILLE, ARTICLE, SITE, MAGASIN, TYPE_MOUVEMENT, ANNEE, MOIS), `types`, `du`, `au`, `sousTotaux` ; la réponse donne aussi `libellesArticles` (code → désignation) quand l'axe article est demandé |
| POST | `/api/cube` | même interrogation en JSON, avec `filtres` et `exclusions` (valeurs par axe) et `parametres` de l'analyse pour les axes `CLASSE_ABC`, `CLASSE_XYZ`, `SEGMENT`, `ETAT_STOCK` |
| POST | `/api/cube/mouvements?debut=&limite=` | mouvements qui composent une case (mêmes critères), du plus récent au plus ancien, par pages de 500 au plus |
| POST | `/api/sql` | `{"sql": "SELECT …"}` : une requête de lecture sur les tables publiées ; réponse `colonnes`, `lignes`, `tronque`, `dureeMs` |
| GET | `/api/modele-interne` | champs cibles du modèle interne |
| GET / PUT / DELETE | `/api/mappings[/{id}]` | lister, lire, enregistrer, supprimer un mapping (les prédéfinis sont protégés) |
| POST | `/api/mappings/apercu` | multipart `nature` + `fichier` : en-têtes, premières lignes, mapping proposé |
| GET | `/api/analyse/parametres` | paramètres d'analyse par défaut |
| GET / POST | `/api/analyse` | analyse ABC/XYZ complète (POST : avec des paramètres personnalisés) |
| POST | `/api/analyse/courbe?code=&site=` | stock réel et stock simulé avec la politique cible |
| GET | `/api/receptions/champs` | colonnes attendues pour les réceptions de commandes d'achat |
| POST | `/api/receptions/apercu` | multipart `fichier` : en-têtes, premières lignes, colonnes reconnues |
| POST | `/api/receptions` | multipart `fichier` (+ un paramètre par champ, ex. `ARTICLE=Code produit`, sinon reconnaissance automatique) |
| GET | `/api/commandes-ouvertes/champs` | colonnes attendues pour les commandes d'achat ouvertes |
| POST | `/api/commandes-ouvertes/apercu` | multipart `fichier` : en-têtes, premières lignes, colonnes reconnues |
| POST | `/api/commandes-ouvertes` | multipart `fichier` (+ un paramètre par champ, ex. `QUANTITE=Reste à livrer`) |
| POST | `/api/echelonnement` | corps `{parametres, options}` : articles ayant des commandes ouvertes et rééchelonnement proposé |
| POST | `/api/echelonnement/article` | corps `{code, site, parametres, options, ajustements}` : détail, courbe avant / après |
| GET | `/api/organisation` | référentiel : affectations des articles et postes de travail |
| POST | `/api/organisation/affectations` · `/postes` | multipart `fichier` : remplace les affectations ou les postes |
| PUT | `/api/organisation/poste` · `/affectation` | ajuste un poste ou l'affectation d'un article |
| POST | `/api/pilotage/appro?horizon=10` | corps : paramètres d'analyse ; suggestions de commande et portefeuilles |
| POST | `/api/commandes/proposition` | corps `{parametres, options}` : articles sous leur point de commande et quantités proposées |
| POST | `/api/commandes/proposition/export?mapping=` | corps `{parametres, options, ajustements}` : fichier de chargement ERP (CSV) |
| POST | `/api/prevision` | corps = paramètres : prévision mensuelle par article et contrôle a posteriori des méthodes |
| POST | `/api/fournisseurs/fiabilite` | corps = paramètres : délai réel face au délai ERP, par fournisseur et par article |
| POST | `/api/fournisseurs/fiabilite/export?mapping=` | corps = paramètres : délais à corriger dans l'ERP (CSV) |
| POST | `/api/pilotage/atelier` | corps : paramètres d'analyse ; bord de ligne, tournées, goulots |
| POST | `/api/analyse/arbitrage` | corps : paramètres d'analyse ; stock de sécurité, stock moyen et remplissage β pour chaque taux de service, par classe ABC |
| POST | `/api/analyse/export` | analyse article par article en CSV (Excel), grandeurs intermédiaires comprises |
| GET | `/api/hebergement` | version hébergée active ?, démonstration libre ?, administration active ?, contact pour un code d'essai |
| POST | `/api/espaces` | corps `{code}` (vide = démonstration) : crée un espace, renvoie le jeton `id.clé` une seule fois |
| GET / DELETE | `/api/espace` | en-tête `X-Koob-Acces` : détails de l'espace / suppression définitive |
| GET / POST / DELETE | `/api/admin/codes[/{id}]` | en-tête `X-Koob-Admin` : lister, créer, révoquer les codes d'accès |
| GET | `/api/admin/espaces` · POST `/api/admin/purge` | en-tête `X-Koob-Admin` : espaces ouverts, purge immédiate |

En version hébergée, toutes les autres routes `/api` exigent l'en-tête `X-Koob-Acces`.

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

## Licence et contributions

koob est un logiciel libre sous licence [GNU AGPL v3.0](LICENSE) : vous pouvez l'utiliser, l'étudier, le modifier
et le redistribuer ; une version modifiée proposée en service (version hébergée) doit publier son code source pour
ses utilisateurs. Pour signaler un problème, brancher un nouvel ERP ou traduire l'interface : voir
[CONTRIBUTING.md](CONTRIBUTING.md).
