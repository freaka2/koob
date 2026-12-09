package com.koob.domaine.port.entrant;

import com.koob.domaine.modele.CleArticle;
import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.echelonnement.Ajustement;
import com.koob.domaine.modele.echelonnement.Echelonnement;
import com.koob.domaine.modele.echelonnement.OptionsEchelonnement;
import com.koob.domaine.modele.echelonnement.PlanEchelonnement;

import java.util.List;

/** Cas d'usage : revoir l'échelonnement des commandes ouvertes pour ne recevoir que ce dont on a besoin, quand on en a besoin. */
public interface EchelonnerCommandes {

    /** Tous les articles ayant des commandes ouvertes (dans le périmètre), avec ce que le rééchelonnement rapporterait. */
    PlanEchelonnement plan(ParametresAnalyse parametres, OptionsEchelonnement options);

    /**
     * Proposition détaillée pour un article.
     *
     * @param ajustements corrections de l'utilisateur, appliquées par-dessus la proposition ; vide = proposition brute
     */
    Echelonnement article(CleArticle article, ParametresAnalyse parametres, OptionsEchelonnement options,
                          List<Ajustement> ajustements);
}
