# Consignes pour Claude

À lire avec [`CONTRIBUTING.md`](CONTRIBUTING.md) (architecture, règles du code, ERP, traductions) et le
[`README.md`](README.md) (fonctions, API, vérifications). Ce fichier ne garde que ce qui leur manque pour travailler
seul sur le dépôt.

## Langue

- Répondre au mainteneur en **français**. Code, commentaires, commits, PR et interface en français.
- Toute phrase ajoutée à l'interface reçoit sa traduction dans `src/main/resources/static/i18n/en.json`
  (voir CONTRIBUTING). Un texte qui ne doit pas être traduit (code, SQL, exemple de question en français, données)
  est marqué `data-sans-traduction`. Chaque nœud texte est traduit seul : entourer une valeur variable d'un `<span>`.
- Toute formule nouvelle ou modifiée va dans `docs/methodologie.md` **et** `docs/methodologie.en.md`.

## Vérifier avant de pousser

```
./mvnw -q test -Djacoco.skip=true                             # tests Java, ArchitectureTest compris
./mvnw -q package -DskipTests -Djacoco.skip=true \
  && KOOB_PORT=8311 node --test 'src/test/e2e/*.test.mjs'    # pages dans Chromium (sert le JAR sur ce port)
```

- `--test-name-pattern 'cube|fiche'` pour ne rejouer que quelques tests e2e.
- Pour regarder une page à la main, lancer une **copie** du JAR (une reconstruction remplace `target/*.jar` sous le
  serveur), avec un `-Duser.home` à part (la base DuckDB est verrouillée par processus), puis charger l'exemple :
  `curl -X POST localhost:<port>/api/imports/exemple`.
- Ajouter un test e2e pour chaque nouvel écran ou parcours, et un test Java pour chaque règle du domaine.
- Toute entrée utilisateur exécutée côté serveur (SQL libre, expressions) est validée en liste blanche et testée
  contre les contournements ; pas d'expression régulière à retour arrière ambigu (CodeQL les refuse).

## Livrer

Le mainteneur a fixé ce fonctionnement :

1. Une PR par lot de fonctionnalités, ouverte en brouillon, avec ce qui a été fait et comment c'est vérifié.
2. **Fusionner soi-même dès que la CI est verte** (sortir du brouillon puis fusionner, méthode *merge*).
3. **Ignorer le job macOS** : ne pas l'attendre, fusionner même s'il échoue ou tourne encore. Les contrôles à
   attendre sont `verifier`, `image`, `CodeQL` et les deux `analyser`.
4. Une remarque CodeQL réelle se corrige dans la PR ; une simple *note* ne justifie pas de relancer la CI seule.
5. **Ne jamais créer d'étiquette ni de Release** : c'est le mainteneur qui publie (voir README, « Publication »).
   On peut lui proposer une version et rédiger les notes.

## Repères

- Spring Boot 4, Java 21, DuckDB embarqué, pages HTML/JS sans dépendance ni étape de construction.
- Domaine pur JDK dans `com.koob.domaine` ; ports entrants appelés par `com.koob.api.rest` ; adaptateurs dans
  `com.koob.infra` ; tout est assemblé dans `infra/config/ConfigurationKoob`. Un adaptateur ajouté à
  `EntrepotCube` doit aussi être délégué par `infra/hebergement/EntrepotChiffre` et `DepotsRoutes`.
- Le cube (`donnees.html` + `cube.js`) garde son état dans le lien (`#cube=…`) ; la console SQL est dans `sql.js`
  et `infra/duckdb/RequetesLibres` ; la fiche article est dans `index.html` (`#article=…`).
- Licence AGPL-3.0 ; aucune donnée ne quitte le poste sans action explicite de l'utilisateur.
