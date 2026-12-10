package com.koob.domaine.port.entrant;

import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.commande.AjustementProposition;
import com.koob.domaine.modele.commande.OptionsProposition;
import com.koob.domaine.modele.commande.PropositionCommandes;
import com.koob.domaine.modele.decision.ExportErp;

import java.util.List;

/** Cas d'usage : passer de l'analyse à l'action, en proposant les commandes du jour au format de l'ERP. */
public interface ProposerCommandes {

    /** Articles passés sous leur point de commande, avec la quantité à commander. */
    PropositionCommandes proposer(ParametresAnalyse parametres, OptionsProposition options);

    /**
     * Fichier de chargement de la proposition, au format du mapping choisi.
     *
     * @param ajustements quantités corrigées à la main ; une quantité nulle retire la ligne
     */
    ExportErp exporter(ParametresAnalyse parametres, OptionsProposition options, String idMapping,
                       List<AjustementProposition> ajustements);
}
