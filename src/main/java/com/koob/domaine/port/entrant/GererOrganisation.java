package com.koob.domaine.port.entrant;

import com.koob.domaine.modele.FichierExtraction;
import com.koob.domaine.modele.organisation.AffectationArticle;
import com.koob.domaine.modele.organisation.Organisation;
import com.koob.domaine.modele.organisation.PosteTravail;
import com.koob.domaine.modele.organisation.ResumeOrganisation;

/** Cas d'usage : décrire qui gère quoi (portefeuilles) et où c'est consommé (postes, bord de ligne). */
public interface GererOrganisation {

    Organisation organisation();

    /** Remplace les affectations (article → approvisionneur, poste, conditionnement, emplacement). */
    ResumeOrganisation importerAffectations(FichierExtraction fichier);

    /** Remplace les postes de travail (place en bord de ligne, tournées, capacité, charge, encours). */
    ResumeOrganisation importerPostes(FichierExtraction fichier);

    Organisation enregistrerPoste(PosteTravail poste);

    Organisation enregistrerAffectation(AffectationArticle affectation);
}
