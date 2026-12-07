package com.koob.domaine.port.entrant;

import com.koob.domaine.modele.FichierExtraction;
import com.koob.domaine.modele.appro.ApercuReceptions;
import com.koob.domaine.modele.appro.ChampReception;
import com.koob.domaine.modele.appro.ResumeReceptions;

import java.util.Map;

/** Cas d'usage : charger les réceptions de commandes d'achat, pour mesurer délais réels et ponctualité fournisseurs. */
public interface ImporterReceptions {

    ApercuReceptions apercu(FichierExtraction fichier);

    /**
     * Remplace les réceptions chargées.
     *
     * @param colonnes colonne de chaque champ ; vide = reconnaissance automatique des en-têtes
     */
    ResumeReceptions importer(FichierExtraction fichier, Map<ChampReception, String> colonnes);
}
