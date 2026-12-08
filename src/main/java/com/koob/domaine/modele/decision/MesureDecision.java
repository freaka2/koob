package com.koob.domaine.modele.decision;

import java.time.LocalDate;
import java.util.List;

/**
 * Gains réellement obtenus depuis l'application d'une décision, mesurés sur les données importées depuis.
 *
 * @param nbConformesErp      lignes dont le paramétrage ERP correspond à la cible (à 10 % près)
 * @param nbVerifiablesErp    lignes dont l'extraction contient le paramétrage ERP (stock de sécurité ou lot)
 * @param tresorerieRealisee  baisse de la valeur du stock moyen, mesurée
 * @param tauxRealisation     trésorerie réalisée / attendue ; nul si rien n'était attendu
 * @param avertissement       pourquoi la mesure est impossible ou fragile ; nul sinon
 */
public record MesureDecision(String decisionId, LocalDate du, LocalDate au, int joursMesures,
                             int nbLignes, int nbConformesErp, int nbVerifiablesErp,
                             double stockMoyenAvantValeur, double stockMoyenApresValeur, double stockMoyenCibleValeur,
                             double tresorerieRealisee, double tresorerieAttendue, Double tauxRealisation,
                             List<Ligne> lignes, String avertissement) {

    public MesureDecision {
        lignes = lignes == null ? List.of() : List.copyOf(lignes);
    }

    /**
     * @param conformeErp vrai si l'ERP porte les paramètres cibles ; nul si l'extraction ne permet pas de le dire
     */
    public record Ligne(String code, String site, Boolean conformeErp, Double tailleLotErp, Double securiteErp,
                        Double tailleLotCible, double securiteCible, double stockMoyenAvant, Double stockMoyenApres,
                        double stockMoyenCible, double ecartValeur) {
    }
}
