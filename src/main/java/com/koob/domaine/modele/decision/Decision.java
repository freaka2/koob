package com.koob.domaine.modele.decision;

import com.koob.domaine.modele.Identifiants;
import com.koob.domaine.modele.analyse.ParametresAnalyse;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Décision de gestion tracée : son contexte (processus, hypothèses, scénario), les paramètres
 * article par article, l'effet attendu et l'historique de ses statuts.
 *
 * @param parametres       réglages de l'analyse qui a produit les cibles, pour la rejouer
 * @param periodeDu        début de la période analysée lors de la proposition
 * @param periodeAu        fin de cette période : la mesure des gains se fait après la date d'application
 * @param dateApplication  date à laquelle les paramètres ont été chargés dans l'ERP
 */
public record Decision(String id, String titre, ProcessusDecisionnel processus, StatutDecision statut, String auteur,
                       String hypotheses, String scenarioId, String scenarioLibelle, ParametresAnalyse parametres,
                       LocalDate periodeDu, LocalDate periodeAu, List<LigneDecision> lignes, Impact attendu,
                       LocalDate dateApplication, List<Evenement> historique, Instant creeLe) {

    public Decision {
        Identifiants.exiger(id, "décision");
        if (titre == null || titre.isBlank()) {
            throw new IllegalArgumentException("La décision doit avoir un titre");
        }
        titre = titre.strip();
        processus = processus == null ? ProcessusDecisionnel.AUTRE : processus;
        statut = statut == null ? StatutDecision.PROPOSEE : statut;
        lignes = lignes == null ? List.of() : List.copyOf(lignes);
        historique = historique == null ? List.of() : List.copyOf(historique);
        attendu = attendu == null ? Impact.de(lignes) : attendu;
    }

    public Decision avecStatut(StatutDecision nouveau, LocalDate application, Evenement evenement) {
        List<Evenement> trace = new java.util.ArrayList<>(historique);
        trace.add(evenement);
        return new Decision(id, titre, processus, nouveau, auteur, hypotheses, scenarioId, scenarioLibelle, parametres,
                periodeDu, periodeAu, lignes, attendu, application, trace, creeLe);
    }
}
