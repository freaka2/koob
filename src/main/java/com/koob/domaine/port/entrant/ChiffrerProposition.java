package com.koob.domaine.port.entrant;

import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.proposition.ChiffrageProposition;
import com.koob.domaine.modele.proposition.HypothesesRetour;
import com.koob.domaine.modele.proposition.LigneOffre;

import java.util.List;

/** Cas d'usage : chiffrer l'accompagnement proposé et son retour sur investissement, sur les données du client. */
public interface ChiffrerProposition {

    int NB_LIGNES_MAX = 30;

    /**
     * @param parametres réglages de l'analyse ; ceux par défaut si nuls
     * @param hypotheses prudence du calcul ; {@link HypothesesRetour#PAR_DEFAUT} si nulles
     * @throws IllegalArgumentException si l'offre est vide, trop longue ou mal bornée
     */
    ChiffrageProposition chiffrer(ParametresAnalyse parametres, List<LigneOffre> lignes, HypothesesRetour hypotheses);
}
