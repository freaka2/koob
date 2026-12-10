package com.koob.domaine.modele.analyse;

/** Énumérations et petits types du paramétrage de l'analyse. */
public final class Parametrage {

    private Parametrage() {
    }

    /** Ce qui classe les articles en ABC. */
    /** Ce que mesure le second axe de la matrice (classes XYZ). */
    public enum CritereXyz {
        /** Coefficient de variation de la demande par maille : X régulier, Z erratique. */
        REGULARITE,
        /** Prix unitaire, en tranches : reflet de la taille, du poids ou de la criticité de la pièce. */
        PRIX_UNITAIRE
    }

    public enum CritereAbc {
        /** Valeur consommée (quantité × prix) : le classement de référence. */
        VALEUR,
        QUANTITE,
        /** Nombre de sorties : utile pour dimensionner la manutention et le bord de ligne. */
        NB_SORTIES
    }

    /** Pas de temps sur lequel on mesure la régularité de la demande (XYZ). */
    public enum MailleTemps {
        SEMAINE,
        MOIS
    }

    /** Méthode de calcul de la taille de lot cible. */
    public enum MethodeLot {
        /** Quantité économique de Wilson : √(2 × demande annuelle × coût de commande / coût de possession unitaire). */
        EOQ,
        /** Lot couvrant un nombre fixe de jours ouvrés de consommation (kanban, réappro périodique). */
        COUVERTURE,
        /** Commande au besoin : un lot = la consommation d'un jour de sortie moyen. */
        LOT_POUR_LOT
    }

    /** Lieu de stockage recommandé. */
    public enum Emplacement {
        BORD_DE_LIGNE,
        MAGASIN
    }

    /**
     * Une classe et sa borne supérieure. ABC : pourcentage cumulé du critère (ex. A = 80) ;
     * XYZ : coefficient de variation (ex. X = 0,5). Borne nulle = tout le reste.
     */
    public record Seuil(String classe, Double borne) {

        public Seuil {
            if (classe == null || classe.isBlank()) {
                throw new IllegalArgumentException("Chaque classe doit avoir un nom");
            }
            classe = classe.strip();
            if (borne != null && (borne.isNaN() || borne < 0)) {
                throw new IllegalArgumentException("Borne invalide pour la classe " + classe + " : " + borne);
            }
        }
    }

    /**
     * Politique de gestion appliquée à un segment ABC/XYZ.
     *
     * @param couvertureJours jours ouvrés couverts par un lot (méthode {@link MethodeLot#COUVERTURE})
     * @param tauxService     probabilité de ne pas rompre pendant le délai (ex. 0,95)
     */
    public record PolitiqueCible(String libelle, MethodeLot methode, Integer couvertureJours, double tauxService,
                                 Emplacement emplacement) {

        public PolitiqueCible {
            if (methode == null) {
                throw new IllegalArgumentException("Méthode de lot obligatoire");
            }
            if (methode == MethodeLot.COUVERTURE && (couvertureJours == null || couvertureJours <= 0)) {
                throw new IllegalArgumentException("La méthode « couverture » exige un nombre de jours positif");
            }
            if (tauxService < 0.5 || tauxService > 0.9999) {
                throw new IllegalArgumentException("Le taux de service doit être compris entre 50 % et 99,99 %");
            }
            emplacement = emplacement == null ? Emplacement.MAGASIN : emplacement;
            libelle = libelle == null || libelle.isBlank() ? methode.name() : libelle.strip();
        }
    }
}
