package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.CleArticle;
import com.koob.domaine.modele.analyse.FluxJournalier;
import com.koob.domaine.modele.cube.EtatEntrepot;
import com.koob.domaine.modele.qualite.ArticleConcerne;
import com.koob.domaine.modele.qualite.ControleQualite;
import com.koob.domaine.modele.qualite.Gravite;
import com.koob.domaine.modele.qualite.RapportQualite;
import com.koob.domaine.modele.qualite.RapportQualite.Niveau;
import com.koob.domaine.port.entrant.ControlerQualite;
import com.koob.domaine.port.sortant.EntrepotCube;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Contrôle les données chargées avant qu'on en présente les chiffres : prix, stocks, délais, cohérence des
 * mouvements avec le stock final, période couverte. Chaque anomalie dit ce qu'elle fausse dans l'analyse et ce qu'il
 * faut corriger dans l'ERP, avec la liste des articles concernés.
 */
public final class ServiceQualite implements ControlerQualite {

    /** Délai d'approvisionnement au-delà duquel on soupçonne une erreur de saisie (unité, zéro de trop). */
    static final int DELAI_MAX_PLAUSIBLE = 365;
    /** En dessous de cette part d'articles sains, les chiffres sont jugés insuffisants. */
    static final int SCORE_A_VERIFIER = 70;
    /** À partir de cette part d'articles sains (et sans anomalie de l'extraction), les chiffres sont fiables. */
    static final int SCORE_FIABLE = 90;
    private static final int JOURS_MINIMUM = 180;
    private static final int JOURS_ANNEE = 350;   // une année d'extraction, aux jours fériés près

    private final EntrepotCube entrepot;

    public ServiceQualite(EntrepotCube entrepot) {
        this.entrepot = entrepot;
    }

    /** Ce que les mouvements disent d'un article : volumes et stock reconstitué le plus bas. */
    private static final class Bilan {
        int nbJours;
        double totalNet;
        double cumul;
        double cumulMin;
        double consommation;
        double recu;
    }

    /** Contrôle article par article : sa définition, et comment il repère et décrit un article en anomalie. */
    private record Regle(String code, Gravite gravite, String titre, String effet, String correction,
                         Function<Constat, String> detail) {
    }

    /** Un article et le bilan de ses mouvements (vide s'il n'en a aucun). */
    private record Constat(Article article, Bilan bilan) {
        Double stock() {
            return article.stockActuel() == null ? null : article.stockActuel().doubleValue();
        }

        double valeur() {
            Double stock = stock();
            return stock == null || stock <= 0 ? 0 : stock * article.prixUnitaire().doubleValue();
        }
    }

    private static final List<Regle> REGLES = List.of(
            new Regle("PRIX_NUL", Gravite.CRITIQUE, "Prix unitaire à zéro",
                    "Le stock et la consommation de ces articles ne sont pas valorisés : ils sortent du classement ABC "
                            + "par valeur, et le surstock comme les gains sont sous-estimés.",
                    "Renseigner le prix standard ou le prix moyen pondéré dans la fiche article de l'ERP, ou vérifier "
                            + "la colonne de prix (et l'unité de prix) dans le mapping.",
                    c -> c.article.prixUnitaire().signum() == 0 ? "prix 0 €" : null),
            new Regle("STOCK_NEGATIF", Gravite.CRITIQUE, "Stock final négatif",
                    "Un stock physique ne peut pas être négatif : la couverture et le surstock de ces articles sont faux.",
                    "Régulariser les sorties non saisies ou les réceptions en retard dans l'ERP (inventaire), ou "
                            + "vérifier que le stock extrait est le stock total et non un stock disponible.",
                    c -> c.stock() != null && c.stock() < 0 ? "stock de " + quantite(c.stock()) + " " + unite(c) : null),
            new Regle("HISTORIQUE_INCOHERENT", Gravite.IMPORTANTE, "Mouvements incohérents avec le stock final",
                    "En remontant les mouvements depuis le stock final, le stock passe sous zéro : des entrées manquent "
                            + "dans l'extraction, ou le stock final n'est pas celui du dernier jour. Le stock moyen et "
                            + "les ruptures de ces articles sont faussés.",
                    "Vérifier que l'extraction des mouvements couvre tous les types d'entrée (réceptions, retours, "
                            + "transferts, inventaires) et que le stock final est daté du dernier jour de mouvements.",
                    c -> {
                        Double stock = c.stock();
                        if (stock == null || stock < 0 || c.bilan.nbJours == 0) {
                            return null;
                        }
                        double plusBas = stock - c.bilan.totalNet + c.bilan.cumulMin;
                        double tolerance = 1e-6 * Math.max(1, Math.abs(stock));
                        return plusBas < -tolerance
                                ? "stock reconstitué au plus bas : " + quantite(plusBas) + " " + unite(c) : null;
                    }),
            new Regle("STOCK_ABSENT", Gravite.IMPORTANTE, "Stock final absent",
                    "koob reconstitue le stock en supposant que son point le plus bas était zéro : le stock moyen et le "
                            + "surstock de ces articles sont des estimations prudentes.",
                    "Ajouter le stock à la date de fin de l'extraction dans le fichier articles (colonne de stock "
                            + "du mapping).",
                    c -> c.stock() == null ? "stock non renseigné" : null),
            new Regle("DELAI_ABSENT", Gravite.IMPORTANTE, "Délai d'approvisionnement absent",
                    "Le stock de sécurité cible de ces articles est calculé avec le délai par défaut des paramètres, "
                            + "qui peut être loin de la réalité.",
                    "Renseigner le délai de livraison prévisionnel (ou le délai de fabrication) dans la fiche article "
                            + "de l'ERP, ou importer les réceptions d'achat pour mesurer les délais réels.",
                    c -> c.article.delaiJours() == null ? "délai non renseigné" : null),
            new Regle("DELAI_ABERRANT", Gravite.IMPORTANTE, "Délai d'approvisionnement improbable",
                    "Un délai nul annule le stock de sécurité ; un délai de plus d'un an le gonfle démesurément.",
                    "Vérifier l'unité du délai dans l'ERP (jours, semaines, jours ouvrés) et corriger la fiche article.",
                    c -> {
                        Integer delai = c.article.delaiJours();
                        return delai != null && (delai == 0 || delai > DELAI_MAX_PLAUSIBLE)
                                ? "délai de " + delai + " j" : null;
                    }),
            new Regle("SANS_MOUVEMENT", Gravite.INFORMATION, "Stock sans aucun mouvement",
                    "Ces articles ont du stock mais aucun mouvement sur la période : koob les classe en stock dormant. "
                            + "C'est juste s'ils dorment vraiment, faux si leurs mouvements n'ont pas été extraits.",
                    "Confirmer qu'il s'agit bien de stock dormant (sinon élargir l'extraction des mouvements à leur "
                            + "magasin ou à leurs types de mouvement), puis décider : écouler, déprécier ou rebuter.",
                    c -> c.bilan.nbJours == 0 && c.stock() != null && c.stock() > 0
                            ? "stock de " + quantite(c.stock()) + " " + unite(c) + ", aucun mouvement" : null),
            new Regle("PARAMETRES_ERP_ABSENTS", Gravite.INFORMATION, "Paramètres de gestion de l'ERP absents",
                    "Sans le stock de sécurité ni la taille de lot actuels, koob ne peut pas montrer l'écart entre "
                            + "les paramètres de l'ERP et les cibles : seules les cibles sont proposées.",
                    "Ajouter le stock de sécurité et la taille de lot (ou lot fixe, lot minimum) au fichier articles.",
                    c -> c.article.stockSecurite() == null && c.article.tailleLot() == null
                            ? "ni stock de sécurité, ni taille de lot" : null),
            new Regle("FAMILLE_ABSENTE", Gravite.INFORMATION, "Famille absente",
                    "Ces articles sont regroupés sous « sans famille » dans les synthèses par famille.",
                    "Renseigner le groupe de marchandises (ou la famille statistique) dans la fiche article.",
                    c -> vide(c.article.famille()) ? "famille non renseignée" : null),
            new Regle("DESCRIPTION_ABSENTE", Gravite.INFORMATION, "Désignation ou unité absente",
                    "Les listes et les exports sont plus difficiles à lire et à vérifier avec l'ERP.",
                    "Ajouter la désignation et l'unité de base au fichier articles.",
                    c -> vide(c.article.designation()) && vide(c.article.unite()) ? "ni désignation, ni unité"
                            : vide(c.article.designation()) ? "désignation absente"
                            : vide(c.article.unite()) ? "unité absente" : null));

    private static final int NB_CONTROLES_GLOBAUX = 3;

    @Override
    public RapportQualite controler(int maxArticles) {
        List<Article> articles = entrepot.articles();
        if (articles.isEmpty()) {
            return new RapportQualite(0, Niveau.VIDE, 0, 0, 0, null, null, List.of(),
                    REGLES.size() + NB_CONTROLES_GLOBAUX);
        }
        EtatEntrepot etat = entrepot.etat();
        Map<CleArticle, Bilan> bilans = bilans();

        List<ControleQualite> controles = new ArrayList<>(controlesGlobaux(etat, bilans));
        Set<CleArticle> enDefaut = new HashSet<>();
        double valeurTotale = 0;
        Map<Regle, List<ArticleConcerne>> touches = new LinkedHashMap<>();
        for (Article article : articles) {
            Constat constat = new Constat(article, bilans.getOrDefault(article.cle(), new Bilan()));
            valeurTotale += constat.valeur();
            for (Regle regle : REGLES) {
                String detail = regle.detail.apply(constat);
                if (detail != null) {
                    touches.computeIfAbsent(regle, r -> new ArrayList<>()).add(new ArticleConcerne(article.code(),
                            article.site(), article.designation(), detail, constat.valeur()));
                    if (regle.gravite != Gravite.INFORMATION) {
                        enDefaut.add(article.cle());
                    }
                }
            }
        }
        touches.forEach((regle, liste) -> {
            liste.sort(Comparator.comparingDouble(ArticleConcerne::valeurStock).reversed()
                    .thenComparing(ArticleConcerne::code).thenComparing(ArticleConcerne::site));
            controles.add(new ControleQualite(regle.code, regle.gravite, false, regle.titre, regle.effet,
                    regle.correction, liste.size(), liste.stream().mapToDouble(ArticleConcerne::valeurStock).sum(),
                    liste.subList(0, Math.min(Math.max(maxArticles, 0), liste.size()))));
        });
        // Du plus grave au moins grave ; à gravité égale, l'extraction entière d'abord, puis les plus répandus.
        controles.sort(Comparator.comparing(ControleQualite::gravite)
                .thenComparing(c -> !c.global())
                .thenComparing(Comparator.comparingInt(ControleQualite::nbArticles).reversed()));

        int sains = articles.size() - enDefaut.size();
        int score = (int) Math.floor(100.0 * sains / articles.size());
        return new RapportQualite(score, niveau(score, controles), articles.size(), sains, valeurTotale,
                etat.premiereDate(), etat.derniereDate(), controles, REGLES.size() + NB_CONTROLES_GLOBAUX);
    }

    private Map<CleArticle, Bilan> bilans() {
        Map<CleArticle, Bilan> bilans = new HashMap<>();
        entrepot.parcourirFluxJournaliers((FluxJournalier f) -> {
            Bilan b = bilans.computeIfAbsent(f.article(), cle -> new Bilan());
            b.nbJours++;
            b.totalNet += f.net();
            b.cumul += f.net();
            b.cumulMin = Math.min(b.cumulMin, b.cumul);
            b.consommation += f.consommation();
            b.recu += f.recu();
        });
        return bilans;
    }

    private static List<ControleQualite> controlesGlobaux(EtatEntrepot etat, Map<CleArticle, Bilan> bilans) {
        List<ControleQualite> controles = new ArrayList<>();
        if (etat.premiereDate() == null || bilans.isEmpty()) {
            controles.add(global("AUCUN_MOUVEMENT", Gravite.CRITIQUE, "Aucun mouvement de stock",
                    "Sans mouvement, koob ne peut mesurer ni la consommation, ni la variabilité, ni le stock moyen : "
                            + "toute l'analyse repose sur le stock final.",
                    "Vérifier le fichier des mouvements et son mapping (dates, quantités, types de mouvement)."));
            return controles;
        }
        long jours = ChronoUnit.DAYS.between(etat.premiereDate(), etat.derniereDate()) + 1;
        if (jours < JOURS_ANNEE) {
            controles.add(global("PERIODE_COURTE", jours < JOURS_MINIMUM ? Gravite.IMPORTANTE : Gravite.INFORMATION,
                    "Historique de " + jours + " jours",
                    jours < JOURS_MINIMUM
                            ? "Moins de six mois de mouvements : la variabilité de la demande (classes XYZ) et les "
                            + "articles à rotation lente sont mal mesurés."
                            : "Moins d'un an de mouvements : la saisonnalité n'est pas entièrement captée.",
                    "Extraire douze mois de mouvements au moins, idéalement vingt-quatre."));
        }
        if (bilans.values().stream().noneMatch(b -> b.consommation > 0)) {
            controles.add(global("SANS_CONSOMMATION", Gravite.CRITIQUE, "Aucune consommation ni vente",
                    "Aucun mouvement n'est reconnu comme une consommation ou une vente : tous les articles paraissent "
                            + "dormants et le classement ABC est vide.",
                    "Vérifier dans le mapping la correspondance des types de mouvement (sorties pour consommation, "
                            + "ventes) et la convention de signe des quantités."));
        } else if (bilans.values().stream().noneMatch(b -> b.recu > 0)) {
            controles.add(global("SANS_RECEPTION", Gravite.IMPORTANTE, "Aucune réception",
                    "Aucun mouvement n'est reconnu comme une réception : le stock reconstitué descend sans jamais "
                            + "remonter, et le nombre de commandes passées n'est pas mesuré.",
                    "Ajouter les entrées en stock à l'extraction des mouvements, ou corriger dans le mapping la "
                            + "correspondance des types de mouvement de réception."));
        }
        return controles;
    }

    private static ControleQualite global(String code, Gravite gravite, String titre, String effet, String correction) {
        return new ControleQualite(code, gravite, true, titre, effet, correction, 0, 0, List.of());
    }

    private static Niveau niveau(int score, List<ControleQualite> controles) {
        Set<Gravite> globales = EnumSet.noneOf(Gravite.class);
        controles.stream().filter(ControleQualite::global).forEach(c -> globales.add(c.gravite()));
        if (globales.contains(Gravite.CRITIQUE) || score < SCORE_A_VERIFIER) {
            return Niveau.INSUFFISANT;
        }
        if (globales.contains(Gravite.IMPORTANTE) || score < SCORE_FIABLE) {
            return Niveau.A_VERIFIER;
        }
        return Niveau.FIABLE;
    }

    private static boolean vide(String texte) {
        return texte == null || texte.isBlank();
    }

    private static String unite(Constat c) {
        return vide(c.article.unite()) ? "u" : c.article.unite();
    }

    private static String quantite(double v) {
        NumberFormat format = NumberFormat.getNumberInstance(Locale.FRANCE);
        format.setMaximumFractionDigits(Math.abs(v) >= 100 ? 0 : 2);
        return format.format(BigDecimal.valueOf(v));
    }
}
