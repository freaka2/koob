package com.koob.domaine.port.sortant;

import com.koob.domaine.modele.organisation.Organisation;

/** Référentiel de l'organisation, conservé d'un import de données à l'autre. */
public interface DepotOrganisation {

    Organisation charger();

    void enregistrer(Organisation organisation);
}
