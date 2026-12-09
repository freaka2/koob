package com.koob.domaine.service;

import com.koob.domaine.modele.CleArticle;
import com.koob.domaine.modele.analyse.AnalyseArticle;
import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.analyse.ResultatAnalyse;
import com.koob.domaine.modele.appro.CommandeOuverte;
import com.koob.domaine.modele.organisation.AffectationArticle;
import com.koob.domaine.modele.organisation.Organisation;
import com.koob.domaine.modele.organisation.PosteTravail;
import com.koob.domaine.modele.pilotage.Action;
import com.koob.domaine.modele.pilotage.PlanAppro;
import com.koob.domaine.modele.pilotage.PlanAtelier;
import com.koob.domaine.modele.pilotage.PlanAtelier.LigneBordDeLigne;
import com.koob.domaine.modele.pilotage.PlanAtelier.PlanPoste;
import com.koob.domaine.modele.pilotage.PlanAtelier.Statut;
import com.koob.domaine.modele.pilotage.Portefeuille;
import com.koob.domaine.modele.pilotage.Suggestion;
import com.koob.domaine.port.entrant.AnalyserStocks;
import com.koob.domaine.port.entrant.PiloterFlux;
import com.koob.domaine.port.sortant.DepotCommandesOuvertes;
import com.koob.domaine.port.sortant.DepotOrganisation;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Traduit l'analyse en gestes métier : commandes à passer ou reporter pour les approvisionneurs,
 * synthèse des portefeuilles pour le manager, bord de ligne, tournées et goulots pour l'atelier.
 */
public final class ServicePilotage implements PiloterFlux {

    static final String NON_AFFECTE = "Non affecté";
    /** Pas de recherche de la fréquence de tournée, et fréquence minimale raisonnable. */
    static final double PAS_FREQUENCE = 0.5;
    /** Au-delà, un poste est considéré comme sous tension. */
    static final double SEUIL_TENSION = 0.85;
    private static final double EPSILON = 1e-9;
    private static final DateTimeFormatter JOUR = DateTimeFormatter.ofPattern("dd/MM", Locale.FRANCE);

    private final AnalyserStocks analyse;
    private final DepotOrganisation depot;
    private final DepotCommandesOuvertes commandes;

    public ServicePilotage(AnalyserStocks analyse, DepotOrganisation depot) {
        this(analyse, depot, DepotCommandesOuvertes.VIDE);
    }

    public ServicePilotage(AnalyserStocks analyse, DepotOrganisation depot, DepotCommandesOuvertes commandes) {
        this.analyse = analyse;
        this.depot = depot;
        this.commandes = commandes;
    }

    /**
     * Ce qui est déjà commandé pour un article et pas encore livré.
     *
     * @param prochaine date de la prochaine livraison attendue
     */
    record EnCours(double quantite, LocalDate prochaine, int nbEcheances) {
        static final EnCours AUCUNE = new EnCours(0, null, 0);
    }

    /** Commandes ouvertes par article ; nul si aucun fichier de commandes ouvertes n'a été chargé. */
    private Map<CleArticle, EnCours> enCours() {
        List<CommandeOuverte> toutes = commandes.commandesOuvertes();
        if (toutes.isEmpty()) {
            return null;
        }
        Map<CleArticle, EnCours> parArticle = new HashMap<>();
        for (CommandeOuverte c : toutes) {
            parArticle.merge(c.cleArticle(), new EnCours(c.quantite().doubleValue(), c.datePrevue(), 1),
                    (x, y) -> new EnCours(x.quantite() + y.quantite(),
                            x.prochaine().isBefore(y.prochaine()) ? x.prochaine() : y.prochaine(),
                            x.nbEcheances() + y.nbEcheances()));
        }
        return parArticle;
    }

    // ---------------------------------------------------------------- approvisionnement

    @Override
    public PlanAppro planAppro(ParametresAnalyse parametres, int horizonJours) {
        int horizon = Math.max(1, horizonJours);
        ResultatAnalyse r = analyse.analyser(parametres);
        Organisation organisation = depot.charger();
        Map<CleArticle, AffectationArticle> affectations = organisation.parArticle();
        LocalDate aujourdhui = r.synthese().au();
        Map<CleArticle, EnCours> enCours = enCours();

        List<Suggestion> suggestions = new ArrayList<>();
        for (AnalyseArticle a : r.articles()) {
            CleArticle cle = new CleArticle(a.code(), a.site());
            suggestions.add(suggerer(a, affectations.get(cle), aujourdhui, horizon,
                    enCours == null ? null : enCours.getOrDefault(cle, EnCours.AUCUNE)));
        }
        suggestions.sort(Comparator.comparing(Suggestion::action)
                .thenComparing(s -> s.dateCommande() == null ? LocalDate.MAX : s.dateCommande())
                .thenComparing(Comparator.comparingDouble((Suggestion s) -> s.valeur() + s.valeurAReporter()).reversed()));

        Map<String, List<Suggestion>> parAppro = new LinkedHashMap<>();
        Map<String, List<AnalyseArticle>> analysesParAppro = new LinkedHashMap<>();
        Map<CleArticle, AnalyseArticle> parCle = new LinkedHashMap<>();
        r.articles().forEach(a -> parCle.put(new CleArticle(a.code(), a.site()), a));
        for (Suggestion s : suggestions) {
            parAppro.computeIfAbsent(s.approvisionneur(), k -> new ArrayList<>()).add(s);
            analysesParAppro.computeIfAbsent(s.approvisionneur(), k -> new ArrayList<>())
                    .add(parCle.get(new CleArticle(s.code(), s.site())));
        }
        List<Portefeuille> portefeuilles = parAppro.entrySet().stream()
                .map(e -> portefeuille(e.getKey(), e.getValue(), analysesParAppro.get(e.getKey())))
                .sorted(Comparator.comparing((Portefeuille p) -> p.approvisionneur().equals(NON_AFFECTE))
                        .thenComparing(Portefeuille::approvisionneur))
                .toList();
        return new PlanAppro(aujourdhui, horizon, suggestions, portefeuilles, !organisation.affectations().isEmpty(),
                enCours != null);
    }

    static Suggestion suggerer(AnalyseArticle a, AffectationArticle aff, LocalDate aujourdhui, int horizon) {
        return suggerer(a, aff, aujourdhui, horizon, null);
    }

    /**
     * @param enCours commandes ouvertes de l'article ; nul si elles sont inconnues (fichier non chargé). Connues, elles
     *                comptent dans la position de stock (stock + en commande) qui déclenche la commande, comme dans
     *                un MRP : on ne recommande pas ce qui est déjà en route.
     */
    static Suggestion suggerer(AnalyseArticle a, AffectationArticle aff, LocalDate aujourdhui, int horizon,
                               EnCours enCours) {
        String approvisionneur = aff == null || aff.approvisionneur() == null ? NON_AFFECTE : aff.approvisionneur();
        String fournisseur = a.appro() == null ? null : a.appro().fournisseur();
        Double ponctualite = a.appro() == null ? null : a.appro().tauxALHeure();
        double s = Math.max(0, a.stockFinal());
        double ss = a.cible().stockSecurite() == null ? 0 : a.cible().stockSecurite();
        double r = a.pointCommande();
        double max = a.stockMaxCible();
        double d = a.consommationAnnuelle() / ServiceAnalyse.JOURS_OUVRES_AN;
        double delai = a.delaiOuvres() * 7 / 5;
        double lot = lotCoherent(a.cible().tailleLot() == null ? Math.max(max - ss, 1) : a.cible().tailleLot(),
                aff == null ? null : aff.conditionnement());
        Double couverture = d > EPSILON ? s / d : null;
        double enCommande = enCours == null ? 0 : enCours.quantite();
        LocalDate prochaine = enCours == null ? null : enCours.prochaine();
        // Position de stock : ce qui est là et ce qui est déjà en route.
        double position = s + enCommande;

        Action action;
        String motif;
        Double jours = null;
        LocalDate date = null;
        double quantite = 0;
        double aReporter = 0;
        if (a.sansConsommation() || d <= EPSILON) {
            action = s > EPSILON || enCommande > EPSILON ? Action.DORMANT : Action.RAS;
            motif = s > EPSILON
                    ? "Aucune consommation sur la période : ne relancez pas de commande, étudiez écoulement ou dépréciation."
                    : "Ni stock ni consommation.";
            if (enCommande > EPSILON) {
                aReporter = enCommande;
                motif += String.format(Locale.FRANCE, " %s %s encore en commande : annulez-les.", nombre(enCommande), a.unite());
            }
        } else if (enCours != null && s < ss - EPSILON && position > r + EPSILON) {
            // Le stock physique est sous la sécurité, mais assez est déjà en route : faire avancer, pas recommander.
            jours = 0.0;
            date = aujourdhui;
            action = Action.RELANCER;
            motif = String.format(Locale.FRANCE, "Stock (%s) sous la sécurité (%s), mais %s %s déjà en commande "
                            + "(prochaine livraison le %s) : faites avancer la livraison plutôt que de recommander.",
                    nombre(s), nombre(ss), nombre(enCommande), a.unite(), prochaine.format(JOUR));
        } else if (position <= r + EPSILON) {
            jours = 0.0;
            date = aujourdhui;
            quantite = lot * (Math.floor((r - position) / lot) + 1);
            if (s < ss - EPSILON || s <= EPSILON) {
                action = Action.URGENT;
                motif = String.format(Locale.FRANCE, "Stock (%s) sous le stock de sécurité (%s) : la rupture menace "
                                + "avant une livraison à %d jours. Commandez et demandez une livraison anticipée.",
                        nombre(s), nombre(ss), Math.round(delai));
            } else {
                action = Action.COMMANDER;
                motif = enCommande > EPSILON
                        ? String.format(Locale.FRANCE, "Point de commande atteint (stock %s + %s en commande ≤ %s) : "
                                + "commandez maintenant.", nombre(s), nombre(enCommande), nombre(r))
                        : String.format(Locale.FRANCE, "Point de commande atteint (stock %s ≤ %s) : commandez maintenant.",
                        nombre(s), nombre(r));
            }
            if (ponctualite != null && ponctualite < 0.8) {
                motif += String.format(Locale.FRANCE, " Fournisseur à l'heure dans %d %% des cas seulement : relancez-le.",
                        Math.round(ponctualite * 100));
            }
        } else {
            jours = (position - r) / d;
            if (enCours != null && position > max + EPSILON && enCommande > EPSILON) {
                // Ce qui est en route fera dépasser le maximum : c'est sur ces commandes qu'il faut agir.
                action = Action.REPORTER;
                aReporter = Math.min(enCommande, position - max);
                motif = String.format(Locale.FRANCE, "Stock et commandes en cours (%s %s) au-delà du maximum cible : "
                                + "décalez ou réduisez %s %s sur les %d échéance(s) ouverte(s). Prochain besoin dans %d jours ouvrés.",
                        nombre(position), a.unite(), nombre(aReporter), a.unite(), enCours.nbEcheances(), Math.round(jours));
            } else if (enCours != null && s > max + EPSILON) {
                action = Action.RAS;
                motif = String.format(Locale.FRANCE, "Stock au-delà du maximum cible, mais aucune commande en cours : "
                        + "ne recommandez pas avant %d jours ouvrés.", Math.round(jours));
            } else if (enCours == null && s > max + EPSILON) {
                action = Action.REPORTER;
                aReporter = s - max;
                motif = String.format(Locale.FRANCE, "Stock au-delà du maximum cible de %s %s : décalez ou annulez "
                                + "les commandes en cours. Prochain besoin dans %d jours ouvrés.",
                        nombre(aReporter), a.unite(), Math.round(jours));
            } else if (jours <= horizon) {
                action = Action.PLANIFIER;
                date = plusJoursOuvres(aujourdhui, (int) Math.floor(jours));
                quantite = lot;
                motif = "Point de commande atteint vers le " + date.format(JOUR)
                        + (fournisseur == null ? "" : " : groupez avec les autres commandes de " + fournisseur) + ".";
            } else {
                action = Action.RAS;
                motif = String.format(Locale.FRANCE, "Prochain besoin dans %d jours ouvrés.", Math.round(jours));
            }
        }
        return new Suggestion(a.code(), a.site(), a.designation(), a.famille(), a.unite(), a.segment(), approvisionneur,
                fournisseur, action, motif, s, ss, r, max, d, couverture, jours, date, quantite, quantite * a.prix(),
                aReporter, aReporter * a.prix(), ponctualite, delai, enCommande, prochaine);
    }

    private static Portefeuille portefeuille(String nom, List<Suggestion> suggestions, List<AnalyseArticle> analyses) {
        int[] nb = new int[Action.values().length];
        double aCommander = 0;
        for (Suggestion s : suggestions) {
            nb[s.action().ordinal()]++;
            aCommander += s.action() == Action.URGENT || s.action() == Action.COMMANDER ? s.valeur() : 0;
        }
        double valeurStock = 0, surstock = 0, dormant = 0, gain = 0;
        int enRupture = 0;
        for (AnalyseArticle a : analyses) {
            double v = Math.max(0, a.stockFinal()) * a.prix();
            valeurStock += v;
            surstock += a.gains().surstockValeur();
            dormant += a.gains().dormant() ? v : 0;
            gain += a.gains().gainAnnuel();
            enRupture += a.cyclesEnRupture() > 0 ? 1 : 0;
        }
        Double observe = ServiceAnalyse.moyennePonderee(analyses, AnalyseArticle::tauxServiceObserve);
        Double vise = ServiceAnalyse.moyennePonderee(analyses, a -> a.tauxService());
        int charge = nb[Action.URGENT.ordinal()] + nb[Action.RELANCER.ordinal()] + nb[Action.COMMANDER.ordinal()]
                + nb[Action.PLANIFIER.ordinal()] + nb[Action.REPORTER.ordinal()];
        return new Portefeuille(nom, suggestions.size(), valeurStock, surstock, dormant, nb[Action.URGENT.ordinal()],
                nb[Action.COMMANDER.ordinal()], nb[Action.PLANIFIER.ordinal()], nb[Action.REPORTER.ordinal()],
                nb[Action.DORMANT.ordinal()], aCommander, gain, observe, vise == null ? 0 : vise, enRupture, charge);
    }

    /** Lot arrondi au multiple supérieur du conditionnement : on ne reçoit pas de carton entamé. */
    static double lotCoherent(double lot, Double conditionnement) {
        if (conditionnement == null || conditionnement <= 0) {
            return lot;
        }
        return Math.max(1, Math.ceil(lot / conditionnement - EPSILON)) * conditionnement;
    }

    static LocalDate plusJoursOuvres(LocalDate depart, int jours) {
        LocalDate d = depart;
        int restants = jours;
        while (restants > 0) {
            d = d.plusDays(1);
            if (d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY) {
                restants--;
            }
        }
        return d;
    }

    // ---------------------------------------------------------------- atelier

    @Override
    public PlanAtelier planAtelier(ParametresAnalyse parametres) {
        // Bord de ligne et tournées servent tous les articles d'un poste : le périmètre fournisseurs ne s'applique pas.
        ResultatAnalyse r = analyse.analyser(parametres.sansPerimetre());
        Organisation organisation = depot.charger();
        Map<CleArticle, AnalyseArticle> parCle = new LinkedHashMap<>();
        r.articles().forEach(a -> parCle.put(new CleArticle(a.code(), a.site()), a));

        Map<String, List<AffectationArticle>> parPoste = new LinkedHashMap<>();
        organisation.affectations().stream().filter(a -> a.poste() != null && parCle.containsKey(a.cle()))
                .forEach(a -> parPoste.computeIfAbsent(a.poste(), k -> new ArrayList<>()).add(a));
        long sansPoste = r.articles().stream().filter(a -> !a.sansConsommation())
                .filter(a -> {
                    AffectationArticle aff = organisation.parArticle().get(new CleArticle(a.code(), a.site()));
                    return aff == null || aff.poste() == null;
                }).count();

        String goulot = goulot(organisation.postes());
        List<PlanPoste> postes = new ArrayList<>();
        for (PosteTravail poste : organisation.postes()) {
            postes.add(planPoste(poste, parPoste.getOrDefault(poste.code(), List.of()), parCle, goulot));
        }
        postes.sort(Comparator.comparing(PlanPoste::statut).thenComparing(p -> !p.sature()).thenComparing(PlanPoste::code));
        double contenantsJour = postes.stream().mapToDouble(PlanPoste::contenantsJour).sum();
        return new PlanAtelier(postes, goulot, contenantsJour, (int) sansPoste);
    }

    /** Le poste le plus chargé au regard de sa capacité ; à défaut, celui devant lequel le travail attend le plus. */
    static String goulot(List<PosteTravail> postes) {
        return postes.stream().filter(p -> utilisation(p) != null || attente(p) != null)
                .max(Comparator.comparing((PosteTravail p) -> Objects.requireNonNullElse(utilisation(p), 0.0))
                        .thenComparing(p -> Objects.requireNonNullElse(attente(p), 0.0)))
                .map(PosteTravail::code).orElse(null);
    }

    static Double utilisation(PosteTravail p) {
        return p.capaciteJour() == null || p.chargeJour() == null ? null : p.chargeJour() / p.capaciteJour();
    }

    /** Loi de Little : temps d'attente = encours / débit, le débit étant borné par la capacité. */
    static Double attente(PosteTravail p) {
        if (p.encours() == null || p.capaciteJour() == null) {
            return null;
        }
        double debit = p.chargeJour() == null ? p.capaciteJour() : Math.min(p.chargeJour(), p.capaciteJour());
        return debit <= EPSILON ? null : p.encours() / debit;
    }

    static PlanPoste planPoste(PosteTravail poste, List<AffectationArticle> affectations,
                               Map<CleArticle, AnalyseArticle> parCle, String goulot) {
        double f = poste.frequence();
        double h = poste.heures();
        Integer place = poste.emplacements();
        double retenue = f;
        boolean sature = false;
        if (place != null && emplacements(affectations, parCle, f, h) > place) {
            retenue = -1;
            for (double essai = Math.floor((f - EPSILON) / PAS_FREQUENCE) * PAS_FREQUENCE; essai >= PAS_FREQUENCE - EPSILON;
                 essai -= PAS_FREQUENCE) {
                if (emplacements(affectations, parCle, essai, h) <= place) {
                    retenue = essai;
                    break;
                }
            }
            if (retenue < 0) {
                sature = true;
                retenue = PAS_FREQUENCE;
            }
        }
        List<LigneBordDeLigne> lignes = new ArrayList<>();
        for (AffectationArticle aff : affectations) {
            lignes.add(ligne(aff, parCle.get(aff.cle()), retenue, h));
        }
        lignes.sort(Comparator.comparingDouble(LigneBordDeLigne::contenantsJour).reversed());
        int necessaires = lignes.stream().mapToInt(LigneBordDeLigne::contenants).sum();
        double contenantsJour = lignes.stream().mapToDouble(LigneBordDeLigne::contenantsJour).sum();

        Double utilisation = utilisation(poste);
        Double attente = attente(poste);
        Statut statut;
        if (utilisation == null && attente == null) {
            statut = Statut.INCONNU;
        } else if (poste.code().equals(goulot)) {
            statut = Statut.GOULOT;
        } else if (utilisation != null && utilisation >= SEUIL_TENSION) {
            statut = Statut.TENSION;
        } else {
            statut = Statut.FLUIDE;
        }
        List<String> recommandations = recommandations(poste, statut, utilisation, attente, place, necessaires, f,
                retenue, sature, lignes, affectations, parCle, h);
        return new PlanPoste(poste.code(), poste.libelle(), place, necessaires, f, retenue, h, h / retenue,
                contenantsJour, sature, poste.capaciteJour(), poste.chargeJour(), poste.encours(), utilisation, attente,
                statut, recommandations, lignes);
    }

    private static int emplacements(List<AffectationArticle> affectations, Map<CleArticle, AnalyseArticle> parCle,
                                    double frequence, double heures) {
        return affectations.stream().mapToInt(a -> ligne(a, parCle.get(a.cle()), frequence, heures).contenants()).sum();
    }

    /** Double bac : chaque bac couvre la consommation entre deux tournées, en contenants entiers. */
    static LigneBordDeLigne ligne(AffectationArticle aff, AnalyseArticle a, double frequence, double heures) {
        double d = a.consommationAnnuelle() / ServiceAnalyse.JOURS_OUVRES_AN;
        double besoin = d * frequence / heures;
        boolean connu = aff.conditionnement() != null;
        double cond = connu ? aff.conditionnement() : Math.max(1, Math.ceil(besoin - EPSILON));
        int parBac = Math.max(1, (int) Math.ceil(besoin / cond - EPSILON));
        int contenants = d <= EPSILON ? 0 : 2 * parBac;
        Double lot = a.cible().tailleLot();
        Double coherent = lot == null || !connu ? null : lotCoherent(lot, cond);
        if (coherent != null && Math.abs(coherent - lot) < EPSILON) {
            coherent = null;
        }
        return new LigneBordDeLigne(a.code(), a.site(), a.designation(), a.unite(), a.segment(), d, cond, connu, parBac,
                parBac * cond, contenants, d / cond, lot, coherent, aff.emplacementMagasin(), Math.max(0, a.stockFinal()));
    }

    private static List<String> recommandations(PosteTravail poste, Statut statut, Double utilisation, Double attente,
                                                Integer place, int necessaires, double f, double retenue, boolean sature,
                                                List<LigneBordDeLigne> lignes, List<AffectationArticle> affectations,
                                                Map<CleArticle, AnalyseArticle> parCle, double h) {
        List<String> r = new ArrayList<>();
        if (statut == Statut.GOULOT) {
            r.add("Goulot de l'atelier : une heure perdue ici est perdue pour toute l'usine. Son bord de ligne ne doit "
                    + "jamais être vide : servez-le en priorité à chaque tournée.");
            if (attente != null) {
                r.add(String.format(Locale.FRANCE, "Gardez devant lui un tampon d'encours régulier (aujourd'hui %s jour(s) "
                        + "d'attente) et ne lancez en amont que ce qu'il peut absorber (tambour-tampon-corde).", nombre(attente)));
            }
            if (utilisation != null && utilisation > 1 + EPSILON) {
                r.add(String.format(Locale.FRANCE, "Charge supérieure de %d %% à la capacité : l'encours grossit de %s par jour. "
                                + "Heures supplémentaires, équipe en plus, sous-traitance ou lissage de la charge.",
                        Math.round((utilisation - 1) * 100), nombre(poste.chargeJour() - poste.capaciteJour())));
            }
        } else if (statut == Statut.TENSION) {
            r.add(String.format(Locale.FRANCE, "Sous tension (%d %% de la capacité) : le moindre aléa le transforme en goulot.",
                    Math.round(utilisation * 100)));
        }
        if (statut != Statut.GOULOT && attente != null && attente > 2) {
            r.add(String.format(Locale.FRANCE, "%s jours d'encours devant un poste qui n'est pas le goulot : l'excès vient "
                    + "de l'amont. Lancez au rythme du goulot et réduisez les lots de fabrication.", nombre(attente)));
        }
        if (sature) {
            r.add(String.format(Locale.FRANCE, "Bord de ligne trop petit : même avec une tournée toutes les 30 min, il faut %d "
                    + "emplacements pour %d. Réduisez le conditionnement des articles les plus consommés, livrez les "
                    + "articles peu consommés en kit, ou gagnez de la place.", necessaires, place));
        } else if (retenue < f - EPSILON) {
            r.add(String.format(Locale.FRANCE, "Avec %d emplacements, une tournée toutes les %s h ne suffit pas : passez à "
                    + "une tournée toutes les %s h (%s par jour).", place, nombre(f), nombre(retenue), nombre(h / retenue)));
        } else if (place != null && necessaires > 0 && f * 2 <= h
                && emplacements(affectations, parCle, f * 2, h) <= place) {
            r.add(String.format(Locale.FRANCE, "La place permet d'espacer les tournées à %s h : moitié moins de trajets cariste.",
                    nombre(f * 2)));
        }
        long incoherents = lignes.stream().filter(l -> l.lotCoherent() != null).count();
        if (incoherents > 0) {
            r.add(incoherents + " article(s) ont un lot fournisseur qui n'est pas un multiple du conditionnement : "
                    + "arrondissez-le pour ne pas recevoir de contenant entamé.");
        }
        long sansConditionnement = lignes.stream().filter(l -> !l.conditionnementConnu()).count();
        if (sansConditionnement > 0) {
            r.add(sansConditionnement + " article(s) sans conditionnement connu : koob suppose un contenant taillé "
                    + "pour une tournée. Renseignez-le pour des bacs réalistes.");
        }
        return r;
    }

    private static String nombre(double v) {
        return Math.abs(v - Math.rint(v)) < 0.05 ? String.format(Locale.FRANCE, "%,.0f", v)
                : String.format(Locale.FRANCE, "%,.1f", v);
    }
}
