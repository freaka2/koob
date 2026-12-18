package com.koob.domaine.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.koob.domaine.modele.Identifiants;
import com.koob.domaine.modele.exemple.SecteurExemple;
import com.koob.domaine.modele.plan.ActionPlan;
import com.koob.domaine.modele.plan.Rituel;
import com.koob.domaine.modele.plan.SaisieAction;
import com.koob.domaine.modele.plan.StatutAction;
import com.koob.domaine.modele.probleme.Efficacite;
import com.koob.domaine.modele.probleme.FicheA3;
import com.koob.domaine.modele.probleme.Objectif;
import com.koob.domaine.modele.probleme.PhasePdca;
import com.koob.domaine.modele.probleme.SaisieA3;
import com.koob.domaine.modele.probleme.SuiviA3;
import com.koob.domaine.port.entrant.ResoudreProblemes;
import com.koob.domaine.port.entrant.SuivrePlanActions;
import com.koob.domaine.port.sortant.DepotFichesA3;

/**
 * Résolution de problème au format A3. La phase PDCA n'est pas saisie : elle se lit dans la fiche et dans l'état de
 * ses contre-mesures au plan d'actions, si bien qu'une action close en réunion fait avancer la fiche.
 */
public final class ServiceResolutionProblemes implements ResoudreProblemes {

    /** Moins de deux réponses, ce n'est pas encore une analyse des causes. */
    static final int NB_POURQUOI_MIN = 2;

    private final DepotFichesA3 depot;
    private final SuivrePlanActions plan;
    private final Clock horloge;

    public ServiceResolutionProblemes(DepotFichesA3 depot, SuivrePlanActions plan, Clock horloge) {
        this.depot = depot;
        this.plan = plan;
        this.horloge = horloge;
    }

    private LocalDate aujourdhui() {
        return LocalDate.ofInstant(horloge.instant(), horloge.getZone());
    }

    /**
     * Phase de la fiche :
     * <ol>
     *   <li>verdict « efficace » : close si la solution est généralisée, sinon à généraliser (ACT) ;</li>
     *   <li>une contre-mesure ouverte : DO ;</li>
     *   <li>des contre-mesures faites, sans verdict : CHECK ;</li>
     *   <li>sinon (aucune contre-mesure retenue, toutes abandonnées, ou verdict « non efficace ») : PLAN.</li>
     * </ol>
     */
    static PhasePdca phase(FicheA3 fiche, List<ActionPlan> contreMesures) {
        if (fiche.efficacite() == Efficacite.EFFICACE) {
            return fiche.standardisation().isEmpty() ? PhasePdca.ACT : PhasePdca.CLOS;
        }
        if (contreMesures.stream().anyMatch(a -> a.statut().ouverte())) {
            return PhasePdca.DO;
        }
        boolean faites = contreMesures.stream().anyMatch(a -> a.statut() == StatutAction.FAITE);
        return faites && fiche.efficacite() == null ? PhasePdca.CHECK : PhasePdca.PLAN;
    }

    /** Ce qui manque pour avancer, dans l'ordre de la fiche. */
    static List<String> aCompleter(FicheA3 f, PhasePdca phase) {
        List<String> manques = new ArrayList<>();
        switch (phase) {
            case PLAN -> {
                if (f.situation().isEmpty()) {
                    manques.add("Situation actuelle");
                }
                if (!f.objectif().mesurable()) {
                    manques.add("Objectif mesurable (indicateur et cible)");
                }
                if (f.pourquoi().stream().filter(p -> !p.isEmpty()).count() < NB_POURQUOI_MIN) {
                    manques.add("Analyse des causes (deux « pourquoi » au moins)");
                }
                if (f.causeRacine().isEmpty()) {
                    manques.add("Cause racine");
                }
                manques.add(f.efficacite() == Efficacite.NON_EFFICACE ? "Nouvelles contre-mesures" : "Contre-mesures");
            }
            case DO -> {
                // Rien à saisir : les contre-mesures avancent dans le plan d'actions.
            }
            case CHECK -> {
                if (f.resultat().isEmpty()) {
                    manques.add("Résultat mesuré");
                }
                manques.add("Verdict : efficace ou non");
            }
            case ACT -> manques.add("Standardisation");
            case CLOS -> {
                // Fiche terminée.
            }
        }
        return manques;
    }

    private SuiviA3 suivre(FicheA3 fiche, Map<String, ActionPlan> actions) {
        LocalDate jour = aujourdhui();
        List<ActionPlan> contreMesures = fiche.contreMesures().stream()
                .map(actions::get).filter(a -> a != null).toList();
        PhasePdca phase = phase(fiche, contreMesures);
        int ouvertes = (int) contreMesures.stream().filter(a -> a.statut().ouverte()).count();
        int retard = (int) contreMesures.stream().filter(a -> a.enRetard(jour)).count();
        return new SuiviA3(fiche, phase, contreMesures, ouvertes, retard, aCompleter(fiche, phase));
    }

    private Map<String, ActionPlan> actions() {
        Map<String, ActionPlan> parId = new HashMap<>();
        plan.lister().forEach(a -> parId.put(a.id(), a));
        return parId;
    }

    @Override
    public List<SuiviA3> lister() {
        Map<String, ActionPlan> actions = actions();
        return depot.lister().stream().map(f -> suivre(f, actions))
                .sorted(Comparator.comparing(SuiviA3::phase)
                        .thenComparing(s -> s.fiche().modifieLe(), Comparator.reverseOrder())
                        .thenComparing(s -> s.fiche().id()))
                .toList();
    }

    @Override
    public SuiviA3 obtenir(String id) {
        return suivre(exiger(id), actions());
    }

    @Override
    public SuiviA3 creer(SaisieA3 s) {
        Instant maintenant = horloge.instant();
        String base = Identifiants.nouveau("a3 " + (s.titre() == null ? "" : s.titre()), maintenant);
        String id = base;
        for (int i = 2; depot.obtenir(id).isPresent(); i++) {
            id = base + "-" + i;
        }
        FicheA3 fiche = new FicheA3(id, s.titre(), s.responsable(), s.code(), s.site(), s.contexte(), s.situation(),
                s.objectif(), s.pourquoi(), s.causeRacine(), List.of(), s.efficacite(), s.resultat(),
                s.standardisation(), maintenant, maintenant);
        depot.enregistrer(fiche);
        return suivre(fiche, actions());
    }

    @Override
    public SuiviA3 modifier(String id, SaisieA3 s) {
        FicheA3 avant = exiger(id);
        FicheA3 apres = new FicheA3(avant.id(), s.titre(), s.responsable(), s.code(), s.site(), s.contexte(),
                s.situation(), s.objectif(), s.pourquoi(), s.causeRacine(), avant.contreMesures(), s.efficacite(),
                s.resultat(), s.standardisation(), avant.creeLe(), horloge.instant());
        depot.enregistrer(apres);
        return suivre(apres, actions());
    }

    @Override
    public void supprimer(String id) {
        depot.supprimer(Identifiants.exiger(id, "fiche A3"));
    }

    @Override
    public SuiviA3 ajouterContreMesure(String id, SaisieAction s) {
        FicheA3 fiche = exiger(id);
        if (fiche.contreMesures().size() >= FicheA3.NB_CONTRE_MESURES_MAX) {
            throw new IllegalArgumentException("Trop de contre-mesures (" + FicheA3.NB_CONTRE_MESURES_MAX
                    + " au plus) : découpez le problème");
        }
        boolean article = s.code() == null || s.code().isBlank();
        String commentaire = s.commentaire() == null || s.commentaire().isBlank()
                ? "Contre-mesure de l'A3 « " + fiche.titre() + " »" : s.commentaire();
        ActionPlan action = plan.ajouter(new SaisieAction(s.titre(), s.responsable(), s.echeance(),
                s.rituel() == null ? Rituel.HEBDOMADAIRE : s.rituel(), article ? fiche.code() : s.code(),
                article ? fiche.site() : s.site(), commentaire, s.statut()));
        List<String> ids = new ArrayList<>(fiche.contreMesures());
        ids.add(action.id());
        // Après un verdict « non efficace », une nouvelle contre-mesure ouvre un nouveau tour : il faudra revérifier.
        Efficacite verdict = fiche.efficacite() == Efficacite.NON_EFFICACE ? null : fiche.efficacite();
        FicheA3 apres = fiche.avecContreMesures(ids, verdict, horloge.instant());
        depot.enregistrer(apres);
        return suivre(apres, actions());
    }

    @Override
    public SuiviA3 detacherContreMesure(String id, String idAction) {
        FicheA3 fiche = exiger(id);
        List<String> ids = fiche.contreMesures().stream().filter(a -> !a.equals(idAction)).toList();
        FicheA3 apres = fiche.avecContreMesures(ids, fiche.efficacite(), horloge.instant());
        depot.enregistrer(apres);
        return suivre(apres, actions());
    }

    private FicheA3 exiger(String id) {
        return depot.obtenir(Identifiants.exiger(id, "fiche A3"))
                .orElseThrow(() -> new IllegalArgumentException("Fiche A3 introuvable : " + id));
    }

    @Override
    public int amorcerExemple(SecteurExemple secteur) {
        if (!depot.lister().isEmpty()) {
            return 0;
        }
        LocalDate j = aujourdhui();
        SuiviA3 fiche = creer(new SaisieA3("Ruptures répétées sur les " + secteur.achat(), "Responsable appro", "", "",
                "Chaque rupture arrête le travail " + secteur.lieu() + " et oblige à commander en urgence, au prix fort.",
                "Six ruptures en trois mois sur les " + secteur.achat() + ", alors que leur stock moyen couvre trois "
                        + "semaines de consommation.",
                new Objectif("Ruptures par mois", "2", "0", j.plusMonths(3)),
                List.of("Le stock tombe à zéro avant l'arrivée de la commande.",
                        "La commande arrive dix jours plus tard que prévu.",
                        "Le délai saisi dans l'ERP est de vingt jours, le fournisseur en met trente.",
                        "Personne ne compare le délai réel au délai de l'ERP.",
                        "Aucun rituel ne passe en revue la fiabilité des fournisseurs."),
                "Délais fournisseurs de l'ERP jamais confrontés aux délais réels.",
                null, "", ""));
        String id = fiche.fiche().id();
        ajouterContreMesure(id, new SaisieAction("Corriger dans l'ERP les délais des fournisseurs de " + secteur.achat(),
                "Approvisionneur", j.minusDays(2), Rituel.HEBDOMADAIRE, "", "", "", StatutAction.FAITE));
        ajouterContreMesure(id, new SaisieAction("Passer en revue la fiabilité fournisseurs chaque mois",
                "Responsable appro", j.plusDays(10), Rituel.MENSUEL, "", "", "", StatutAction.EN_COURS));
        return 1;
    }
}
