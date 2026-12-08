package com.koob.domaine.modele.organisation;

import com.koob.domaine.modele.Rejet;

import java.util.List;

/** Bilan d'un import du référentiel : ce qui a été retenu, et les lignes écartées avec leur motif. */
public record ResumeOrganisation(int nbAffectations, int nbApprovisionneurs, int nbPostes, int nbRejets,
                                 List<Rejet> rejets) {
}
