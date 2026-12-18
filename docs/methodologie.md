# koob · Note de méthode

Cette note décrit, sans simplification, comment koob passe des extractions ERP aux paramètres cibles et aux gains
annoncés : données utilisées, formules, valeurs par défaut, hypothèses, et ce que koob ne sait pas faire.
Elle sert à vérifier les chiffres, et à les contester.

Chaque chiffre peut être vérifié de deux façons :

- **dans l'application** : le tiroir d'un article (clic sur une ligne du tableau de bord) contient un
  « Détail du calcul » où chaque formule est appliquée avec les valeurs de l'article ;
- **dans un tableur** : le bouton « Exporter l'analyse (Excel) » produit un fichier CSV, une ligne par article, qui
  contient toutes les grandeurs intermédiaires (σ, z, délai, quantité économique, résultats de la simulation…) et
  les paramètres globaux. Chaque ligne se recalcule seule.

Notations utilisées dans toute la note :

| Symbole | Signification | Unité |
|---|---|---|
| `J` | jours ouvrés de la période analysée : lundi à vendredi, hors jours fériés et fermetures (§1) | jours |
| `C` | consommation de l'article sur la période | unités |
| `d` | demande moyenne par jour ouvré = `C / J` | unités / jour ouvré |
| `D` | demande annuelle = `d × 250` | unités / an |
| `p` | prix unitaire (valorisation de l'extraction) | € / unité |
| `t` | taux de possession annuel (défaut 20 %) | % de la valeur / an |
| `K` | coût de passation d'une commande ou d'un lancement (défaut 60 €) | € / commande |
| `L` | délai d'approvisionnement en jours ouvrés | jours ouvrés |
| `α` | taux de service visé du segment | probabilité |

---

## 1. Données d'entrée

koob lit deux extractions de l'ERP, à travers un mapping de colonnes (SAP MB51, tables SAP, ou un mapping
utilisateur) :

- **articles** : code, site, désignation, famille, unité, prix unitaire ; facultatifs : stock actuel, délai
  d'approvisionnement, taille de lot et stock de sécurité paramétrés dans l'ERP, conditionnement (quantité par
  palette ou volume unitaire) ;
- **mouvements de stock** : date, article, site, magasin, type (consommation, réception, transfert, ajustement…),
  quantité signée.

Les codes mouvement ERP sont ramenés à des types internes par le mapping. Seuls les mouvements de type
*consommation* comptent comme demande ; seuls les mouvements de type *réception* comptent comme
approvisionnement.

### Reconstitution du stock jour par jour

```
stock(jour) = stock final − Σ mouvements nets postérieurs au jour
```

Le stock final est celui de l'extraction. S'il est absent, koob choisit le stock final pour que le point le plus bas
de l'historique soit exactement zéro (on suppose qu'on n'est jamais descendu sous zéro). Ce cas est signalé
(« stocks estimés ») : il sous-estime le stock réel si l'article n'a jamais été à zéro.

### Période analysée

Par défaut, du premier au dernier mouvement de l'extraction. Elle peut être restreinte dans les paramètres.
`J` compte les jours du lundi au vendredi, moins :

- les **jours fériés nationaux** du pays choisi dans les paramètres (France par défaut ; aussi Belgique,
  Luxembourg, Allemagne, Espagne, Italie, Royaume-Uni), Pâques calculé par l'algorithme de Meeus ;
- les **fermetures de l'entreprise** saisies dans les paramètres (congés d'été, ponts, inventaire), bornes comprises.

Les jours fériés régionaux (Alsace-Moselle, Länder allemands, communautés autonomes espagnoles…) ne sont pas
retirés : saisissez-les comme fermetures. Le même calendrier compte les jours de disponibilité du stock et date les
projections (plan d'approvisionnement, rééchelonnement des commandes ouvertes).
Les grandeurs annuelles sont ramenées à **250 jours ouvrés**.

### Modèle Excel : consommations mensuelles

Sans extraction de l'ERP, le **modèle Excel** de koob (page Importer) se remplit avec une feuille *Articles* et une
feuille *Consommations* : une ligne par article, une colonne par mois. Le classeur est lu dans le navigateur et
converti en mouvements au format du modèle koob avant l'envoi :

```
pour chaque article et chaque mois m saisi :
  consommation = − quantité(m), datée du 1er du mois (du dernier jour pour le dernier mois saisi)
  réception    = quantité reçue(m) si la feuille Réceptions est remplie, sinon quantité(m), le même jour
```

- La date du dernier mois est son dernier jour pour que la période analysée couvre **tous** les mois saisis.
- **Sans feuille Réceptions, le stock est supposé stable** : chaque mois, l'article reçoit ce qu'il consomme, et le
  stock reconstitué reste au niveau du *Stock actuel* toute la période. La situation actuelle vaut donc le stock du
  jour ; le délai et sa variabilité viennent de la colonne *Délai (jours)*, faute de réceptions datées.
- Un site laissé vide prend la valeur `PRINCIPAL`. Une cellule vide vaut « rien ce mois-là ». Une valeur qui n'est
  pas un nombre est refusée, avec la feuille, la ligne et le mois.
- La demande n'est connue qu'au mois : garder la **maille mensuelle** (la maille hebdomadaire verrait une seule
  semaine chargée par mois). La simulation (§4) rejoue une sortie par mois : son taux de service est à lire comme un
  ordre de grandeur.

---

## 2. Segmentation ABC / XYZ

### ABC

Les articles (couple code × site) sont triés par critère décroissant : par défaut la **valeur consommée**
`C × p`, sinon la quantité consommée ou le nombre de sorties. La classe dépend de la part cumulée du critère,
**article compris** :

| Classe | Part cumulée (défaut) |
|---|---|
| A | ≤ 80 % |
| B | ≤ 95 % |
| C | reste |

Le premier article est toujours en A ; un article sans consommation est toujours dans la dernière classe.

### XYZ

La consommation est agrégée par **maille** (mois par défaut, ou semaine), **mailles sans consommation comprises**.
Sur ces `n` valeurs :

```
CV = σ maille / moyenne maille        (σ : écart-type d'échantillon, diviseur n − 1)
```

| Classe | CV (défaut) |
|---|---|
| X | ≤ 0,5 |
| Y | ≤ 1 |
| Z | reste, et articles sans consommation |

koob calcule aussi l'**intervalle moyen entre demandes** (ADI, Syntetos et Boylan) :

```
ADI = n / nombre de mailles avec consommation
```

**Autre second axe : tranches de prix.** Dans les paramètres, l'axe XYZ peut classer les articles par **prix
unitaire** au lieu de la régularité : X jusqu'à la première borne (5 € par défaut), Y jusqu'à la seconde (50 €), Z
au-delà. Croisé avec l'ABC du nombre de sorties, il rapproche la fréquence de manutention de la taille ou du poids
des pièces. Les politiques par segment restent à adapter à ce nouveau sens des colonnes ; la régularité de la demande
reste mesurée pour signaler les demandes irrégulières.

Un article est signalé **« demande irrégulière »** si `ADI > 1,32` (demande intermittente) ou `CV > 1`
(demande erratique). Pour ces articles, l'hypothèse de loi normale du §3 est fragile : voir §4 et §8.

### Politique cible par segment

Chaque segment reçoit une politique, entièrement modifiable dans les paramètres de l'analyse. Valeurs par défaut :

| Segment | Politique | Méthode de lot | Taux de service α | Emplacement |
|---|---|---|---|---|
| AX | Kanban, flux tiré hebdomadaire | couverture 5 j | 97 % | bord de ligne |
| AY | Réappro bimensuelle sur prévision | couverture 10 j | 95 % | bord de ligne |
| AZ | Commande à la demande (MRP) | lot pour lot | 90 % | magasin |
| BX | Quantité économique, point de commande | Wilson | 97 % | bord de ligne |
| BY | Quantité économique + stock de sécurité | Wilson | 95 % | magasin |
| BZ | MRP, stock de sécurité réduit | lot pour lot | 90 % | magasin |
| CX | Gros lots économiques | Wilson | 99 % | magasin |
| CY | Double bac | couverture 40 j | 98 % | magasin |
| CZ | Lot économique, revue d'obsolescence | Wilson | 90 % | magasin |

Ces valeurs sont un point de départ usuel, pas une recommandation universelle : elles doivent être revues
avec l'entreprise.

---

## 3. Paramètres cibles

### Écart-type journalier de la demande

L'écart-type par maille est ramené au jour ouvré **en supposant les jours indépendants et de même loi** :

```
σ jour = σ maille / √(J / n)
```

(`J / n` = nombre moyen de jours ouvrés par maille.) Avec moins de deux mailles, `σ jour = 0`.

### Délai

```
L = délai calendaire × 5 / 7
```

Le délai calendaire est celui de l'article dans l'extraction, sinon le **délai par défaut** (14 jours). Le délai est
supposé **fixe**, sauf si des réceptions de commandes d'achat sont chargées (voir ci-dessous et §8).

### Stock de sécurité

```
z  = quantile de la loi normale centrée réduite pour α      (α = 95 % → z = 1,645)
SS = z × σ jour × √L                       (délai fixe)
SS = z × √(L × σ jour² + d² × σL²)          (délai aléatoire, avec réceptions chargées)
```

α est celui choisi pour l'article s'il y en a un, sinon celui de la politique de son segment.

**Demande irrégulière** (option activée par défaut) : pour un article signalé « demande irrégulière » (§2), koob
calcule aussi la demande réellement observée sur chaque fenêtre de `délai calendaire` jours consécutifs de la
période (fenêtres glissantes, au moins 30) et retient

```
SS empirique = quantile α de ces demandes − leur moyenne  (+ part due à l'irrégularité du fournisseur)
SS = max(SS normal, SS empirique)
```

C'est un bootstrap sur l'historique : aucune hypothèse de loi, mais les pics doivent avoir été observés dans la
période. La protection ne baisse jamais par rapport à la loi normale.

Si des réceptions de commandes d'achat sont chargées et que l'option « aléa fournisseur » est active, le délai L est
le **délai moyen observé** de l'article (au moins 3 livraisons) et σL l'écart-type de ces délais, en jours ouvrés.
La part `z × (σ total − σ demande seule)` est affichée comme stock de sécurité imposé par l'irrégularité du
fournisseur. Le taux de remplissage théorique `β = 1 − σ × G(SS / σ) / Q` est donné à côté du β simulé.

La première est la formule classique pour une demande normale et un délai fixe. **α est un taux de service par cycle** :
la probabilité de ne pas rompre pendant un cycle de réapprovisionnement. Ce n'est **pas** un taux de remplissage
(part de la demande servie sur stock, souvent noté β). Pour les gros lots, un α donné produit un β bien plus élevé,
puisqu'on n'est exposé à la rupture qu'en fin de cycle. La simulation (§4) mesure le β obtenu.

Le quantile est calculé par l'algorithme d'Acklam (erreur relative < 1,2 × 10⁻⁹).

### Taille de lot

Selon la méthode du segment :

| Méthode | Lot avant ajustements |
|---|---|
| Wilson (quantité économique) | `Q* = √(2 × D × K / (t × p))` ; à défaut de prix ou de coût de commande : 20 jours de demande |
| Couverture | `d × nombre de jours ouvrés de couverture` |
| Lot pour lot | consommation moyenne d'un jour de consommation : `C / nombre de jours avec consommation` |

Puis, dans l'ordre :

1. **Plancher économique** (option activée par défaut) : `lot = max(lot, Q*)`. Commander plus souvent que la
   quantité économique coûterait plus en commandes qu'on ne gagne en possession. Désactiver l'option pour
   appliquer strictement la méthode (kanban à 5 jours, par exemple).
2. `lot = max(lot, d)` : au moins un jour de demande.
3. **Minimum de commande** du fournisseur, s'il est dans l'extraction des articles : `lot = max(lot, minimum)`.
4. **Multiple de commande** (valeur d'arrondi : carton, palette, bobine…), s'il est dans l'extraction :
   `lot = ⌈lot / multiple⌉ × multiple`.
5. **Arrondi** : à l'entier supérieur, sauf pour les unités continues (kg, g, t, l, ml, m, m², m³, cm, mm, km, h).
   Le stock de sécurité est arrondi de la même façon.

Les **capacités** (production, transport) et les **remises sur quantité** ne sont **pas** prises en compte (§8).

### Paramètres dérivés

```
Point de commande     ROP   = d × L + SS
Stock maximum         Smax  = SS + lot
Stock moyen théorique       = SS + lot / 2
Commandes par an            = D / lot
```

---

## 4. Simulation de la politique cible

Le stock moyen théorique `SS + lot / 2` est le stock d'un modèle idéal (demande régulière, livraisons à l'heure,
aucune rupture). Comparé au stock **réel**, il gonfle les gains : le réel n'est jamais idéal. koob ne compare donc
pas le réel à la formule, mais à une **simulation** de la politique cible **sur la consommation réelle de la
période**.

Règles de la simulation, jour calendaire par jour calendaire :

1. les commandes dont la date de livraison est atteinte entrent en stock ;
2. la consommation réelle du jour est servie sur le stock disponible ; ce qui ne peut pas l'être est **perdu** et le
   jour compte comme **jour de rupture** ;
3. tant que la position (stock physique + commandes en cours) est inférieure ou égale au point de commande, un lot
   est commandé, livré `délai calendaire` jours plus tard ;
4. le stock de fin de journée est relevé.

**Démarrage en régime établi** : stock physique initial = `SS + lot / 2` et, pendant le premier délai, des
réceptions régulières égales à la consommation moyenne attendue sur ce délai (ce qui serait déjà en commande).
Sans cela, la simulation fabriquerait des ruptures ou du surstock de démarrage.

La simulation produit :

| Grandeur | Définition |
|---|---|
| Stock moyen simulé | moyenne des stocks de fin de journée, jours calendaires |
| Taux de remplissage simulé (β) | consommation servie / consommation totale |
| Jours de rupture simulés | jours où la consommation n'a pas été entièrement servie |
| Commandes simulées | nombre de lots commandés |

**C'est le stock moyen simulé qui sert de stock moyen cible** dans tous les gains, décisions, scénarios et
surfaces. Le stock théorique reste affiché pour comparaison.

Ce que la simulation corrige : les écarts dus à la forme réelle de la demande (pics, mailles vides, saisonnalité) et
aux arrondis. Ce qu'elle ne corrige pas : elle est **calée et testée sur la même période** (voir §8), et elle
suppose que le fournisseur livre toujours à l'heure, la quantité commandée.

Une rupture simulée sur un article signalé « demande irrégulière » indique en général que la loi normale
sous-estime le besoin : relever le taux de service du segment ou traiter l'article à part.

---

## 5. Situation actuelle

| Paramètre | Source |
|---|---|
| Stock moyen actuel | moyenne du stock reconstitué, jours calendaires de la période |
| Stock final | stock de l'extraction (ou estimé, §1) |
| Taille de lot actuelle | ERP si renseignée, sinon **observée** : quantité reçue / nombre de réceptions |
| Stock de sécurité actuel | ERP si renseigné, sinon **observé** : stock moyen la veille des jours de réception |
| Commandes par an actuelles | réceptions de la période × 250 / `J` |

La source (« ERP » ou « observé ») est affichée à côté de chaque valeur.

---

## 6. Coûts et gains

```
Coût de possession  = stock moyen × p × t
Coût de passation   = commandes par an × K
```

Côté **actuel** : stock moyen réel et commandes réellement reçues. Côté **cible** : stock moyen **simulé** et
`D / lot` commandes par an.

| Indicateur | Formule | Nature |
|---|---|---|
| Économie de possession | coût de possession actuel − cible | €/an, peut être négative |
| Économie de passation | coût de passation actuel − cible | €/an, peut être négative |
| **Gain annuel** | économie de possession + économie de passation | €/an |
| **Trésorerie libérée** | `max(0, stock moyen actuel − stock moyen simulé) × p` | €, une fois |
| **Surstock** | `max(0, stock final − Smax) × p` | €, à date |
| Coût du surstock | surstock × `t` | €/an |
| **Stock dormant** | stock final d'un article sans aucune consommation sur la période (tout le stock est du surstock) | € |

Règles de lecture :

- le **gain annuel** et la **trésorerie libérée** ne s'additionnent pas : la trésorerie est la baisse de valeur du
  stock (une fois), le gain annuel est le coût de possession et de passation économisé chaque année ;
- le **surstock** est mesuré **à la date du stock final** : il dépend du jour de l'extraction (par exemple juste
  après une grosse réception) ;
- une référence est **« à reparamétrer »** si son surstock dépasse 500 € ou son gain annuel 100 €/an (seuils de
  matérialité) ;
- les valeurs utilisent le **prix de l'extraction**, supposé constant sur la période ;
- `t` (défaut 20 %) et `K` (défaut 60 €) sont **uniques pour tous les articles**. Ils pèsent directement sur `Q*`
  et sur tous les gains : à fixer avec le contrôle de gestion.

---

## 7. Modules complémentaires

### Mutualisation multi-sites

Pour chaque code consommé sur au moins deux sites :

- **décentralisé** : somme, site par site, de `SS = z × σ jour × √L` et du stock de cycle `Q* / 2` ;
- **centralisé** : un seul stock, avec la série de consommation **cumulée** des sites (les corrélations réelles entre
  sites sont donc prises telles qu'elles sont, sans hypothèse d'indépendance), le `z` le plus exigeant des sites,
  le délai moyen pondéré par la demande, et `Q*` calculé sur la demande totale au prix moyen pondéré.

Gain = (sécurité + cycle décentralisés) − (sécurité + cycle centralisés), en valeur, et × `t` par an.
Ce calcul est **théorique** (formules, sans simulation) et **utilise Wilson pour tous les articles**, quelle que
soit la politique de leur segment. Il ne compte pas le coût de transport supplémentaire vers les sites servis :
celui-ci se saisit dans les scénarios de réseau.

### Surfaces

Stock converti en positions palettes avec le conditionnement (quantité par palette, ou volume unitaire / volume
utile d'une palette × taux de remplissage), puis en m² au sol selon le nombre de niveaux de stockage. Deux bases :
stock moyen (emplacements banalisés) ou stock maximum (emplacements dédiés : stock le plus haut de la période côté
actuel, `Smax` côté cible). Les articles sans conditionnement ne sont pas dimensionnés ; leur valeur est affichée à
part.

### Scénarios de réseau

Les volumes sont projetés (croissance par site et / ou famille appliquée à la consommation jour par jour), les sites
regroupés (stocks et flux fusionnés jour par jour), puis **toute l'analyse ci-dessus** est refaite sur ces données
transformées. Coût annuel total = coût de gestion cible + surface × coût au m² + transport + autres coûts saisis ;
le retour sur investissement (en années) = surcroît d'investissement / économie annuelle, par rapport au premier
scénario coché, qui sert de référence.

### Mesure des gains réalisés

Une décision fige les paramètres cibles, le stock moyen avant et le stock moyen cible (simulé) de chaque article,
au prix du moment. Sur une extraction importée ensuite, koob mesure le stock moyen réel depuis la date
d'application, au **prix figé**, et le compare à l'attendu. Il vérifie aussi que le paramétrage ERP correspond à la
cible (à 10 % près). Un avertissement apparaît avec moins d'un mois de recul, ou si la période mesurée recouvre
celle de l'analyse.

### Rééchelonnement des commandes ouvertes

Avec l'extraction des commandes d'achat non soldées (échéance, date de livraison prévue, quantité restant à
livrer), koob projette le stock de chaque article **jour ouvré par jour ouvré** depuis la fin de la période
analysée : `stock(j) = stock(j − 1) + livraisons(j) − d`, où `d` est la consommation moyenne par jour ouvré de
l'analyse et le point de départ le stock final.

1. Les échéances en retard et celles de la **zone figée** (5 jours ouvrés par défaut) ne bougent pas.
2. Les autres sont replacées une à une, dans leur ordre actuel : chacune arrive le premier jour où, sans elle, le
   stock projeté finirait sous le **stock de sécurité cible**. Un écart inférieur à la **tolérance** (2 jours
   ouvrés) ne dérange pas le fournisseur.
3. Sa quantité est ramenée à ce que le stock peut absorber ce jour-là sans dépasser le **stock maximum cible**
   (sécurité + lot), arrondie à l'unité pour les articles comptés en unités entières, puis remontée au minimum de
   commande et au multiple de commande du fournisseur s'ils sont connus (sans jamais dépasser la quantité initiale).
4. Une échéance dont le besoin n'apparaît pas sur l'**horizon** (260 jours ouvrés) est annulée, ou reportée en fin
   d'horizon si l'annulation n'est pas permise.

Avant et après sont comparés sur la période que le nouvel échelonnement couvre : stock moyen (et sa valeur, d'où
la trésorerie libérée), pic, jours sous la sécurité, jours de rupture. Au-delà, le stock repasse sous la sécurité
et koob indique la date à laquelle une nouvelle commande devra être arrivée. Les propositions peuvent être
corrigées à la main (date, quantité) ; la courbe et les indicateurs sont alors recalculés.

Limites : la consommation future est supposée égale à la moyenne passée (ni saisonnalité ni prévision) ; la
réduction respecte le minimum et le multiple de commande seulement s'ils figurent dans l'extraction des articles ;
avancer une livraison reste à négocier.

### Arbitrage taux de service / stock

Pour chaque classe ABC (et pour l'ensemble), koob applique tour à tour un même taux de service `α` à tous les articles
consommés de la classe — 80, 85, 90, 92, 94, 95, 96, 97, 98, 99, 99,5 et 99,9 % — en gardant tout le reste de
l'analyse (écart-type de la demande sur le délai `σ_L`, aléa fournisseur compris, taille de lot `Q`) :

```
stock de sécurité(α) = Σ z(α) × σ_L × prix
stock moyen(α)       = Σ (z(α) × σ_L + Q / 2) × prix          coût annuel = stock moyen × taux de possession
remplissage β(α)     = 1 − σ_L × G(z(α)) / Q                    moyenne pondérée par la valeur consommée
coût marginal        = (stock de sécurité(αᵢ) − stock de sécurité(αᵢ₋₁)) / (100 × (αᵢ − αᵢ₋₁))   en € par point
```

`z` étant convexe, chaque point de service coûte plus que le précédent : c'est ce que montre la courbe. Le taux
actuel d'une classe est la moyenne de ses taux visés pondérée par la valeur consommée ; l'écart de stock d'un taux
cible se lit sur la courbe (interpolation linéaire entre deux taux essayés). La courbe ne reprend ni l'arrondi à
l'unité ni le plancher empirique des demandes irrégulières (§3) : le stock de sécurité affiché pour les réglages
actuels, qui les inclut, peut donc être un peu au-dessus. Le taux choisi pour une classe s'applique ensuite aux
politiques de tous ses segments ; les taux choisis article par article ne changent pas.

### Proposition de commandes

La proposition (`/commandes.html`) liste les articles dont la **position de stock** est passée sous le point de
commande cible `R`, à la date des données :

```
position = stock physique + quantités restant à livrer des commandes d'achat ouvertes
```

Les commandes ouvertes ne comptent que si elles sont chargées (et l'option active) ; une échéance dont la date
prévue est passée est signalée « en retard » mais reste comptée. Avec un **horizon d'anticipation** de `H` jours
ouvrés (0 par défaut), un article encore au-dessus de `R` est proposé aussi s'il l'atteint dans l'horizon au rythme
moyen : `(position − R) / d ≤ H`, à commander ce jour-là, pour grouper les envois d'un fournisseur.

La quantité part du **besoin** en lots cibles `Q` entiers (le plus petit nombre de lots qui ramène la position
au-dessus de `R`) :

```
besoin = Q × (⌊(R − position) / Q⌋ + 1)       (un lot Q pour un article anticipé)
```

puis les contraintes du fournisseur s'appliquent, dans cet ordre :

1. **minimum de commande** : `q = max(besoin, MOQ)` ;
2. **multiple de commande** : `q` arrondi au multiple supérieur ;
3. **palette complète** (option active par défaut) : si la quantité par palette `P` est connue, `q` passe à
   `⌈q / P⌉ × P` quand l'ajout reste sous la **tolérance** (10 % de `q` par défaut) et que la palette complète
   reste un multiple de commande ;
4. **arrondi** à l'unité supérieure pour les articles comptés en unités entières, au millième supérieur pour les
   autres (kg, m, l...).

Exemple : besoin 130, minimum 200, multiple 48 → 200 → 240 ; avec des palettes de 288 (6 × 48) et 25 % de
tolérance, 48 ajoutés pour 60 tolérés → 288. La ligne est **urgente** si la position est sous le stock de sécurité
cible. La date de livraison à demander est la date de commande plus le délai retenu par l'analyse, en jours ouvrés.

L'approvisionneur peut corriger une quantité ou retirer une ligne ; le fichier exporté reprend les noms de colonnes
(article, site, unité, prix), le séparateur décimal et le format de date du **mapping** choisi, pour se recharger
dans l'ERP comme l'extraction. Les suggestions du pilotage (§ approvisionneur) raisonnent sur la même position.

### Fiabilité fournisseurs

Sur les réceptions de commandes d'achat, chaque article a un délai réel moyen L_réel et un écart-type σ_L (jours
calendaires), comparés au délai de l'ERP L_ERP. Au taux de service visé (quantile z), avec σ_j l'écart-type
journalier de la demande et d la demande par jour ouvré, délais ramenés en jours ouvrés (× 5/7) :

- stock de sécurité si l'ERP était tenu sans écart : SS_ERP = z × σ_j × √L_ERP ;
- stock de sécurité avec le délai réel : SS_réel = z × √(L_réel × σ_j² + d² × σ_L²) ;
- surcoût de l'écart : (SS_réel − SS_ERP) × prix.

C'est l'approximation normale de l'analyse (§3) ; pour une demande irrégulière, le stock de sécurité retenu peut être
plus haut (plancher empirique). Dès trois livraisons, un délai ERP qui s'écarte d'au moins deux jours du délai réel
(ou un délai absent) est à corriger : le délai réel arrondi au jour s'exporte au format du mapping choisi. Par
fournisseur : ponctualité (part des livraisons reçues au plus tard à la date prévue), retard moyen et écart moyen
délai réel − délai ERP, pondéré par les livraisons.

### Évolution d'une analyse à l'autre

Chaque import enregistre, à côté de ses indicateurs clés, l'état de chaque article vu par l'analyse **avec les
réglages par défaut** (classes ABC et XYZ, consommation annuelle en unités et en euros, stock final, dormant), pour
que deux imports restent comparables quels que soient les réglages du moment. Deux imports se comparent sur les
articles présents des deux côtés (même code, même site) :

- **changement de classe** : classe ABC ou XYZ différente ; la matrice de transition compte les articles de chaque
  classe avant vers chaque classe après ;
- **dérive de consommation** : variation de la consommation annuelle Δ = C_après / C_avant − 1 avec |Δ| > 30 %,
  seulement si la consommation annuelle dépasse 100 € avant ou après (en dessous, l'écart est négligeable) et si
  C_avant > 0 ;
- **nouveau dormant** : article consommé avant, dormant maintenant (il n'est pas compté en dérive) ;
  **dormant qui repart** : dormant avant, consommé maintenant ;
- **références apparues ou disparues** : présentes dans un seul des deux imports.

Les changements de classe sont triés par consommation annuelle en euros, les dérives par écart de consommation en
euros, les nouveaux dormants et les références disparues par valeur de stock. Chaque liste affiche les 200 premiers
articles, avec le nombre total. Un import enregistré avant cette fonction n'a pas d'état par article : il faut
réimporter son extraction pour le comparer.

### Prévision de la consommation

La consommation de chaque article est ramenée au mois (mois de bord couverts à moins de 80 % écartés). Quatre
méthodes prévoient le mois suivant à partir des mois y₁ … yₜ₋₁ :

- **moyenne de l'historique** : moyenne de tous les mois disponibles, la référence à battre ;
- **moyenne mobile** : moyenne des trois derniers mois ;
- **lissage exponentiel** : niveau ℓ = 0,3 × y + 0,7 × ℓ, départ à la moyenne des trois premiers mois ;
- **lissage avec saisonnalité** (deux ans d'historique au moins) : indice de chaque mois de l'année
  sᵢ = moyenne de ce mois / moyenne générale sur les dernières années complètes ; lissage exponentiel de y / s, puis
  prévision = niveau × s du mois prévu.

**Contrôle a posteriori.** Chaque méthode est rejouée à partir du 7ᵉ mois : le mois t est prévu avec les seuls mois
antérieurs, puis comparé au réel. Pour un article (trois mois contrôlés au moins), l'erreur absolue moyenne de la
méthode est divisée par celle de la moyenne sur les mêmes mois. Une méthode n'est retenue que si ce rapport est au
plus 0,9 (erreur réduite d'au moins 10 %) ; la meilleure l'emporte, sinon la moyenne reste. Sur l'ensemble :
erreur = Σ |prévision − réel| × prix / Σ réel × prix, biais = Σ (prévision − réel) × prix / Σ réel × prix.

Les prévisions sont indicatives : elles ne modifient ni le stock de sécurité ni le point de commande, qui reposent sur
la demande moyenne et sa dispersion (§3). Elles disent si la consommation récente s'écarte durablement de la moyenne.

### Plan d'actions et rituels

Les actions décidées en réunion (point quotidien, revue hebdomadaire, revue mensuelle, gemba walk) forment un seul
plan : quoi, qui, pour quand, et l'article concerné s'il y en a un. Une action est **ouverte** tant qu'elle est « à
faire » ou « en cours ». Le jour J est la date du jour, pas la date des données.

- **En retard** : action ouverte dont l'échéance est antérieure à J.
- **À échéance cette semaine** : action ouverte dont l'échéance tombe entre J et J + 6.
- **Échéances tenues** = actions faites à l'heure / actions faites avec une échéance, sur les 30 derniers jours
  (J − 29 à J). Une action est faite à l'heure si le jour où elle passe à « faite » est au plus tard son échéance ;
  ce jour est gardé tant qu'elle reste faite, et effacé si elle est rouverte. Les actions sans échéance ne comptent
  pas dans le taux ; sans aucune action faite avec échéance, il n'est pas mesuré.
- **Charge par responsable** : actions ouvertes et en retard de chacun, le plus en retard d'abord.

Les rituels lisent les mêmes calculs que les autres écrans, à la date des données :

- **Point quotidien** : ruptures menacées = lignes urgentes de la proposition de commandes (position sous le stock de
  sécurité) ; réceptions à relancer = échéances de commandes ouvertes dont la date prévue précède la date des
  données, ou que le rééchelonnement propose d'avancer ; actions en retard ou dues au plus tard demain.
- **Revue hebdomadaire** : indicateurs et écart à l'import précédent (comme la revue mensuelle), commandes à passer
  par fournisseur, fournisseurs à recadrer, articles dont le rééchelonnement modifie au moins une échéance, dérives
  de consommation, décisions proposées ou validées, actions ouvertes.

Sécurité, qualité et participants se saisissent sur la page et restent dans le navigateur.

**Kit à emporter.** Le classeur Excel et la présentation PowerPoint sont écrits dans le navigateur à partir des mêmes
chiffres, sans rien envoyer. Le classeur reprend le calendrier des rituels, leurs ordres du jour (la revue mensuelle
en 1 h 15 : résultats, changements, décisions, A3, escalades, plan), une grille de vingt jours ouvrés pour le point
quotidien dont la première ligne est remplie (S et Q saisis sur la page, C = valeur du stock, D = ruptures menacées
et réceptions à relancer, P = actions en retard), une grille hebdomadaire (semaine ISO, lundi) avec les douze
derniers imports, la semaine en cours et douze semaines vierges, le plan d'actions (ouvertes par échéance, sans
échéance ensuite, closes à la fin), les fiches A3 et les escalades. Les montants y restent des nombres, en euros
arrondis ; service et échéances tenues sont en pourcentage à une décimale. La présentation reprend la revue
hebdomadaire : une diapositive par point, avec au plus douze lignes de tableau (moins si la place manque) et le
nombre de lignes non montrées.

### Résolution de problème A3

Un problème qui revient (ruptures répétées, écarts d'inventaire, délais non tenus) se traite sur une feuille A3 :
contexte, situation actuelle, objectif mesurable, analyse des causes par les « 5 pourquoi » jusqu'à la cause racine,
contre-mesures, vérification, standardisation. Ouverte depuis la fiche d'un article, la feuille reprend les chiffres
de l'analyse : stock, couverture, consommation, ruptures, taux de service observé, stock moyen actuel et cible.
L'objectif proposé est « ruptures sur la période → 0 » si l'article a rompu, sinon « stock moyen actuel → stock
moyen cible ».

Les contre-mesures sont des actions du plan d'actions (revue hebdomadaire par défaut, article de la fiche) : elles
sont suivies dans les rituels comme les autres. La **phase PDCA** n'est pas saisie, elle se lit ainsi :

1. verdict « efficace » : **close** si la standardisation est écrite, sinon **Act** (généraliser) ;
2. au moins une contre-mesure ouverte (à faire ou en cours) : **Do** ;
3. au moins une contre-mesure faite et pas de verdict : **Check** (mesurer l'indicateur, conclure) ;
4. sinon (aucune contre-mesure, toutes abandonnées, ou verdict « non efficace ») : **Plan**.

Après un verdict « non efficace », la première nouvelle contre-mesure efface le verdict : un nouveau tour commence et
il faudra vérifier de nouveau. Une action supprimée du plan disparaît de la fiche ; supprimer la fiche ou en retirer
une contre-mesure laisse l'action au plan. En phase Plan, la feuille signale ce qui manque : situation, objectif avec
indicateur et cible, au moins deux « pourquoi », cause racine, contre-mesures. Cinq « pourquoi » au plus.

### Estimation express

Avant toute extraction, cinq chiffres que le dirigeant connaît de tête : chiffre d'affaires, valeur du stock, nombre de
références, délai fournisseur moyen et, s'il le connaît, son taux de service. Deux hypothèses se modifient : la part
des achats consommés dans le chiffre d'affaires (55 % par défaut) et le coût de possession (20 % par an).

- **Consommation annuelle** = chiffre d'affaires × part des achats ; consommation journalière = consommation / 365.
- **Couverture** = valeur du stock / consommation journalière, en jours ; **rotation** = consommation / stock.
- **Couverture de référence** = délai fournisseur × 1,5 + 10 jours : volontairement large (un délai de stock de cycle
  et de sécurité, plus une marge).
- **Excédent** = max(0, couverture − référence) × consommation journalière.
- **Trésorerie récupérable** : de 30 % à 60 % de l'excédent, sans jamais dépasser 35 % du stock (le bas de fourchette
  ne dépasse pas le haut). Gain annuel = trésorerie × coût de possession.
- **Références à regarder d'abord** = 20 % des références, arrondi au supérieur (règle de Pareto, affichée comme
  telle).
- **Constats** : couverture au-dessus de la référence ou déjà serrée ; un taux de service sous 95 % signale un stock
  mal réparti (couverture élevée) ou des paramètres de réapprovisionnement manquants (couverture serrée) ; un délai
  fournisseur de plus de 30 jours est signalé.

Les montants sont affichés arrondis à deux chiffres significatifs. C'est un ordre de grandeur pour ouvrir la
conversation, pas un diagnostic : l'analyse des extractions (sections 3 à 6) le remplace dès qu'elle est possible.

### Auto-évaluation de maturité

Vingt affirmations, quatre par axe (données et paramétrage, pilotage des stocks, approvisionnement et fournisseurs,
rituels et management visuel, terrain et flux), notées de 0 (« non ») à 4 (« oui, systématiquement et mesuré »).
Une affirmation peut rester sans réponse ; il en faut au moins une.

- **Score d'un axe** = moyenne des notes données sur l'axe / 4 × 100. Sans aucune réponse sur l'axe, il n'est pas
  calculé.
- **Score global** = moyenne des scores des axes calculés (chaque axe pèse autant, quel que soit son nombre de
  réponses).
- **Niveau** selon le score global : Initial (moins de 20), Réactif (20 à moins de 40), Structuré (40 à moins de 60),
  Piloté (60 à moins de 80), Exemplaire (80 et plus).
- **Priorités** : les axes sous 60, du plus faible au moins faible (à égalité, dans l'ordre du questionnaire), trois
  au plus.
- **Évolution** : comparaison à l'évaluation précédente de la même entreprise (nom comparé sans tenir compte des
  majuscules ni des espaces répétés), la plus récente par date d'évaluation, puis de saisie.

Ces scores sont déclaratifs : ils disent comment l'entreprise se voit, pas ce que mesurent ses données. Le
pré-diagnostic les met côte à côte.

**À distance.** Le questionnaire peut être envoyé en un fichier HTML autonome, qui s'ouvre sans connexion et ne
transmet rien de lui-même. Il calcule le même résultat que ci-dessus et rend un **code de réponses** que le répondant
renvoie par e-mail : `KOOB1.<données>.<contrôle>.FIN`, où les données sont les lignes `e=` (entreprise), `r=`
(répondant), `d=` (date), `n=` (notes `D1:3,P2:0,…`) et `c=` (commentaire), encodées comme dans une URL, en UTF-8 puis
en Base64 « URL », et le contrôle le CRC-32 des données. À l'import, koob retrouve le code dans l'e-mail (lignes
coupées et citations « > » comprises), refuse un code dont le contrôle ne correspond plus, valide les notes comme une
saisie à l'écran et refait le calcul. Un code déjà importé (même entreprise, répondant, date, notes et commentaire)
ne crée pas de doublon.

### Pré-diagnostic

Une page à laisser au dirigeant avant la démonstration, sans calcul nouveau : elle reprend, avec les réglages du
tableau de bord, la trésorerie libérée et le gain annuel (section 6), le stock dormant et sa part dans la valeur du
stock, le nombre de références en rupture sur la période et le taux de service observé, les références menacées
aujourd'hui (lignes urgentes de la proposition de commandes), la part des références qui font 80 % de la valeur
consommée (premier point de la courbe de Pareto qui atteint 80 %), le surstock et sa part du stock, les références à
paramètres modifiés, le taux de livraisons à l'heure pondéré par le nombre de livraisons de chaque fournisseur, la
note de qualité des données, la matrice ABC/XYZ (stock et surstock par case) et la dernière auto-évaluation.

### Proposition d'accompagnement et retour sur investissement

La proposition reprend les chiffres du pré-diagnostic et chiffre les prestations retenues.

- **Coût d'une prestation** = jours × tarif journalier + forfait mensuel × nombre de mois. Coût total = somme des
  prestations retenues (30 au plus).
- **Gain retenu** = gain annuel (section 6) × taux de réalisation (50 % par défaut), car tout le potentiel ne se
  réalise pas. La trésorerie retenue suit la même règle.
- **Gains cumulés au mois k** = max(0, k − délai de démarrage) × gain retenu / 12 : rien pendant le délai (3 mois par
  défaut), puis un douzième par mois.
- **Coûts cumulés au mois k** = somme des parts ponctuelles (jours × tarif, dues dès le départ) + forfait mensuel ×
  min(k, nombre de mois).
- **Mois de retour** = premier mois où les gains cumulés, positifs, atteignent les coûts cumulés (dès le mois 0 sans
  coût), cherché jusqu'à 120 mois ou à l'horizon s'il est plus long ; au-delà, il n'est pas annoncé.
- **À l'horizon** (36 mois par défaut) : gain net = gains cumulés − coûts cumulés ; multiple = gains cumulés / coûts
  cumulés (non calculé sans coût).
- **Couverture par la trésorerie** = trésorerie retenue / coût total (non calculée sans coût).

La trésorerie libérée n'est pas ajoutée aux gains : c'est un montant de bilan, dont le coût de possession est déjà
compté dans le gain annuel. Elle est montrée à côté, pour dire combien de fois elle paie l'accompagnement.

### Suivi d'accompagnement

Le suivi mensuel mesure l'accompagnement sur l'historique des imports (indicateurs calculés avec les paramètres par
défaut, donc comparables d'un mois à l'autre) : valeur du stock, surstock et stock dormant, à faire baisser ; service
obtenu, à faire monter.

- **Référence** : relevé des quatre indicateurs au départ, figé dans l'engagement. Par défaut, le dernier import ; elle
  se corrige d'après les chiffres du client si l'accompagnement a commencé avant koob.
- **Cibles proposées** (modifiables) : valeur du stock = référence − trésorerie libérable du dernier import × taux de
  réalisation de la proposition (50 % par défaut) ; surstock = référence × (1 − taux) ; dormant = référence ×
  (1 − taux / 2) ; service = référence + 2 points, entre 95 % et 99 %. Un indicateur sans cible n'est pas suivi.
- **Série** : la référence, puis chaque import dont les données sont postérieures à sa date ; **actuel** = le dernier.
- **Avancement** = (référence − actuel) / (référence − cible) pour un indicateur à faire baisser, (actuel − référence)
  / (cible − référence) pour le service : 0 au départ, 1 à la cible, négatif si l'indicateur s'est dégradé. Il n'est
  pas mesurable si une valeur manque ou si la cible n'améliore pas la référence.
- **Attendu** = jours écoulés du début à la date des dernières données / jours du début à la fin (début + durée en
  mois, six par défaut), borné entre 0 et 1 : la trajectoire attendue est linéaire.
- **Statut** : atteint si l'avancement vaut 1 ou plus ; dans la trajectoire s'il est au moins égal à l'attendu
  − 10 points ; en retard sur la trajectoire sinon.
- **Mois en cours** = mois écoulés du début à la date des dernières données + 1, borné à la durée (0 avant le début).

Le compte rendu de chaque revue (faits marquants, lecture du consultant, cinq priorités au plus, prochaine revue) est
gardé par mois. Les faits marquants peuvent être préremplis avec ce que koob a daté dans le mois : actions closes,
décisions appliquées, fiches A3 modifiées, données reçues.

### Portefeuille clients

Le portefeuille réunit, dans le navigateur du consultant, une **fiche de suivi** par accompagnement : client, début,
fin (début + durée en mois, ramenée au dernier jour du mois si besoin), mois en cours, date des données, objectifs et
leur statut (voir ci-dessus), dernier compte rendu, prochaine revue, actions ouvertes et en retard, forfait mensuel.
La fiche ne contient aucune donnée article. Elle s'ajoute depuis la page de suivi et se met à jour à chaque visite ;
un client qui tient koob sur son poste l'exporte en JSON pour l'envoyer. À l'import, chaque champ est vérifié en liste
blanche (dates, nombres finis, statuts connus, textes bornés) et le lien d'accès éventuel est retiré.

- **Actif** : la fin n'est pas passée.
- **Revenu mensuel récurrent** = somme des forfaits des clients actifs ; **à renouveler** = la même somme pour ceux
  dont la fin tombe sous soixante jours.
- **À faire**, par gravité (3 la plus forte) : revue dépassée (3) ; revue sous sept jours, accompagnement terminé,
  renouvellement sous soixante jours, données de plus de quarante-cinq jours, objectifs en retard sur la trajectoire
  (2) ; prochaine revue à fixer, actions en retard (1). Seules les gravités 2 et 3 figurent dans la liste « À faire ».
- **Ordre des clients** : somme des gravités décroissante, puis prochaine revue la plus proche, puis nom.

### Cas client anonymisé

La fiche « cas client » montre le résultat d'un accompagnement à un prospect, sans trahir le client. Elle compare la
référence de départ de l'engagement au dernier relevé du suivi.

- **Profil** : secteur et classe d'effectif (moins de 10, 10 à 49, 50 à 249, 250 à 4 999, 5 000 salariés et plus) à
  la place du nom ; durée = mois en cours du suivi.
- **Montants** arrondis à deux chiffres significatifs (2 375 132 € → 2,4 M€), ou retirés : seules les proportions
  restent.
- **Écart** = (après − avant) / avant, arrondi au pour cent, pour la valeur du stock, le surstock et le stock dormant
  (un progrès est une baisse) ; **service** en pour cent entiers et en points entiers d'écart.
- **Trésorerie libérée** = baisse de la valeur du stock, arrondie de même ; absente sans baisse.
- **Titre proposé** : deux progrès, la valeur du stock et le service d'abord, puis le plus net des autres ; jamais un
  recul.
- **Relecture** : chaque texte est comparé à la liste des noms à ne jamais citer (le nom du client par défaut), sans
  casse ni accent et sur des mots entiers ; tant qu'un nom est trouvé, l'impression, la diapositive et la copie sont
  bloquées.

### Gemba walk

La tournée terrain est préparée sur l'analyse du site choisi (par défaut, celui qui porte le plus de valeur de stock).
Pour chaque motif, dans cet ordre, koob retient les premiers articles pas encore choisis :

- **Surstock** (4) : surstock en valeur le plus fort, hors dormants ;
- **Stock dormant** (3) : valeur de stock (stock × prix) la plus forte ;
- **Ruptures observées** (3) : disponibilité observée sous 95 %, classe A d'abord, puis la disponibilité la plus basse ;
- **Emplacement à revoir** (2) : article consommé dont l'emplacement actuel (lu dans le nom du magasin, avec les mêmes
  mots que l'écran d'implantation) n'est pas l'emplacement recommandé, plus forte valeur consommée d'abord ;
- **Contrôle d'exactitude** (2) : articles de classe A de plus forte valeur de stock.

Un article garde aussi les autres motifs qui le concernent (le contrôle seulement s'il a été choisi pour cela). La
tournée suit l'ordre des magasins, puis des codes.

- **Écart** = stock constaté − stock théorique (stock final des données) ; **stock exact** si |écart| ≤ 2 % du
  théorique (un théorique nul doit être constaté nul).
- **Exactitude des stocks** = articles exacts / articles comptés.
- **Valeur des écarts** = Σ |écart| × prix ; **écart net** = Σ écart × prix.
- Un constat devient une action du plan (rituel « Gemba walk », échéance à huit jours), avec l'écart et le motif de
  visite en commentaire.

### Prospects

Chaque prospect suit les étapes de la vente : premier contact, estimation envoyée, rendez-vous pris, démonstration
faite, proposition remise, puis signé ou perdu. Chaque changement d'étape est daté.

- **Montant en jeu** = somme des montants estimés des prospects en cours (ni signés ni perdus).
- **Montant pondéré** = Σ montant × probabilité de l'étape : 5 % au premier contact, 10 % estimation envoyée, 20 %
  rendez-vous pris, 35 % démonstration faite, 50 % proposition remise.
- **Taux de transformation** = signés / (signés + perdus) ; **délai de signature** = jours moyens de la création à
  l'entrée en « signé », pour les prospects suivis avant leur signature.
- **À relancer** : prospect en cours dont la relance datée est arrivée, ou, sans relance datée, resté plus de 21 jours
  à la même étape.
- **Préremplissage** : entreprise et contact de la proposition, du pré-diagnostic ou de l'estimation de ce navigateur ;
  montant = Σ (jours × tarif journalier + forfait mensuel × mois) des prestations retenues dans la proposition.

### Compte rendu de démonstration

Le compte rendu se remplit à la sortie de la démonstration. Il devient un e-mail de suite, en texte brut :

- **Chiffres clés**, au choix, tirés de l'analyse des données chargées : valeur du stock, surstock (et nombre
  d'articles), stock dormant (et nombre d'articles), trésorerie libérable, gain annuel estimé, taux de service
  observé, articles en rupture sur la période. Par défaut : valeur du stock, surstock, trésorerie, service.
- **Rubriques** : ce qui a fait réagir, priorités, questions et réponses (une idée par ligne, les puces saisies sont
  retirées), prochaine étape et sa date ; une rubrique vide n'apparaît pas.
- L'e-mail est copié ou ouvert dans la messagerie de l'utilisateur, sans destinataire : rien ne part seul.
- **Prospect** : l'étape passe à « démonstration faite » si elle était avant (jamais en arrière, jamais pour un
  prospect signé ou perdu) ; la suite devient la prochaine action, sa date la relance ; les notes reçoivent la date,
  les participants et les trois premières réactions.

### Lettre de mission

La lettre reprend les prestations cochées de la proposition, au tarif journalier de celle-ci :

- **Montant d'une prestation** = jours × tarif journalier + forfait mensuel × mois (mois entiers) ; total HT = somme ;
  TVA = total HT × taux (20 % par défaut) ; TTC = HT + TVA. Montants arrondis au centime.
- **Échéancier HT** : acompte à la signature = part des journées (30 % par défaut) × total des journées ; solde des
  journées = total des journées − acompte ; mensualité du mois *m* = somme des forfaits dont la durée est d'au moins
  *m* mois. La somme des échéances vaut le total HT ; une échéance nulle n'apparaît pas.
- **Durée** = le plus long des forfaits, en mois, ou le délai de réalisation des journées (3 mois par défaut) s'il
  est plus long. **Date de fin** = la veille du même jour, autant de mois après le début (début le 15 janvier,
  six mois : fin le 14 juillet) ; si ce jour n'existe pas dans le mois d'arrivée, le dernier jour du mois (31 janvier
  plus un mois : 28 ou 29 février). Sans date de début, la lettre indique la durée à compter de la signature.
- Les clauses proposées (contexte, engagements des deux parties, données et confidentialité, résiliation) se
  modifient ; une clause vidée est retirée et les articles sont renumérotés. C'est un modèle, à faire relire.

### Audit 5S du bord de ligne

L'audit se mène pendant le gemba walk, une zone à la fois (poste, ligne, magasin). Vingt critères, quatre par
pilier (trier, ranger, nettoyer, standardiser, maintenir), sont notés de 0 (absent) à 4 (toujours) ; un critère
sans objet pour la zone n'est pas noté.

- **Score d'un pilier** = somme des notes / (4 × nombre de critères notés du pilier) × 100 ; un pilier sans note n'a
  pas de score. **Score global** = même calcul sur tous les critères notés (et non la moyenne des piliers : un pilier
  dont un seul critère est noté ne pèse pas autant qu'un pilier complet). Arrondis au dixième.
- **Niveau** : à lancer sous 40, engagé de 40 à moins de 60, établi de 60 à moins de 80, exemplaire à partir de 80.
- **Avant/après** : pour une zone (nom comparé sans casse ni espaces en trop), premier et dernier audit par date ;
  écart = score du dernier − score du premier, en points, global et par pilier. La liste des zones montre d'abord
  les plus faibles.
- **Critères à améliorer** : ceux notés 0 ou 1 au dernier audit. Chacun peut devenir une action du plan (rituel
  gemba, échéance à 14 jours, constat de l'audit en commentaire), une seule fois.
- La photo est réduite dans le navigateur (640 px au plus, JPEG) et gardée avec l'audit ; rien ne quitte le poste.

---

## 8. Hypothèses et limites connues

Ces limites sont celles de la plupart des outils de paramétrage. Elles sont listées pour savoir où les chiffres sont
solides et où ils demandent un regard d'expert.

**Sur la demande**

1. **La consommation passée tient lieu de demande.** Les ruptures passées ont censuré la demande réelle, et les
   consommations exceptionnelles (prototypes, rebuts, inventaires mal classés en consommation) sont prises telles
   quelles. Pas de prévision : la cible suppose que l'avenir ressemble à la période analysée. Pour un volume en
   croissance, utiliser un scénario de projection.
2. **Loi normale et jours indépendants.** Le stock de sécurité suppose une demande normale et des jours
   indépendants (`σ jour = σ maille / √(jours par maille)`). C'est raisonnable pour les articles X et la plupart
   des Y. Pour les demandes intermittentes ou erratiques (signalées « demande irrégulière »), la loi normale
   sous-estime en général le risque : pour eux, le stock de sécurité est au moins le quantile empirique de la demande
   observée sur un délai (§3). Les prévisions dédiées (Croston, SBA, lois de Poisson composées) **ne sont pas
   implémentées** ; la simulation (§4) permet de vérifier le service obtenu.
3. **Pas de saisonnalité ni de tendance** dans le calcul de la cible : une saisonnalité marquée gonfle `σ` (et donc
   le stock de sécurité) au lieu d'être anticipée.

**Sur l'approvisionnement**

4. **Délai aléatoire seulement avec les réceptions.** Sans fichier de réceptions de commandes d'achat, le délai est
   supposé fixe et le stock de sécurité est sous-estimé pour les fournisseurs peu fiables. Avec les réceptions, la
   variabilité du délai entre dans le stock de sécurité, mais la simulation rejoue le délai moyen. Les délais
   absents de l'extraction prennent la valeur par défaut, signalée article par article.
5. **Contraintes de lot partielles** : le minimum et le multiple de commande sont appliqués s'ils figurent dans
   l'extraction des articles (et la palette dans la proposition de commandes) ; la capacité de production, les remises
   sur quantité et le franco de port par fournisseur ne le sont pas. Sans ces deux colonnes, la taille de lot cible peut être inapplicable telle quelle.
6. **Coûts uniques** : un taux de possession et un coût de passation pour tous les articles, sans coût
   d'obsolescence propre ni coût de rupture.

**Sur la mesure des gains**

7. **Calage et test sur la même période.** Les paramètres sont calculés sur l'historique et la simulation rejoue ce
   même historique : c'est une vérification de cohérence, pas une validation prédictive. Le gain réellement obtenu
   se mesure après application (module de mesure des gains réalisés).
8. **Simulation idéale côté fournisseur et côté exécution** : livraisons à l'heure, quantité exacte, paramètres
   appliqués à la lettre. Les gains sont un **potentiel**, pas un engagement.
9. **Le surstock est une photo** à la date du stock final.
10. **Jours fériés nationaux seulement** : les fériés régionaux et les fermetures se saisissent à la main ; le délai
    reste converti en jours ouvrés par le rapport 5/7.

**Sur le réseau**

11. La mutualisation est un calcul de formule (sans simulation), avec Wilson pour tous les articles ; koob chiffre
    la part stock, surface et coûts de gestion des choix de réseau, mais **ne remplace pas un outil d'optimisation
    de transport**.

---

## 9. Où regarder dans le code

| Calcul | Classe |
|---|---|
| Reconstitution du stock, mailles, CV, ADI | `domaine/service/HistoriqueArticle.java` |
| ABC, XYZ, cible, simulation, gains | `domaine/service/ServiceAnalyse.java` |
| Quantile de la loi normale | `domaine/service/LoiNormale.java` |
| Mutualisation, diagnostic multi-sites | `domaine/service/ServiceReseau.java` |
| Surfaces | `domaine/service/Dimensionneur.java` |
| Décisions, mesure des gains réalisés | `domaine/service/ServiceDecisions.java` |
| Rééchelonnement des commandes ouvertes | `domaine/service/ServiceEchelonnement.java` |
| Proposition de commandes | `domaine/service/ServicePropositionCommandes.java` |
| Arbitrage taux de service / stock | `domaine/service/ServiceArbitrage.java` |
| Évolution d'une analyse à l'autre | `domaine/service/ComparaisonAnalyses.java` |
| Fiabilité fournisseurs | `domaine/service/ServiceFiabiliteFournisseurs.java` |
| Prévision et contrôle a posteriori | `domaine/service/ServicePrevision.java` |
| Plan d'actions, retards, tenue des échéances | `domaine/service/ServicePlanActions.java` |
| Estimation express sans extraction | `domaine/service/ServiceEstimation.java` |
| Auto-évaluation de maturité : scores, niveau, priorités | `domaine/service/ServiceMaturite.java` |
| Code de réponses du questionnaire à distance | `domaine/modele/maturite/CodeReponses.java` |
| Proposition d'accompagnement : coût, retour sur investissement | `domaine/service/ServiceProposition.java` |
| Valeurs par défaut | `domaine/modele/analyse/ParametresAnalyse.java` |

Les tests unitaires (`src/test/java/com/koob/domaine/service/`) vérifient ces formules sur des cas calculables à la
main, notamment `ServiceAnalyseTest` : quantité économique, stock de sécurité, cohérence des grandeurs
intermédiaires, simulation sans rupture sur une demande régulière, ruptures détectées sur un pic de demande.
