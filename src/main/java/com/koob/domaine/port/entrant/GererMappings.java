package com.koob.domaine.port.entrant;

import com.koob.domaine.modele.FichierExtraction;
import com.koob.domaine.modele.mapping.ApercuFichier;
import com.koob.domaine.modele.mapping.Mapping;

import java.util.List;

/** Cas d'usage : définir comment les extractions d'un ERP se traduisent dans le modèle interne. */
public interface GererMappings {

    List<Mapping> lister();

    Mapping obtenir(String id);

    /** Crée ou remplace un mapping utilisateur ; un mapping prédéfini ne peut pas être remplacé. */
    Mapping enregistrer(Mapping mapping);

    void supprimer(String id);

    /** Lit un fichier exemple et propose une correspondance de colonnes. */
    ApercuFichier apercu(FichierExtraction fichier);
}
