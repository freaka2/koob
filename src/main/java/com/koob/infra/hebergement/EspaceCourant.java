package com.koob.infra.hebergement;

import com.koob.domaine.port.sortant.DepotDecisions;
import com.koob.domaine.port.sortant.DepotHistorique;
import com.koob.domaine.port.sortant.DepotNotes;
import com.koob.domaine.port.sortant.DepotActions;
import com.koob.domaine.port.sortant.DepotEvaluations;
import com.koob.domaine.port.sortant.DepotFichesA3;
import com.koob.domaine.port.sortant.DepotAccompagnement;
import com.koob.domaine.port.sortant.DepotMappings;
import com.koob.domaine.port.sortant.DepotOrganisation;
import com.koob.domaine.port.sortant.DepotScenarios;
import com.koob.infra.duckdb.StockageCube;

/** Dépôts de l'espace ouvert par la requête en cours (un fil d'exécution = une requête). */
final class EspaceCourant {

    record Depots(StockageCube cube, DepotMappings mappings, DepotScenarios scenarios, DepotDecisions decisions,
                  DepotOrganisation organisation, DepotHistorique historique, DepotNotes notes,
                  DepotActions actions, DepotEvaluations evaluations, DepotFichesA3 fichesA3,
                  DepotAccompagnement accompagnement, Correspondances correspondances) {
    }

    private static final ThreadLocal<Depots> COURANT = new ThreadLocal<>();

    private EspaceCourant() {
    }

    static void definir(Depots depots) {
        COURANT.set(depots);
    }

    static void effacer() {
        COURANT.remove();
    }

    static Depots exiger() {
        Depots d = COURANT.get();
        if (d == null) {
            throw new IllegalStateException("Aucun espace de travail ouvert pour cette requête");
        }
        return d;
    }
}
