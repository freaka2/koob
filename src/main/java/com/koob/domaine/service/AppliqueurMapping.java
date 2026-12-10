package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.Extraction;
import com.koob.domaine.modele.ExtractionInvalideException;
import com.koob.domaine.modele.MouvementStock;
import com.koob.domaine.modele.Rejet;
import com.koob.domaine.modele.Tableau;
import com.koob.domaine.modele.TypeMouvement;
import com.koob.domaine.modele.mapping.ChampCible;
import com.koob.domaine.modele.mapping.Mapping;
import com.koob.domaine.modele.mapping.SourceChamp;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.function.Function;

/** Traduit des tableaux bruts en articles et mouvements du modèle interne, selon un mapping. */
final class AppliqueurMapping {

    private final Mapping mapping;
    private final Map<String, String> valeurs = new HashMap<>();
    private final Map<String, LocalDate> dates = new HashMap<>();
    private final Map<BigDecimal, BigDecimal> quantites = new HashMap<>();

    AppliqueurMapping(Mapping mapping) {
        List<String> anomalies = mapping.anomalies();
        if (!anomalies.isEmpty()) {
            throw new ExtractionInvalideException("Le mapping « " + mapping.libelle() + " » est incomplet : "
                    + String.join(" ; ", anomalies));
        }
        this.mapping = mapping;
    }

    /** Traduction complète, en mémoire : pour les petits volumes et les tests. */
    Extraction appliquer(Tableau articles, Tableau mouvements) {
        List<Rejet> rejets = new ArrayList<>();
        List<Article> listeArticles = articles(articles, rejets);
        List<MouvementStock> listeMouvements = new ArrayList<>();
        mouvements(mouvements, rejets).forEach(listeMouvements::add);
        return new Extraction(listeArticles, listeMouvements, rejets);
    }

    /** Articles traduits ; les lignes illisibles sont ajoutées aux rejets. */
    List<Article> articles(Tableau tableau, List<Rejet> rejets) {
        var code = lecteur(tableau, ChampCible.ARTICLE_CODE);
        var site = lecteur(tableau, ChampCible.ARTICLE_SITE);
        var designation = lecteur(tableau, ChampCible.ARTICLE_DESIGNATION);
        var unite = lecteur(tableau, ChampCible.ARTICLE_UNITE);
        var famille = lecteur(tableau, ChampCible.ARTICLE_FAMILLE);
        var prix = lecteur(tableau, ChampCible.ARTICLE_PRIX);
        var unitePrix = lecteur(tableau, ChampCible.ARTICLE_UNITE_PRIX);
        var stock = lecteur(tableau, ChampCible.ARTICLE_STOCK);
        var delai = lecteur(tableau, ChampCible.ARTICLE_DELAI);
        var stockSecurite = lecteur(tableau, ChampCible.ARTICLE_STOCK_SECURITE);
        var tailleLot = lecteur(tableau, ChampCible.ARTICLE_TAILLE_LOT);
        var qtePalette = lecteur(tableau, ChampCible.ARTICLE_QTE_PALETTE);
        var volume = lecteur(tableau, ChampCible.ARTICLE_VOLUME);
        var minimum = lecteur(tableau, ChampCible.ARTICLE_MINIMUM_COMMANDE);
        var multiple = lecteur(tableau, ChampCible.ARTICLE_MULTIPLE_COMMANDE);
        List<Article> articles = new ArrayList<>();
        for (Tableau.Ligne ligne : tableau.lignes()) {
            try {
                BigDecimal valeurPrix = Conversions.nombre(prix.apply(ligne), mapping.formatNombre());
                String texteUnitePrix = unitePrix.apply(ligne);
                if (!texteUnitePrix.isEmpty()) {
                    BigDecimal diviseur = Conversions.nombre(texteUnitePrix, mapping.formatNombre());
                    if (diviseur.signum() > 0) {
                        valeurPrix = valeurPrix.divide(diviseur, 6, RoundingMode.HALF_UP);
                    }
                }
                BigDecimal valeurDelai = nombreFacultatif(delai.apply(ligne));
                articles.add(new Article(codeArticle(code.apply(ligne)), site.apply(ligne),
                        videEnNull(designation.apply(ligne)), videEnNull(unite.apply(ligne)),
                        videEnNull(famille.apply(ligne)), valeurPrix,
                        nombreFacultatif(stock.apply(ligne)),
                        valeurDelai == null ? null : valeurDelai.setScale(0, RoundingMode.HALF_UP).intValueExact(),
                        nombreFacultatif(stockSecurite.apply(ligne)),
                        positifOuNull(nombreFacultatif(tailleLot.apply(ligne))),
                        nombreFacultatif(qtePalette.apply(ligne)), nombreFacultatif(volume.apply(ligne)),
                        nombreFacultatif(minimum.apply(ligne)), nombreFacultatif(multiple.apply(ligne))));
            } catch (IllegalArgumentException e) {
                rejets.add(new Rejet(tableau.nom(), ligne.numero(), motif(e)));
            }
        }
        return articles;
    }

    /**
     * Mouvements traduits au fil de leur parcours (un seul parcours possible, comme les lignes du tableau) : rien
     * n'est gardé en mémoire. Les lignes illisibles sont ajoutées aux rejets à mesure qu'elles sont rencontrées ;
     * les colonnes du mapping sont vérifiées dès l'appel.
     */
    Iterable<MouvementStock> mouvements(Tableau tableau, List<Rejet> rejets) {
        var code = lecteur(tableau, ChampCible.MOUVEMENT_ARTICLE);
        var site = lecteur(tableau, ChampCible.MOUVEMENT_SITE);
        var magasin = lecteur(tableau, ChampCible.MOUVEMENT_MAGASIN);
        var date = lecteur(tableau, ChampCible.MOUVEMENT_DATE);
        var type = lecteur(tableau, ChampCible.MOUVEMENT_TYPE);
        var quantite = lecteur(tableau, ChampCible.MOUVEMENT_QUANTITE);
        var sens = lecteur(tableau, ChampCible.MOUVEMENT_SENS);
        boolean deuxColonnes = mapping.source(ChampCible.MOUVEMENT_QUANTITE_SORTIE).isPresent();
        var sortie = lecteur(tableau, ChampCible.MOUVEMENT_QUANTITE_SORTIE);
        Function<Tableau.Ligne, MouvementStock> traduire = ligne -> {
            String codeOrigine = type.apply(ligne);
            TypeMouvement typeMouvement = mapping.typeDe(codeOrigine);
            BigDecimal q = deuxColonnes
                    ? nombreOuZero(quantite.apply(ligne)).subtract(nombreOuZero(sortie.apply(ligne)))
                    : signer(Conversions.nombre(quantite.apply(ligne), mapping.formatNombre()), typeMouvement, sens.apply(ligne));
            // Codes, sites, magasins et dates se répètent sur des millions de lignes : une seule instance de
            // chaque valeur.
            return new MouvementStock(unique(codeArticle(code.apply(ligne))), unique(site.apply(ligne)),
                    unique(videEnNull(magasin.apply(ligne))), dates.computeIfAbsent(date.apply(ligne),
                    d -> Conversions.date(d, mapping.formatDate())), typeMouvement, unique(videEnNull(codeOrigine)),
                    quantites.computeIfAbsent(q, v -> v));
        };
        return () -> new Iterator<>() {
            private final Iterator<Tableau.Ligne> lignes = tableau.lignes().iterator();
            private MouvementStock suivant;

            @Override
            public boolean hasNext() {
                while (suivant == null && lignes.hasNext()) {
                    // Hors du try : une erreur de lecture du fichier interrompt l'import, ce n'est pas un rejet.
                    Tableau.Ligne ligne = lignes.next();
                    try {
                        suivant = traduire.apply(ligne);
                    } catch (IllegalArgumentException | DateTimeParseException e) {
                        rejets.add(new Rejet(tableau.nom(), ligne.numero(), motif(e)));
                    }
                }
                return suivant != null;
            }

            @Override
            public MouvementStock next() {
                if (!hasNext()) {
                    throw new NoSuchElementException();
                }
                MouvementStock m = suivant;
                suivant = null;
                return m;
            }
        };
    }

    private BigDecimal nombreOuZero(String brut) {
        return brut == null || brut.isBlank() ? BigDecimal.ZERO : Conversions.nombre(brut, mapping.formatNombre());
    }

    private BigDecimal signer(BigDecimal quantite, TypeMouvement type, String sens) {
        return switch (mapping.conventionSigne()) {
            case SIGNEE -> quantite;
            case SELON_TYPE -> switch (type) {
                case RECEPTION -> quantite.abs();
                case CONSOMMATION, VENTE -> quantite.abs().negate();
                default -> quantite;
            };
            case SELON_SENS -> mapping.estEntreeSelonSens(sens) ? quantite.abs() : quantite.abs().negate();
        };
    }

    /** Lecture d'un champ sur une ligne : colonne du fichier, valeur fixe, ou chaîne vide si le champ n'est pas mappé. */
    private Function<Tableau.Ligne, String> lecteur(Tableau tableau, ChampCible champ) {
        SourceChamp source = mapping.source(champ).orElse(null);
        if (source == null) {
            return ligne -> "";
        }
        if (source.estFixe()) {
            String valeur = source.valeurFixe();
            return ligne -> valeur;
        }
        int index = tableau.colonne(source.colonne());
        if (index < 0) {
            throw new ExtractionInvalideException("Colonne « " + source.colonne() + " » (champ " + champ.libelle()
                    + ") introuvable dans " + tableau.nom() + ". Colonnes présentes : " + String.join(", ", tableau.entetes()));
        }
        return ligne -> ligne.valeur(index);
    }

    private String codeArticle(String brut) {
        String code = brut.strip();
        if (mapping.supprimerZerosCode() && code.matches("0+\\d+")) {
            code = code.replaceFirst("^0+(?=\\d)", "");
        }
        return code;
    }

    private static String motif(RuntimeException e) {
        if (e instanceof NumberFormatException) {
            return "Nombre illisible" + (e.getMessage() == null ? "" : " (" + e.getMessage() + ")");
        }
        return e.getMessage() == null ? "Ligne illisible" : e.getMessage();
    }

    private BigDecimal nombreFacultatif(String valeur) {
        return valeur == null || valeur.isBlank() ? null : Conversions.nombre(valeur, mapping.formatNombre());
    }

    /** Une taille de lot à zéro signifie « non paramétrée » dans la plupart des ERP. */
    private static BigDecimal positifOuNull(BigDecimal valeur) {
        return valeur == null || valeur.signum() <= 0 ? null : valeur;
    }

    private String unique(String valeur) {
        return valeur == null ? null : valeurs.computeIfAbsent(valeur, v -> v);
    }

    private static String videEnNull(String valeur) {
        return valeur == null || valeur.isBlank() ? null : valeur;
    }
}
