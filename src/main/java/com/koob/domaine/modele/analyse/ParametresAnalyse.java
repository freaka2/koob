package com.koob.domaine.modele.analyse;

import com.koob.domaine.modele.analyse.Parametrage.CritereAbc;
import com.koob.domaine.modele.analyse.Parametrage.CritereXyz;
import com.koob.domaine.modele.analyse.Parametrage.Emplacement;
import com.koob.domaine.modele.analyse.Parametrage.MailleTemps;
import com.koob.domaine.modele.analyse.Parametrage.MethodeLot;
import com.koob.domaine.modele.analyse.Parametrage.PolitiqueCible;
import com.koob.domaine.modele.analyse.Parametrage.Seuil;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tout ce que l'utilisateur peut régler dans l'analyse : ses classes ABC et XYZ, la période,
 * les paramètres économiques et la politique cible de chaque segment.
 *
 * @param tauxPossession   coût annuel de possession, en fraction de la valeur du stock (ex. 0,20)
 * @param coutCommande     coût de passation d'une commande ou d'un lancement, en euros
 * @param delaiDefautJours délai d'appro (jours calendaires) des articles qui n'en ont pas
 * @param politiques       politique par segment, clé = classe ABC + classe XYZ (ex. « AX »)
 * @param plancherEconomique la taille de lot cible ne descend jamais sous la quantité économique :
 *                           un réappro plus fréquent coûterait plus en commandes qu'il ne fait gagner en stock
 * @param tauxServiceArticles taux de service choisi pour un article précis, prioritaire sur celui de la politique
 *                           de son segment ; clé = {@link #cleArticle(String, String)}
 * @param aleaFournisseur   si des réceptions de commandes d'achat sont chargées, utiliser le délai réellement observé
 *                           et sa variabilité dans le stock de sécurité (nul = oui)
 * @param fournisseurs      périmètre : n'analyser que les articles dont le fournisseur principal (celui qui en a livré le
 *                           plus de lignes) est dans cette liste ; {@link #SANS_FOURNISSEUR} retient les articles sans
 *                           réception. Vide ou nul = tous les articles. Les classes ABC et XYZ restent celles de
 *                           l'ensemble du portefeuille : un périmètre ne reclasse pas ses articles.
 * @param calendrier        jours fériés et fermetures retirés des jours ouvrés (nul = samedis et dimanches seulement)
 * @param critereXyz        second axe de la matrice : régularité de la demande (défaut) ou tranches de prix unitaire ;
 *                          les bornes de {@link #classesXyz()} sont alors des coefficients de variation ou des euros
 * @param securiteEmpirique pour les articles à demande irrégulière, stock de sécurité au moins égal à celui que donne
 *                          la demande réellement observée sur un délai (quantile empirique) ; nul = non
 */
public record ParametresAnalyse(CritereAbc critere, List<Seuil> classesAbc, List<Seuil> classesXyz, MailleTemps maille,
                                LocalDate du, LocalDate au, double tauxPossession, double coutCommande,
                                int delaiDefautJours, Map<String, PolitiqueCible> politiques,
                                boolean plancherEconomique, Map<String, Double> tauxServiceArticles,
                                Boolean aleaFournisseur, List<String> fournisseurs, Calendrier calendrier,
                                Boolean securiteEmpirique, CritereXyz critereXyz) {

    /** Dans {@link #fournisseurs()} : les articles sans réception chargée, donc sans fournisseur connu. */
    public static final String SANS_FOURNISSEUR = "";

    /** Appliquée aux segments sans politique explicite (classes personnalisées). */
    public static final PolitiqueCible POLITIQUE_PAR_DEFAUT =
            new PolitiqueCible("Quantité économique + stock de sécurité", MethodeLot.EOQ, null, 0.95, Emplacement.MAGASIN);

    public ParametresAnalyse {
        critere = critere == null ? CritereAbc.VALEUR : critere;
        maille = maille == null ? MailleTemps.MOIS : maille;
        classesAbc = verifierClasses(classesAbc, "ABC", 100.0);
        classesXyz = verifierClasses(classesXyz, "XYZ", null);
        if (du != null && au != null && du.isAfter(au)) {
            throw new IllegalArgumentException("La date de début est après la date de fin");
        }
        if (tauxPossession <= 0 || tauxPossession > 1) {
            throw new IllegalArgumentException("Le taux de possession doit être compris entre 0 et 100 %");
        }
        if (coutCommande < 0) {
            throw new IllegalArgumentException("Le coût de commande ne peut pas être négatif");
        }
        if (delaiDefautJours <= 0) {
            throw new IllegalArgumentException("Le délai par défaut doit être positif");
        }
        politiques = politiques == null ? Map.of() : Map.copyOf(politiques);
        aleaFournisseur = aleaFournisseur == null || aleaFournisseur;
        calendrier = calendrier == null ? Calendrier.AUCUN : calendrier;
        securiteEmpirique = securiteEmpirique != null && securiteEmpirique;
        critereXyz = critereXyz == null ? CritereXyz.REGULARITE : critereXyz;
        tauxServiceArticles = tauxServiceArticles == null ? Map.of() : Map.copyOf(tauxServiceArticles);
        fournisseurs = fournisseurs == null ? List.of() : fournisseurs.stream().filter(java.util.Objects::nonNull)
                .distinct().toList();
        tauxServiceArticles.forEach((cle, taux) -> {
            if (taux.isNaN() || taux < 0.5 || taux > 0.9999) {
                throw new IllegalArgumentException("Taux de service de l'article " + cle
                        + " : il doit être compris entre 50 % et 99,99 %");
            }
        });
    }

    /** Réglages sans périmètre fournisseurs : tous les articles. */
    public ParametresAnalyse(CritereAbc critere, List<Seuil> classesAbc, List<Seuil> classesXyz, MailleTemps maille,
                             LocalDate du, LocalDate au, double tauxPossession, double coutCommande,
                             int delaiDefautJours, Map<String, PolitiqueCible> politiques,
                             boolean plancherEconomique, Map<String, Double> tauxServiceArticles,
                             Boolean aleaFournisseur) {
        this(critere, classesAbc, classesXyz, maille, du, au, tauxPossession, coutCommande, delaiDefautJours, politiques,
                plancherEconomique, tauxServiceArticles, aleaFournisseur, List.of(), Calendrier.AUCUN, false, null);
    }

    /** Réglages sans calendrier : seuls les samedis et dimanches sont chômés. */
    public ParametresAnalyse(CritereAbc critere, List<Seuil> classesAbc, List<Seuil> classesXyz, MailleTemps maille,
                             LocalDate du, LocalDate au, double tauxPossession, double coutCommande,
                             int delaiDefautJours, Map<String, PolitiqueCible> politiques,
                             boolean plancherEconomique, Map<String, Double> tauxServiceArticles,
                             Boolean aleaFournisseur, List<String> fournisseurs) {
        this(critere, classesAbc, classesXyz, maille, du, au, tauxPossession, coutCommande, delaiDefautJours, politiques,
                plancherEconomique, tauxServiceArticles, aleaFournisseur, fournisseurs, Calendrier.AUCUN, false, null);
    }

    /** Vrai si l'article dont c'est le fournisseur principal (nul = aucune réception) est dans le périmètre. */
    public boolean dansPerimetre(String fournisseur) {
        return fournisseurs.isEmpty() || fournisseurs.contains(fournisseur == null ? SANS_FOURNISSEUR : fournisseur);
    }

    /** Mêmes réglages sur tous les articles, sans périmètre fournisseurs. */
    public ParametresAnalyse sansPerimetre() {
        return new ParametresAnalyse(critere, classesAbc, classesXyz, maille, du, au, tauxPossession, coutCommande,
                delaiDefautJours, politiques, plancherEconomique, tauxServiceArticles, aleaFournisseur, List.of(),
                calendrier, securiteEmpirique, critereXyz);
    }

    /** Clé d'un article dans {@link #tauxServiceArticles()} : « code@site ». */
    public static String cleArticle(String code, String site) {
        return code + "@" + site;
    }

    /** Taux de service propre à l'article, ou nul s'il suit la politique de son segment. */
    public Double tauxServiceArticle(String code, String site) {
        return tauxServiceArticles.get(cleArticle(code, site));
    }

    /** Mêmes réglages avec d'autres taux de service par article. */
    public ParametresAnalyse avecTauxServiceArticles(Map<String, Double> taux) {
        return new ParametresAnalyse(critere, classesAbc, classesXyz, maille, du, au, tauxPossession, coutCommande,
                delaiDefautJours, politiques, plancherEconomique, taux, aleaFournisseur, fournisseurs,
                calendrier, securiteEmpirique, critereXyz);
    }

    public PolitiqueCible politique(String segment) {
        return politiques.getOrDefault(segment, POLITIQUE_PAR_DEFAUT);
    }

    /** Mêmes réglages sur une autre période (bornes nulles = toute la période disponible). */
    public ParametresAnalyse avecPeriode(LocalDate debut, LocalDate fin) {
        return new ParametresAnalyse(critere, classesAbc, classesXyz, maille, debut, fin, tauxPossession, coutCommande,
                delaiDefautJours, politiques, plancherEconomique, tauxServiceArticles, aleaFournisseur, fournisseurs,
                calendrier, securiteEmpirique, critereXyz);
    }

    /** Mêmes réglages, avec ou sans stock de sécurité empirique pour les demandes irrégulières. */
    public ParametresAnalyse avecSecuriteEmpirique(boolean active) {
        return new ParametresAnalyse(critere, classesAbc, classesXyz, maille, du, au, tauxPossession, coutCommande,
                delaiDefautJours, politiques, plancherEconomique, tauxServiceArticles, aleaFournisseur, fournisseurs,
                calendrier, active, critereXyz);
    }

    /** Mêmes réglages avec un autre calendrier. */
    public ParametresAnalyse avecCalendrier(Calendrier autre) {
        return new ParametresAnalyse(critere, classesAbc, classesXyz, maille, du, au, tauxPossession, coutCommande,
                delaiDefautJours, politiques, plancherEconomique, tauxServiceArticles, aleaFournisseur, fournisseurs,
                autre, securiteEmpirique, critereXyz);
    }

    /**
     * Matrice 3 × 3 classique, à adapter par l'utilisateur ; jours fériés français ; stock de sécurité empirique pour
     * les demandes irrégulières.
     */
    public static ParametresAnalyse parDefaut() {
        Map<String, PolitiqueCible> p = new LinkedHashMap<>();
        p.put("AX", new PolitiqueCible("Kanban, flux tiré hebdomadaire", MethodeLot.COUVERTURE, 5, 0.97, Emplacement.BORD_DE_LIGNE));
        p.put("AY", new PolitiqueCible("Réappro bimensuelle sur prévision", MethodeLot.COUVERTURE, 10, 0.95, Emplacement.BORD_DE_LIGNE));
        p.put("AZ", new PolitiqueCible("Commande à la demande (MRP)", MethodeLot.LOT_POUR_LOT, null, 0.90, Emplacement.MAGASIN));
        p.put("BX", new PolitiqueCible("Quantité économique, point de commande", MethodeLot.EOQ, null, 0.97, Emplacement.BORD_DE_LIGNE));
        p.put("BY", new PolitiqueCible("Quantité économique + stock de sécurité", MethodeLot.EOQ, null, 0.95, Emplacement.MAGASIN));
        p.put("BZ", new PolitiqueCible("MRP, stock de sécurité réduit", MethodeLot.LOT_POUR_LOT, null, 0.90, Emplacement.MAGASIN));
        p.put("CX", new PolitiqueCible("Gros lots économiques", MethodeLot.EOQ, null, 0.99, Emplacement.MAGASIN));
        p.put("CY", new PolitiqueCible("Double bac", MethodeLot.COUVERTURE, 40, 0.98, Emplacement.MAGASIN));
        // Articles peu coûteux : commander à chaque besoin coûterait plus en passation qu'en stock.
        p.put("CZ", new PolitiqueCible("Lot économique, revue d'obsolescence", MethodeLot.EOQ, null, 0.90, Emplacement.MAGASIN));
        return new ParametresAnalyse(CritereAbc.VALEUR,
                List.of(new Seuil("A", 80.0), new Seuil("B", 95.0), new Seuil("C", null)),
                List.of(new Seuil("X", 0.5), new Seuil("Y", 1.0), new Seuil("Z", null)),
                MailleTemps.MOIS, null, null, 0.20, 60, 14, p, true, Map.of(), true, List.of(),
                new Calendrier("FR", List.of()), true, CritereXyz.REGULARITE);
    }

    /** Classes non vides, noms uniques, bornes croissantes ; la dernière prend tout le reste. */
    private static List<Seuil> verifierClasses(List<Seuil> classes, String nom, Double borneFinale) {
        if (classes == null || classes.isEmpty()) {
            throw new IllegalArgumentException("Au moins une classe " + nom + " est nécessaire");
        }
        if (new HashSet<>(classes.stream().map(Seuil::classe).toList()).size() != classes.size()) {
            throw new IllegalArgumentException("Les classes " + nom + " doivent avoir des noms distincts");
        }
        double precedente = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < classes.size() - 1; i++) {
            Double borne = classes.get(i).borne();
            if (borne == null || borne <= precedente) {
                throw new IllegalArgumentException("Les bornes " + nom + " doivent être renseignées et croissantes");
            }
            precedente = borne;
        }
        Seuil derniere = classes.getLast();
        List<Seuil> resultat = new java.util.ArrayList<>(classes.subList(0, classes.size() - 1));
        resultat.add(new Seuil(derniere.classe(), borneFinale));
        return List.copyOf(resultat);
    }
}
