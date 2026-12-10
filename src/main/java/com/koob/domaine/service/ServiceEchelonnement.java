package com.koob.domaine.service;

import com.koob.domaine.modele.CleArticle;
import com.koob.domaine.modele.ExtractionInvalideException;
import com.koob.domaine.modele.analyse.AnalyseArticle;
import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.analyse.ResultatAnalyse;
import com.koob.domaine.modele.appro.CommandeOuverte;
import com.koob.domaine.modele.echelonnement.ActionEcheance;
import com.koob.domaine.modele.echelonnement.Ajustement;
import com.koob.domaine.modele.echelonnement.Echelonnement;
import com.koob.domaine.modele.echelonnement.IndicateursProjection;
import com.koob.domaine.modele.echelonnement.LigneEchelonnement;
import com.koob.domaine.modele.echelonnement.OptionsEchelonnement;
import com.koob.domaine.modele.echelonnement.PlanEchelonnement;
import com.koob.domaine.port.entrant.AnalyserStocks;
import com.koob.domaine.port.entrant.EchelonnerCommandes;
import com.koob.domaine.port.sortant.DepotCommandesOuvertes;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Rééchelonne les commandes ouvertes d'un article : chaque échéance est placée le jour où, sans elle, le stock projeté
 * passerait sous le stock de sécurité, et réduite à ce que le stock maximum cible peut absorber.
 *
 * <p>La projection se fait en jours ouvrés depuis la fin de la période analysée, avec la consommation moyenne de
 * l'analyse : stock du jour = stock de la veille + livraisons du jour − consommation. Les échéances de la zone figée
 * (et celles en retard) ne bougent pas ; les autres sont replacées une à une, dans leur ordre actuel.</p>
 */
public final class ServiceEchelonnement implements EchelonnerCommandes {

    private static final double EPSILON = 1e-9;
    /** Jours ouvrés affichés après la dernière livraison, pour voir le stock redescendre. */
    private static final int MARGE_COURBE = 20;

    private final AnalyserStocks analyse;
    private final DepotCommandesOuvertes depot;

    public ServiceEchelonnement(AnalyserStocks analyse, DepotCommandesOuvertes depot) {
        this.analyse = analyse;
        this.depot = depot;
    }

    @Override
    public PlanEchelonnement plan(ParametresAnalyse parametres, OptionsEchelonnement options) {
        OptionsEchelonnement o = options == null ? OptionsEchelonnement.DEFAUT : options;
        List<CommandeOuverte> toutes = depot.commandesOuvertes();
        ResultatAnalyse r = analyse.analyser(parametres);
        LocalDate au = r.synthese().au();
        Map<CleArticle, List<CommandeOuverte>> parArticle = toutes.stream()
                .collect(Collectors.groupingBy(CommandeOuverte::cleArticle, LinkedHashMap::new, Collectors.toList()));
        List<PlanEchelonnement.Synthese> syntheses = new ArrayList<>();
        int nbEcheances = 0, nbModifiees = 0;
        double ouverte = 0, annulee = 0, reduite = 0, tresorerie = 0;
        for (AnalyseArticle a : r.articles()) {
            List<CommandeOuverte> commandes = parArticle.get(new CleArticle(a.code(), a.site()));
            if (commandes == null) {
                continue;
            }
            Echelonnement e = echelonner(a, au, commandes, o, List.of(), JoursOuvres.de(parametres.calendrier()));
            int[] nb = new int[ActionEcheance.values().length];
            int decalees = 0, avancees = 0;
            double valeur = 0;
            for (LigneEchelonnement l : e.lignes()) {
                nb[l.action().ordinal()]++;
                if (l.nouvelleDate() != null && l.nouvelleDate().isAfter(l.dateActuelle())
                        && l.action() != ActionEcheance.FIGEE) {
                    decalees++;
                } else if (l.nouvelleDate() != null && l.nouvelleDate().isBefore(l.dateActuelle())
                        && l.action() != ActionEcheance.FIGEE) {
                    avancees++;
                }
                valeur += l.quantiteActuelle() * a.prix();
            }
            syntheses.add(new PlanEchelonnement.Synthese(a.code(), a.site(), a.designation(), a.famille(), a.segment(),
                    e.fournisseur(), e.lignes().size(), e.nbModifiees(), nb[ActionEcheance.ANNULER.ordinal()],
                    decalees, avancees,
                    nb[ActionEcheance.REDUIRE.ordinal()], valeur, e.valeurAnnulee(), e.valeurReduite(),
                    e.tresorerieLiberee(), e.avant().joursSousSecurite(), e.apres().joursSousSecurite(),
                    a.gains().surstockValeur(), e.conseil(), e.lignes()));
            nbEcheances += e.lignes().size();
            nbModifiees += e.nbModifiees();
            ouverte += valeur;
            annulee += e.valeurAnnulee();
            reduite += e.valeurReduite();
            tresorerie += e.tresorerieLiberee();
        }
        syntheses.sort(Comparator.comparingDouble((PlanEchelonnement.Synthese s) -> s.valeurAnnulee() + s.valeurReduite()
                        + Math.max(0, s.tresorerieLiberee())).reversed()
                .thenComparing(Comparator.comparingInt((PlanEchelonnement.Synthese s) ->
                        s.joursSousSecuriteAvant() - s.joursSousSecuriteApres()).reversed())
                .thenComparing(PlanEchelonnement.Synthese::code));
        return new PlanEchelonnement(au, !toutes.isEmpty(), o, syntheses, nbEcheances, nbModifiees, ouverte, annulee,
                reduite, tresorerie);
    }

    @Override
    public Echelonnement article(CleArticle cle, ParametresAnalyse parametres, OptionsEchelonnement options,
                                 List<Ajustement> ajustements) {
        OptionsEchelonnement o = options == null ? OptionsEchelonnement.DEFAUT : options;
        // L'article demandé est cherché sans périmètre : on peut ouvrir une référence depuis n'importe quelle vue.
        ResultatAnalyse r = analyse.analyser(parametres.sansPerimetre());
        AnalyseArticle a = r.articles().stream()
                .filter(x -> x.code().equals(cle.code()) && x.site().equals(cle.site()))
                .findFirst()
                .orElseThrow(() -> new ExtractionInvalideException("Article inconnu : " + cle.code() + " / " + cle.site()));
        List<CommandeOuverte> commandes = depot.commandesOuvertes().stream()
                .filter(c -> c.cleArticle().equals(cle)).toList();
        return echelonner(a, r.synthese().au(), commandes, o, ajustements == null ? List.of() : ajustements,
                JoursOuvres.de(parametres.calendrier()));
    }

    // ---------------------------------------------------------------- calcul

    static Echelonnement echelonner(AnalyseArticle a, LocalDate au, List<CommandeOuverte> commandes,
                                    OptionsEchelonnement o, List<Ajustement> ajustements, JoursOuvres calendrier) {
        int horizon = o.horizonJours();
        double d = a.sansConsommation() ? 0 : Math.max(0, a.consommationAnnuelle() / ServiceAnalyse.JOURS_OUVRES_AN);
        double s0 = Math.max(0, a.stockFinal());
        double ss = a.cible().stockSecurite() == null ? 0 : Math.max(0, a.cible().stockSecurite());
        Double lot = a.cible().tailleLot();
        double max = a.stockMaxCible() > ss + EPSILON ? a.stockMaxCible() : ss + (lot == null ? 0 : lot);
        boolean entier = commandes.stream().allMatch(c -> c.quantite().stripTrailingZeros().scale() <= 0);

        List<CommandeOuverte> triees = new ArrayList<>(commandes);
        triees.sort(Comparator.comparing(CommandeOuverte::datePrevue)
                .thenComparing(c -> c.commande() == null ? "" : c.commande())
                .thenComparing(c -> c.poste() == null ? "" : c.poste()));
        int n = triees.size();
        int[] jourActuel = new int[n];
        double[] qActuelle = new double[n];
        for (int k = 0; k < n; k++) {
            jourActuel[k] = indice(calendrier, au, triees.get(k).datePrevue());
            qActuelle[k] = triees.get(k).quantite().doubleValue();
        }
        // Les livraisons au-delà de l'horizon restent projetées : l'horizon est étendu pour les contenir.
        int fin = Math.max(horizon, n == 0 ? 0 : jourActuel[n - 1]);

        int[] jourPropose = new int[n];
        double[] qProposee = new double[n];
        String[] motifs = new String[n];
        ActionEcheance[] actions = new ActionEcheance[n];
        double[] arrivees = new double[fin + 1];
        int premierModifiable = o.joursFiges() + 1;
        for (int k = 0; k < n; k++) {
            if (jourActuel[k] < premierModifiable) {
                actions[k] = ActionEcheance.FIGEE;
                jourPropose[k] = jourActuel[k];
                qProposee[k] = qActuelle[k];
                motifs[k] = !triees.get(k).datePrevue().isAfter(au)
                        ? "En retard : attendue au plus vite, elle n'est pas renégociable."
                        : "Dans la zone figée (" + o.joursFiges() + " jours ouvrés) : trop proche pour être renégociée.";
                arrivees[jourActuel[k]] += qActuelle[k];
            }
        }
        for (int k = 0; k < n; k++) {
            if (actions[k] == ActionEcheance.FIGEE) {
                continue;
            }
            double[] stock = projeter(s0, d, arrivees, fin);
            int besoin = premierSous(stock, ss, 1, horizon);
            int jour;
            double q = qActuelle[k];
            if (besoin < 0) {
                if (o.annuler()) {
                    actions[k] = ActionEcheance.ANNULER;
                    jourPropose[k] = jourActuel[k];
                    qProposee[k] = 0;
                    motifs[k] = d <= EPSILON
                            ? "Aucune consommation sur la période analysée : cette livraison ne ferait que dormir."
                            : "Le stock reste au-dessus de la sécurité jusqu'à la fin de l'horizon ("
                              + horizon + " jours ouvrés) sans cette livraison.";
                    continue;
                }
                jour = Math.max(jourActuel[k], horizon);
            } else {
                jour = Math.max(besoin, premierModifiable);
            }
            if (Math.abs(jour - jourActuel[k]) <= o.toleranceJours()) {
                jour = jourActuel[k];
            }
            if (o.reduire() && besoin >= 0) {
                double avantArrivee = stock[jour - 1];
                double absorbable = max - avantArrivee + d;
                if (absorbable < q - EPSILON) {
                    q = Math.min(q, contraindre(Math.max(0, entier ? Math.ceil(absorbable - EPSILON) : absorbable),
                            a.intermediaires()));
                }
            }
            jourPropose[k] = jour;
            qProposee[k] = q;
            arrivees[jour] += q;
            if (q <= EPSILON) {
                actions[k] = ActionEcheance.ANNULER;
                motifs[k] = "Le stock maximum cible est déjà atteint quand elle arrive.";
            } else if (q < qActuelle[k] - EPSILON) {
                actions[k] = ActionEcheance.REDUIRE;
                motifs[k] = String.format(Locale.FRANCE, "À son arrivée, le stock ne peut absorber que %s %s sans "
                        + "dépasser le maximum cible (%s).", nombre(q), a.unite(), nombre(max));
            } else if (jour > jourActuel[k]) {
                actions[k] = ActionEcheance.DECALER;
                motifs[k] = besoin < 0
                        ? "Pas de besoin sur l'horizon : reportée en fin d'horizon (annulation non autorisée)."
                        : "Le stock couvre le besoin jusque-là : elle arriverait trop tôt.";
            } else if (jour < jourActuel[k]) {
                actions[k] = ActionEcheance.AVANCER;
                motifs[k] = besoin < premierModifiable
                        ? "Le stock passe sous la sécurité avant : avancez-la au plus tôt (à négocier)."
                        : "Le stock passerait sous la sécurité avant son arrivée (à négocier).";
            } else {
                actions[k] = ActionEcheance.GARDER;
                motifs[k] = "Bien placée.";
            }
        }

        // Ajustements de l'utilisateur, par-dessus la proposition (jamais sur une échéance figée).
        boolean[] ajustee = new boolean[n];
        Map<Integer, Ajustement> parId = ajustements.stream()
                .collect(Collectors.toMap(Ajustement::id, Function.identity(), (x, y) -> y));
        for (int k = 0; k < n; k++) {
            Ajustement aj = parId.get(k);
            if (aj == null || actions[k] == ActionEcheance.FIGEE || aj.date() == null) {
                continue;
            }
            int jour = Math.max(premierModifiable, indice(calendrier, au, aj.date()));
            double q = Math.max(0, aj.quantite());
            if (jour == jourPropose[k] && Math.abs(q - qProposee[k]) <= EPSILON) {
                continue;
            }
            ajustee[k] = true;
            jourPropose[k] = jour;
            qProposee[k] = q;
            actions[k] = q <= EPSILON ? ActionEcheance.ANNULER
                    : q < qActuelle[k] - EPSILON ? ActionEcheance.REDUIRE
                    : jour > jourActuel[k] ? ActionEcheance.DECALER
                    : jour < jourActuel[k] ? ActionEcheance.AVANCER : ActionEcheance.GARDER;
            motifs[k] = "Ajustée à la main.";
        }

        int finApres = 0;
        double[] avantArr = new double[fin + 1];
        double[] apresArr = new double[fin + 1];
        for (int k = 0; k < n; k++) {
            avantArr[jourActuel[k]] += qActuelle[k];
            if (qProposee[k] > EPSILON) {
                apresArr[jourPropose[k]] += qProposee[k];
                finApres = Math.max(finApres, jourPropose[k]);
            }
        }
        int derniere = Math.max(finApres, n == 0 ? 0 : jourActuel[n - 1]);
        int fenetre = Math.min(fin, Math.max(derniere + MARGE_COURBE, MARGE_COURBE));
        double[] avant = projeter(s0, d, avantArr, fin);
        double[] apres = projeter(s0, d, apresArr, fin);
        List<Echelonnement.Point> courbe = new ArrayList<>();
        for (int i = 0; i <= fenetre; i++) {
            courbe.add(new Echelonnement.Point(calendrier.plus(au, i), avant[i], apres[i]));
        }
        int nonCouvert = d <= EPSILON ? -1 : premierSous(apres, ss, Math.max(1, finApres), horizon);
        // Comparaison sur la période que le nouvel échelonnement couvre : au-delà, il faudra de toute façon une
        // nouvelle commande, et la compter comme « sous la sécurité » pénaliserait à tort la proposition.
        int comparee = nonCouvert > 1 ? Math.min(fenetre, nonCouvert - 1) : fenetre;
        IndicateursProjection iAvant = indicateurs(avant, comparee, ss, a.prix(), au, calendrier);
        IndicateursProjection iApres = indicateurs(apres, comparee, ss, a.prix(), au, calendrier);

        List<LigneEchelonnement> lignes = new ArrayList<>();
        double valeurAnnulee = 0, valeurReduite = 0;
        int modifiees = 0;
        for (int k = 0; k < n; k++) {
            CommandeOuverte c = triees.get(k);
            boolean dateChangee = jourPropose[k] != jourActuel[k];
            LocalDate nouvelle = qProposee[k] <= EPSILON ? null
                    : dateChangee ? calendrier.plus(au, jourPropose[k]) : c.datePrevue();
            lignes.add(new LigneEchelonnement(k, c.commande(), c.poste(), c.fournisseur(), c.datePrevue(), qActuelle[k],
                    actions[k], nouvelle, qProposee[k], motifs[k], ajustee[k]));
            if (actions[k] != ActionEcheance.FIGEE && actions[k] != ActionEcheance.GARDER) {
                modifiees++;
            }
            if (qProposee[k] <= EPSILON) {
                valeurAnnulee += qActuelle[k] * a.prix();
            } else if (qProposee[k] < qActuelle[k]) {
                valeurReduite += (qActuelle[k] - qProposee[k]) * a.prix();
            }
        }
        LocalDate besoinNonCouvert = nonCouvert < 0 ? null : calendrier.plus(au, nonCouvert);
        double tresorerie = iAvant.valeurStockMoyen() - iApres.valeurStockMoyen();
        String fournisseur = fournisseur(triees, a);
        String conseil = conseil(n, modifiees, valeurAnnulee + valeurReduite, tresorerie, iAvant, iApres, d,
                besoinNonCouvert);
        return new Echelonnement(a.code(), a.site(), a.designation(), a.unite(), fournisseur, a.prix(), au, s0, d, ss,
                max, lot, o, lignes, courbe, iAvant, iApres, valeurAnnulee, valeurReduite, tresorerie, modifiees,
                besoinNonCouvert, conseil);
    }

    /** Stock en fin de chaque jour ouvré ; l'indice 0 est le stock de départ. */
    static double[] projeter(double s0, double d, double[] arrivees, int fin) {
        double[] stock = new double[fin + 1];
        stock[0] = s0;
        for (int i = 1; i <= fin; i++) {
            stock[i] = stock[i - 1] + arrivees[i] - d;
        }
        return stock;
    }

    /** Premier jour, entre {@code de} et {@code a}, fini sous le stock de sécurité ; -1 s'il n'y en a pas. */
    static int premierSous(double[] stock, double ss, int de, int a) {
        for (int i = Math.max(1, de); i <= Math.min(a, stock.length - 1); i++) {
            if (stock[i] < ss - EPSILON || stock[i] < EPSILON && ss <= EPSILON) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Quantité réduite respectant les contraintes du fournisseur : arrondie au multiple de commande supérieur, et au
     * moins le minimum de commande. Zéro reste zéro (échéance annulée).
     */
    static double contraindre(double q, AnalyseArticle.Intermediaires i) {
        if (q <= EPSILON || i == null) {
            return Math.max(0, q);
        }
        double r = q;
        if (i.minimumCommande() != null) {
            r = Math.max(r, i.minimumCommande());
        }
        if (i.multipleCommande() != null) {
            r = Math.ceil(r / i.multipleCommande() - EPSILON) * i.multipleCommande();
        }
        return r;
    }

    /** Rang du jour ouvré de livraison après {@code au} (1 = premier jour ouvré) ; un week-end compte pour le lundi. */
    static int indice(LocalDate au, LocalDate date) {
        return indice(JoursOuvres.SEMAINE, au, date);
    }

    static int indice(JoursOuvres calendrier, LocalDate au, LocalDate date) {
        if (!date.isAfter(au)) {
            return 1;
        }
        int i = 0;
        LocalDate j = au;
        while (j.isBefore(date)) {
            j = j.plusDays(1);
            if (calendrier.ouvre(j)) {
                i++;
            }
        }
        return calendrier.ouvre(date) ? Math.max(1, i) : i + 1;
    }

    static IndicateursProjection indicateurs(double[] stock, int fenetre, double ss, double prix, LocalDate au,
                                             JoursOuvres calendrier) {
        double somme = 0, pic = stock[0];
        int sous = 0, rupture = 0;
        LocalDate premiere = null;
        for (int i = 1; i <= fenetre; i++) {
            double s = Math.max(0, stock[i]);
            somme += s;
            pic = Math.max(pic, stock[i]);
            if (stock[i] < ss - EPSILON) {
                sous++;
            }
            if (stock[i] <= EPSILON) {
                rupture++;
                if (premiere == null) {
                    premiere = calendrier.plus(au, i);
                }
            }
        }
        double moyen = fenetre == 0 ? Math.max(0, stock[0]) : somme / fenetre;
        return new IndicateursProjection(moyen, moyen * prix, pic, sous, rupture, premiere);
    }

    /** Le fournisseur le plus présent dans les commandes ouvertes ; à défaut, le principal des réceptions. */
    private static String fournisseur(List<CommandeOuverte> commandes, AnalyseArticle a) {
        Map<String, Integer> nb = new HashMap<>();
        commandes.stream().map(CommandeOuverte::fournisseur).filter(f -> f != null)
                .forEach(f -> nb.merge(f, 1, Integer::sum));
        return nb.entrySet().stream().max(Map.Entry.<String, Integer>comparingByValue().thenComparing(Map.Entry.comparingByKey()))
                .map(Map.Entry::getKey)
                .orElse(a.appro() == null ? null : a.appro().fournisseur());
    }

    private static String conseil(int n, int modifiees, double retiree, double tresorerie, IndicateursProjection avant,
                                  IndicateursProjection apres, double d, LocalDate besoinNonCouvert) {
        if (n == 0) {
            return "Aucune commande ouverte sur cet article.";
        }
        if (d <= EPSILON) {
            return "Article sans consommation : chaque livraison ne fait qu'ajouter du stock dormant.";
        }
        if (modifiees == 0) {
            return apres.joursSousSecurite() > 0
                    ? "Échelonnement cohérent, mais le stock passe sous la sécurité : une commande supplémentaire est à prévoir."
                    : "Échelonnement cohérent avec le besoin : rien à changer.";
        }
        StringBuilder s = new StringBuilder(String.format(Locale.FRANCE, "%d échéance(s) sur %d à revoir", modifiees, n));
        if (retiree > 0.5) {
            s.append(String.format(Locale.FRANCE, ", %s € de commandes en moins", nombre(retiree)));
        }
        if (tresorerie > 0.5) {
            s.append(String.format(Locale.FRANCE, ", stock moyen allégé de %s €", nombre(tresorerie)));
        }
        if (apres.joursSousSecurite() < avant.joursSousSecurite()) {
            s.append(String.format(Locale.FRANCE, ", %d jour(s) sous la sécurité évité(s)",
                    avant.joursSousSecurite() - apres.joursSousSecurite()));
        }
        s.append('.');
        if (besoinNonCouvert != null && retiree > 0.5) {
            s.append(" Prochaine commande à faire arriver le ")
                    .append(String.format("%1$td/%1$tm/%1$tY", besoinNonCouvert)).append('.');
        }
        return s.toString();
    }

    private static String nombre(double v) {
        return String.format(Locale.FRANCE, "%,.0f", v).replace(' ', ' ').replace(' ', ' ');
    }

}
