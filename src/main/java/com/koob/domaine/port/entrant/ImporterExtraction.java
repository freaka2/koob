package com.koob.domaine.port.entrant;

import com.koob.domaine.modele.FichierExtraction;
import com.koob.domaine.modele.ResumeImport;

import java.util.List;

/** Cas d'usage : charger une extraction ERP dans l'entrepôt d'analyse, à travers un mapping. */
public interface ImporterExtraction {

    /**
     * Remplace le jeu de données courant par celui de l'extraction.
     *
     * @param idMapping mapping à appliquer (prédéfini ou défini par l'utilisateur)
     * @param fichiers  un fichier articles et un fichier mouvements
     */
    ResumeImport importer(String idMapping, List<FichierExtraction> fichiers);
}
