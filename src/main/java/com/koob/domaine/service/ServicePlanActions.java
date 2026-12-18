package com.koob.domaine.service;

import com.koob.domaine.modele.Identifiants;
import com.koob.domaine.modele.plan.ActionPlan;
import com.koob.domaine.modele.plan.BilanActions;
import com.koob.domaine.modele.plan.Rituel;
import com.koob.domaine.modele.plan.SaisieAction;
import com.koob.domaine.modele.plan.StatutAction;
import com.koob.domaine.port.entrant.SuivrePlanActions;
import com.koob.domaine.port.sortant.DepotActions;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Plan d'actions partagé par les rituels : chaque action décidée en réunion (quotidienne, hebdomadaire, mensuelle,
 * gemba) est suivie, d'une réunion à l'autre, jusqu'à ce qu'elle soit faite ou abandonnée.
 */
public final class ServicePlanActions implements SuivrePlanActions {

    /**
     * Ouvertes d'abord, de l'échéance la plus proche à la plus lointaine (sans échéance en dernier) ; puis les closes,
     * les plus récemment touchées d'abord.
     */
    private static final Comparator<ActionPlan> ORDRE = Comparator
            .comparing((ActionPlan a) -> !a.statut().ouverte())
            .thenComparing(a -> a.statut().ouverte() ? a.echeance() : null,
                    Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(ActionPlan::modifieLe, Comparator.reverseOrder())
            .thenComparing(ActionPlan::id);

    private final DepotActions depot;
    private final Clock horloge;

    public ServicePlanActions(DepotActions depot, Clock horloge) {
        this.depot = depot;
        this.horloge = horloge;
    }

    private LocalDate aujourdhui() {
        return LocalDate.ofInstant(horloge.instant(), horloge.getZone());
    }

    @Override
    public List<ActionPlan> lister() {
        return depot.lister().stream().sorted(ORDRE).toList();
    }

    @Override
    public ActionPlan ajouter(SaisieAction saisie) {
        Instant maintenant = horloge.instant();
        String base = Identifiants.nouveau("action " + (saisie.titre() == null ? "" : saisie.titre()), maintenant);
        String id = base;
        for (int i = 2; depot.obtenir(id).isPresent(); i++) {
            id = base + "-" + i;
        }
        StatutAction statut = saisie.statut() == null ? StatutAction.A_FAIRE : saisie.statut();
        ActionPlan action = new ActionPlan(id, saisie.titre(), saisie.responsable(), saisie.echeance(), statut,
                saisie.rituel(), saisie.code(), saisie.site(), saisie.commentaire(), maintenant, maintenant,
                statut == StatutAction.FAITE ? aujourdhui() : null);
        depot.enregistrer(action);
        return action;
    }

    @Override
    public ActionPlan modifier(String id, SaisieAction saisie) {
        ActionPlan avant = exiger(id);
        StatutAction statut = saisie.statut() == null ? avant.statut() : saisie.statut();
        ActionPlan apres = new ActionPlan(avant.id(), saisie.titre(), saisie.responsable(), saisie.echeance(), statut,
                saisie.rituel() == null ? avant.rituel() : saisie.rituel(), saisie.code(), saisie.site(),
                saisie.commentaire(), avant.creeLe(), horloge.instant(), faiteLe(avant, statut));
        depot.enregistrer(apres);
        return apres;
    }

    @Override
    public ActionPlan changerStatut(String id, StatutAction statut) {
        if (statut == null) {
            throw new IllegalArgumentException("Statut obligatoire");
        }
        ActionPlan a = exiger(id);
        ActionPlan apres = new ActionPlan(a.id(), a.titre(), a.responsable(), a.echeance(), statut, a.rituel(),
                a.code(), a.site(), a.commentaire(), a.creeLe(), horloge.instant(), faiteLe(a, statut));
        depot.enregistrer(apres);
        return apres;
    }

    /** Le jour où l'action est passée à « faite » ; il ne change plus tant qu'elle le reste. */
    private LocalDate faiteLe(ActionPlan avant, StatutAction statut) {
        if (statut != StatutAction.FAITE) {
            return null;
        }
        return avant.statut() == StatutAction.FAITE && avant.faiteLe() != null ? avant.faiteLe() : aujourdhui();
    }

    private ActionPlan exiger(String id) {
        return depot.obtenir(Identifiants.exiger(id, "action"))
                .orElseThrow(() -> new IllegalArgumentException("Action introuvable : " + id));
    }

    @Override
    public void supprimer(String id) {
        depot.supprimer(Identifiants.exiger(id, "action"));
    }

    @Override
    public BilanActions bilan() {
        LocalDate jour = aujourdhui();
        LocalDate finSemaine = jour.plusDays(6);
        LocalDate debutPeriode = jour.minusDays(BilanActions.JOURS_PERIODE - 1L);
        List<ActionPlan> actions = depot.lister();
        int ouvertes = 0;
        int enRetard = 0;
        int semaine = 0;
        int faites = 0;
        int avecEcheance = 0;
        int aLHeure = 0;
        Map<String, int[]> charges = new LinkedHashMap<>();
        for (ActionPlan a : actions) {
            if (a.statut().ouverte()) {
                ouvertes++;
                boolean retard = a.enRetard(jour);
                enRetard += retard ? 1 : 0;
                if (a.echeance() != null && !a.echeance().isBefore(jour) && !a.echeance().isAfter(finSemaine)) {
                    semaine++;
                }
                int[] c = charges.computeIfAbsent(a.responsable(), r -> new int[2]);
                c[0]++;
                c[1] += retard ? 1 : 0;
            } else if (a.statut() == StatutAction.FAITE && a.faiteLe() != null
                    && !a.faiteLe().isBefore(debutPeriode) && !a.faiteLe().isAfter(jour)) {
                faites++;
                if (a.echeance() != null) {
                    avecEcheance++;
                    aLHeure += a.faiteALHeure() ? 1 : 0;
                }
            }
        }
        List<BilanActions.Charge> responsables = charges.entrySet().stream()
                .map(e -> new BilanActions.Charge(e.getKey(), e.getValue()[0], e.getValue()[1]))
                .sorted(Comparator.comparingInt(BilanActions.Charge::nbEnRetard).reversed()
                        .thenComparing(Comparator.comparingInt(BilanActions.Charge::nbOuvertes).reversed())
                        .thenComparing(BilanActions.Charge::responsable))
                .toList();
        Double tenue = avecEcheance == 0 ? null : (double) aLHeure / avecEcheance;
        return new BilanActions(jour, ouvertes, enRetard, semaine, faites, tenue, responsables);
    }

    @Override
    public int amorcerExemple(com.koob.domaine.modele.exemple.SecteurExemple secteur) {
        if (!depot.lister().isEmpty()) {
            return 0;
        }
        LocalDate j = aujourdhui();
        List<SaisieAction> exemples = List.of(
                new SaisieAction("Relancer le fournisseur des " + secteur.achat() + " : deux livraisons en retard cette semaine",
                        "Approvisionneur", j.minusDays(1), Rituel.QUOTIDIEN, "", "", "", null),
                new SaisieAction("Corriger dans l'ERP les délais fournisseurs signalés par koob",
                        "Responsable appro", j.plusDays(3), Rituel.HEBDOMADAIRE, "", "", "", StatutAction.EN_COURS),
                new SaisieAction("Compter le stock des références dormantes de l'allée C avant de les déclasser",
                        "Magasinier", j.plusDays(5), Rituel.GEMBA, "", "", "", null),
                new SaisieAction("Présenter au comité de direction la baisse du stock de sécurité des articles CZ",
                        "Responsable supply chain", j.plusDays(20), Rituel.MENSUEL, "", "", "", null),
                new SaisieAction("Mettre à jour le tableau d'indicateurs " + secteur.lieu(),
                        "Chef d'atelier", j, Rituel.QUOTIDIEN, "", "", "", StatutAction.FAITE));
        exemples.forEach(this::ajouter);
        return exemples.size();
    }
}
