# Contribuer à koob

Merci de votre intérêt ! koob est un logiciel libre sous licence [AGPL-3.0](LICENSE) : vous pouvez l'utiliser, le
modifier et le redistribuer. Si vous proposez une version modifiée de koob en service (version hébergée, par
exemple), vous devez en publier le code source pour ses utilisateurs.

Les contributions sont acceptées sous la même licence. Le code, les commentaires, les messages de commit et
l'interface sont en français ; la version anglaise de l'interface passe par le dictionnaire `i18n/en.json`.

## Signaler un problème ou proposer une idée

Ouvrez une issue, avec le modèle adapté : bug, nouvel ERP, traduction ou idée. **Ne joignez jamais de données
réelles d'entreprise** : utilisez l'exemple fourni ou un extrait anonymisé (codes, désignations et fournisseurs
remplacés).

## Préparer son poste

Java 21 suffit ; le Maven Wrapper télécharge Maven. Node 22 sert aux tests des pages.

```
./mvnw spring-boot:run                       # l'application sur http://127.0.0.1:8080
./mvnw -B verify                             # compilation stricte, tests Java, seuils de couverture
npm install --no-save --no-package-lock playwright && npx playwright install --with-deps chromium
./mvnw -q package -DskipTests && node --test 'src/test/e2e/*.test.mjs'   # chaque page dans Chromium
node --test 'src/test/js/*.test.mjs'         # pseudonymisation, classeurs et présentations dans le navigateur
```

Les pages statiques (`src/main/resources/static`) sont servies sans étape de construction : pour les modifier en
direct, lancez le JAR avec `--spring.web.resources.static-locations=file:src/main/resources/static/`.

## Règles du code

- **Architecture hexagonale**, vérifiée par `ArchitectureTest` (ArchUnit) : le domaine (`com.koob.domaine`) ne
  dépend que du JDK ; l'API (`com.koob.api`) n'utilise que les ports entrants ; les adaptateurs sortants sont dans
  `com.koob.infra` et l'assemblage dans `infra/config/ConfigurationKoob`.
- **Compilation sans avertissement**, couverture d'au moins 80 % des lignes et 70 % des branches (90 % des lignes
  des services du domaine).
- **Toute formule** de calcul est décrite dans la note de méthode (`docs/methodologie.md`, et sa version anglaise
  `docs/methodologie.en.md`) et testée sur un cas calculable à la main.
- **Aucune donnée ne quitte le poste** sans action explicite de l'utilisateur.
- Pas de dépendance front : les pages sont en HTML, CSS et JavaScript simples.

## Ajouter un ERP

Un ERP se branche sans écrire de Java :

1. Dans koob, page **Données**, dupliquez le mapping le plus proche, ajustez les colonnes, les codes mouvement et
   les formats sur une vraie extraction, puis exportez-le (fichier JSON).
2. Placez-le dans `src/main/resources/mappings/<id>.json` : il est chargé automatiquement comme mapping prédéfini.
3. Ajoutez un petit extrait **anonymisé** au format de l'ERP dans `src/test/resources/erp/<id>/`
   (`articles.csv`, `mouvements.csv`) et une ligne dans `MappingsErpTest` (totaux attendus par type de mouvement).
4. Complétez le tableau « Import agnostique de l'ERP » du README (tables ou transactions à extraire).

## Ajouter ou corriger une traduction

`src/main/resources/static/i18n.js` traduit les pages à la volée avec `i18n/en.json` :

- la clé est le texte français affiché, espaces réduits, **chaque nombre remplacé par `{#}`** ;
- `{*}` remplace une partie variable (nom de fournisseur, de poste…) ;
- la valeur est la traduction, avec les mêmes `{#}` et `{*}` dans le même ordre.

Pour une nouvelle langue : créer `i18n/<langue>.json`, le proposer dans le menu des profils (`parcours.js`), et
traduire la note de méthode (`docs/methodologie.<langue>.md`, titres suivis de l'ancre française `{#ancre}`).

## Proposer une modification

1. Créez une branche depuis `main`, avec des commits courts et explicites.
2. Ajoutez des tests : un test unitaire pour le domaine, un test e2e pour un écran.
3. Mettez à jour le README et la note de méthode si le comportement visible ou un calcul change.
4. Ouvrez une pull request : la CI rejoue toutes les vérifications (tests, couverture, pages, image Docker,
   CodeQL, installateurs).
