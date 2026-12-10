package com.koob.domaine.port.entrant;

import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.appro.FiabiliteFournisseurs;
import com.koob.domaine.modele.decision.ExportErp;

/** Cas d'usage : comparer le délai réel des fournisseurs au délai prévu et corriger celui de l'ERP. */
public interface MesurerFiabiliteFournisseurs {

    FiabiliteFournisseurs fiabilite(ParametresAnalyse parametres);

    /**
     * Délais à corriger dans l'ERP, au format du mapping choisi (noms de colonnes, séparateur décimal).
     *
     * @throws IllegalArgumentException s'il n'y a aucun délai à corriger
     */
    ExportErp exporterDelais(ParametresAnalyse parametres, String idMapping);
}
