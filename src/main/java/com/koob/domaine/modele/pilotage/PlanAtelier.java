package com.koob.domaine.modele.pilotage;

import java.util.List;

/**
 * Bord de ligne et flux des postes de travail.
 *
 * @param postes                du plus contraint au plus fluide
 * @param goulot                code du poste qui limite le débit de l'atelier ; nul si aucune capacité n'est connue
 * @param contenantsJour        contenants à déplacer chaque jour entre le magasin et les postes (charge caristes)
 */
public record PlanAtelier(List<PlanPoste> postes, String goulot, double contenantsJour, int nbArticlesSansPoste) {

    public enum Statut {
        GOULOT, TENSION, FLUIDE, INCONNU
    }

    /**
     * @param emplacementsNecessaires contenants à loger en bord de ligne avec la fréquence conseillée
     * @param frequenceConseillee     intervalle entre tournées qui fait tenir le bord de ligne dans la place disponible
     * @param sature                  même une tournée toutes les 30 min ne suffit pas : trop d'articles pour la place
     * @param utilisation             charge / capacité ; nulle si l'une des deux est inconnue
     * @param attenteJours            encours / débit (loi de Little) : temps qu'un travail attend devant le poste
     */
    public record PlanPoste(String code, String libelle, Integer emplacements, int emplacementsNecessaires,
                            double frequenceHeures, double frequenceConseillee, double heuresJour,
                            double tourneesJour, double contenantsJour, boolean sature, Double capaciteJour,
                            Double chargeJour, Double encours, Double utilisation, Double attenteJours,
                            Statut statut, List<String> recommandations, List<LigneBordDeLigne> articles) {
    }

    /**
     * Un article en bord de ligne, géré en double bac : un bac en consommation, un bac plein en attente.
     *
     * @param quantiteBac         quantité par bac : couvre une tournée, en contenants entiers
     * @param lotAppro            lot de commande fournisseur cible
     * @param lotCoherent         lot arrondi au multiple du conditionnement ; nul si le lot l'est déjà
     */
    public record LigneBordDeLigne(String code, String site, String designation, String unite, String segment,
                                   double consommationJour, double conditionnement, boolean conditionnementConnu,
                                   int contenantsParBac, double quantiteBac, int contenants, double contenantsJour,
                                   Double lotAppro, Double lotCoherent, String emplacementMagasin, double stockMagasin) {
    }
}
