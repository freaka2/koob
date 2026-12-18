package com.koob.domaine.port.entrant;

import com.koob.domaine.modele.maturite.ImportReponses;
import com.koob.domaine.modele.maturite.ReferentielMaturite;
import com.koob.domaine.modele.maturite.ResultatMaturite;
import com.koob.domaine.modele.maturite.SaisieEvaluation;

import java.util.List;

/** Cas d'usage : l'auto-évaluation de maturité, que le dirigeant remplit en cinq minutes. */
public interface EvaluerMaturite {

    ReferentielMaturite referentiel();

    /** Toutes les évaluations lues, la plus récente d'abord. */
    List<ResultatMaturite> lister();

    /** @throws IllegalArgumentException si l'évaluation n'existe pas */
    ResultatMaturite obtenir(String id);

    ResultatMaturite enregistrer(SaisieEvaluation saisie);

    /** @throws IllegalArgumentException si l'évaluation n'existe pas */
    ResultatMaturite modifier(String id, SaisieEvaluation saisie);

    void supprimer(String id);

    /**
     * Enregistre l'évaluation renvoyée par un questionnaire rempli à distance, d'après son code de réponses (le code
     * seul ou tout l'e-mail qui le contient). Le même code importé deux fois ne crée pas de doublon.
     *
     * @throws IllegalArgumentException si le code manque, est abîmé ou porte des réponses invalides
     */
    ImportReponses importer(String texte);

    /**
     * Pose deux évaluations d'exemple d'une même entreprise, à six mois d'écart, s'il n'y en a aucune : la démonstration
     * montre un résultat et son évolution.
     *
     * @return nombre d'évaluations posées
     */
    default int amorcerExemple() {
        return amorcerExemple(com.koob.domaine.modele.exemple.SecteurExemple.MECANIQUE);
    }

    /** Comme {@link #amorcerExemple()}, avec le vocabulaire du secteur de l'exemple chargé. */
    int amorcerExemple(com.koob.domaine.modele.exemple.SecteurExemple secteur);
}
