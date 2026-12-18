package com.koob.domaine.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.koob.domaine.modele.exemple.SecteurExemple;
import com.koob.domaine.modele.historique.PointHistorique;
import com.koob.domaine.modele.suivi.Accompagnement;
import com.koob.domaine.modele.suivi.AvancementObjectif;
import com.koob.domaine.modele.suivi.CompteRendu;
import com.koob.domaine.modele.suivi.Engagement;
import com.koob.domaine.modele.suivi.IndicateurSuivi;
import com.koob.domaine.modele.suivi.Releve;
import com.koob.domaine.modele.suivi.SaisieCompteRendu;
import com.koob.domaine.modele.suivi.SaisieEngagement;
import com.koob.domaine.modele.suivi.StatutObjectif;
import com.koob.domaine.modele.suivi.SuiviAccompagnement;
import com.koob.domaine.port.entrant.SuivreAccompagnement;
import com.koob.domaine.port.entrant.SuivreHistorique;
import com.koob.domaine.port.sortant.DepotAccompagnement;

/**
 * Suivi mensuel d'un accompagnement. Les indicateurs viennent de l'historique des imports : chaque nouvelle extraction
 * envoyée par le client ajoute un point à la trajectoire, sans rien saisir.
 */
public final class ServiceSuiviAccompagnement implements SuivreAccompagnement {

    /** Durée d'un accompagnement quand elle n'est pas donnée : celle du suivi mensuel de la proposition. */
    static final int DUREE_PAR_DEFAUT = 6;
    /** Écart toléré entre l'avancement et la trajectoire avant de parler de retard. */
    static final double TOLERANCE = 0.10;

    private final DepotAccompagnement depot;
    private final SuivreHistorique historique;
    private final Clock horloge;

    public ServiceSuiviAccompagnement(DepotAccompagnement depot, SuivreHistorique historique, Clock horloge) {
        this.depot = depot;
        this.historique = historique;
        this.horloge = horloge;
    }

    private LocalDate aujourdhui() {
        return LocalDate.ofInstant(horloge.instant(), horloge.getZone());
    }

    private List<Releve> releves() {
        return historique.lister().stream().map(Releve::de).toList();
    }

    @Override
    public SuiviAccompagnement suivre() {
        List<Releve> releves = releves();
        return depot.lire().map(a -> calculer(a, releves))
                .orElseGet(() -> new SuiviAccompagnement(null, 0, releves.isEmpty() ? null : releves.getLast(),
                        List.of(), List.of(), List.of()));
    }

    /**
     * Tableau de bord d'un accompagnement sur les relevés de l'historique. Tout se mesure à la date des dernières
     * données : rang du mois, part de la durée écoulée et avancement parlent du même jour.
     */
    static SuiviAccompagnement calculer(Accompagnement a, List<Releve> releves) {
        Engagement e = a.engagement();
        List<Releve> serie = new ArrayList<>();
        serie.add(e.reference());
        releves.stream().filter(r -> r.au().isAfter(e.reference().au()))
                .sorted(Comparator.comparing(Releve::au)).forEach(serie::add);
        Releve actuel = serie.getLast();
        double attendu = attendu(e, actuel.au());
        List<AvancementObjectif> objectifs = new ArrayList<>();
        e.cibles().forEach((indicateur, cible) -> {
            Double ref = e.reference().valeur(indicateur);
            Double val = actuel.valeur(indicateur);
            Double avancement = avancement(indicateur, ref, val, cible);
            objectifs.add(new AvancementObjectif(indicateur, ref, val, cible, avancement, attendu,
                    statut(avancement, attendu)));
        });
        return new SuiviAccompagnement(e, moisEnCours(e, actuel.au()), actuel, objectifs, serie, a.comptesRendus());
    }

    /** Part de la durée de l'accompagnement écoulée à une date, entre 0 et 1. */
    static double attendu(Engagement e, LocalDate au) {
        double total = ChronoUnit.DAYS.between(e.debut(), e.fin());
        double ecoule = ChronoUnit.DAYS.between(e.debut(), au);
        return Math.clamp(ecoule / total, 0.0, 1.0);
    }

    /**
     * Part du chemin parcouru de la référence à la cible : (référence − actuel) / (référence − cible) pour un
     * indicateur à faire baisser, (actuel − référence) / (cible − référence) pour un indicateur à faire monter.
     * Nul si une valeur manque, ou si la cible n'améliore pas la référence.
     */
    static Double avancement(IndicateurSuivi indicateur, Double reference, Double actuel, Double cible) {
        if (reference == null || actuel == null || cible == null) {
            return null;
        }
        double chemin = indicateur.aBaisser() ? reference - cible : cible - reference;
        if (chemin <= 0) {
            return null;
        }
        return (indicateur.aBaisser() ? reference - actuel : actuel - reference) / chemin;
    }

    /** Atteint à 100 % ; dans la trajectoire jusqu'à dix points sous la part de durée écoulée ; en retard au-delà. */
    static StatutObjectif statut(Double avancement, double attendu) {
        if (avancement == null) {
            return StatutObjectif.NON_MESURABLE;
        }
        if (avancement >= 1) {
            return StatutObjectif.ATTEINT;
        }
        return avancement >= attendu - TOLERANCE ? StatutObjectif.DANS_LA_TRAJECTOIRE : StatutObjectif.EN_RETARD;
    }

    /** Rang du mois en cours (1 le premier mois), borné à la durée ; 0 avant le début. */
    static int moisEnCours(Engagement e, LocalDate jour) {
        if (jour.isBefore(e.debut())) {
            return 0;
        }
        return (int) Math.min(e.dureeMois(), ChronoUnit.MONTHS.between(e.debut(), jour) + 1);
    }

    @Override
    public SuiviAccompagnement engager(SaisieEngagement saisie) {
        if (saisie == null) {
            throw new IllegalArgumentException("Engagement manquant");
        }
        Optional<Accompagnement> existant = depot.lire();
        Releve reference = saisie.reference();
        if (reference == null) {
            List<Releve> releves = releves();
            if (releves.isEmpty()) {
                throw new IllegalArgumentException(
                        "Aucune référence : importez une extraction ou saisissez les chiffres de départ");
            }
            reference = releves.getLast();
        }
        Instant maintenant = horloge.instant();
        Engagement e = new Engagement(saisie.client(), saisie.consultant(),
                saisie.debut() == null ? aujourdhui() : saisie.debut(),
                saisie.dureeMois() == null ? DUREE_PAR_DEFAUT : saisie.dureeMois(), reference, saisie.cibles(),
                existant.map(a -> a.engagement().creeLe()).orElse(maintenant), maintenant);
        depot.enregistrer(new Accompagnement(e, existant.map(Accompagnement::comptesRendus).orElse(List.of())));
        return suivre();
    }

    @Override
    public void terminer() {
        depot.supprimer();
    }

    private Accompagnement exiger() {
        return depot.lire().orElseThrow(() -> new IllegalArgumentException(
                "Aucun accompagnement engagé : posez d'abord la référence et les objectifs"));
    }

    @Override
    public SuiviAccompagnement rendreCompte(String mois, SaisieCompteRendu saisie) {
        Accompagnement a = exiger();
        String m = CompteRendu.mois(mois).toString();
        SaisieCompteRendu s = saisie == null ? new SaisieCompteRendu(null, null, null, null) : saisie;
        Instant maintenant = horloge.instant();
        Instant creeLe = a.comptesRendus().stream().filter(c -> c.mois().equals(m)).findFirst()
                .map(CompteRendu::creeLe).orElse(maintenant);
        List<CompteRendu> liste = new ArrayList<>(a.comptesRendus().stream().filter(c -> !c.mois().equals(m)).toList());
        liste.add(new CompteRendu(m, s.faits(), s.commentaire(), s.recommandations(), s.prochaineRevue(), creeLe,
                maintenant));
        depot.enregistrer(new Accompagnement(a.engagement(), liste));
        return suivre();
    }

    @Override
    public SuiviAccompagnement supprimerCompteRendu(String mois) {
        Accompagnement a = exiger();
        String m = CompteRendu.mois(mois).toString();
        depot.enregistrer(new Accompagnement(a.engagement(),
                a.comptesRendus().stream().filter(c -> !c.mois().equals(m)).toList()));
        return suivre();
    }

    @Override
    public void amorcerExemple(SecteurExemple secteur) {
        List<PointHistorique> points = historique.lister();
        if (depot.lire().isPresent() || points.isEmpty()) {
            return;
        }
        PointHistorique dernier = points.getLast();
        LocalDate debut = dernier.au().minusMonths(3).withDayOfMonth(1);
        Double service = dernier.tauxServiceObserve();
        Releve reference = new Releve(debut, arrondi(dernier.valeurStock() * 1.15), arrondi(dernier.surstockValeur() * 1.45),
                arrondi(dernier.stockDormantValeur() * 1.25), service == null ? null : Math.max(0, service - 0.05));
        Map<IndicateurSuivi, Double> cibles = new EnumMap<>(IndicateurSuivi.class);
        cibles.put(IndicateurSuivi.VALEUR_STOCK, arrondi(reference.valeurStock() * 0.80));
        cibles.put(IndicateurSuivi.SURSTOCK, arrondi(reference.surstockValeur() * 0.50));
        cibles.put(IndicateurSuivi.STOCK_DORMANT, arrondi(reference.stockDormantValeur() * 0.60));
        if (service != null) {
            cibles.put(IndicateurSuivi.TAUX_SERVICE, Math.max(0.97, Math.min(1, reference.tauxService() + 0.03)));
        }
        Instant maintenant = horloge.instant();
        Engagement e = new Engagement(secteur.entreprise(), "", debut, DUREE_PAR_DEFAUT, reference, cibles,
                maintenant, maintenant);
        YearMonth mois = YearMonth.from(dernier.au()).minusMonths(1);
        CompteRendu cr = new CompteRendu(mois.toString(),
                "Paramètres de réapprovisionnement recalculés et saisis dans l'ERP pour les articles de classe A. "
                        + "Point quotidien tenu chaque jour depuis trois semaines.",
                "La valeur du stock baisse, d'abord par le surstock : les commandes suivent les nouveaux paramètres. "
                        + "Le dormant résiste : il demande des décisions de déclassement, pas des commandes.",
                List.of("Traiter les ruptures répétées sur les " + secteur.achat() + " avec la fiche A3 en cours",
                        "Compter puis déclasser les dormants de plus de deux ans",
                        "Tenir la revue hebdomadaire avec le plan d'actions à jour"),
                dernier.au().plusMonths(1), maintenant, maintenant);
        depot.enregistrer(new Accompagnement(e, List.of(cr)));
    }

    private static double arrondi(double v) {
        return Math.round(v);
    }
}
