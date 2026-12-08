package com.koob.domaine.modele.scenario;

/**
 * Coûts que koob ne calcule pas et que l'utilisateur chiffre lui-même pour le scénario.
 *
 * @param transportAnnuel   transport et navettes supplémentaires (ou évités, en négatif), en €/an
 * @param autresCoutsAnnuels loyers, personnel, systèmes... (écart par rapport à aujourd'hui), en €/an
 * @param investissement    dépense ponctuelle : bâtiment, rayonnages, déménagement, projet SI, en €
 */
public record CoutsScenario(double transportAnnuel, double autresCoutsAnnuels, double investissement) {

    public static final CoutsScenario AUCUN = new CoutsScenario(0, 0, 0);

    public CoutsScenario {
        if (investissement < 0) {
            throw new IllegalArgumentException("L'investissement ne peut pas être négatif");
        }
    }
}
