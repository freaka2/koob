package com.koob.domaine.modele.reseau;

import java.time.LocalDate;
import java.util.List;

/** Diagnostic de l'existant, première étape d'un schéma directeur : indicateurs par site et potentiel de mutualisation. */
public record DiagnosticReseau(LocalDate du, LocalDate au, List<IndicateursSite> sites, Mutualisation mutualisation) {

    public DiagnosticReseau {
        sites = List.copyOf(sites);
    }
}
