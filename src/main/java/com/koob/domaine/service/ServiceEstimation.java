package com.koob.domaine.service;

import com.koob.domaine.modele.estimation.EstimationExpress;
import com.koob.domaine.modele.estimation.EstimationExpress.Constat;
import com.koob.domaine.modele.estimation.EstimationExpress.Ratios;
import com.koob.domaine.modele.estimation.SaisieEstimation;
import com.koob.domaine.port.entrant.EstimerPotentiel;

import java.util.ArrayList;
import java.util.List;

/**
 * Estimation express : la couverture du stock comparée à une couverture de référence volontairement large (un délai
 * et demi plus dix jours), dont on ne promet de récupérer qu'une partie. Pas de données d'articles : un ordre de
 * grandeur pour ouvrir la conversation, que l'analyse des extractions viendra confirmer ou corriger.
 */
public final class ServiceEstimation implements EstimerPotentiel {

    public static final Ratios RATIOS = new Ratios(1.5, 10, 0.30, 0.60, 0.35, 0.20, 0.95);
    static final int DELAI_LONG_JOURS = 30;

    @Override
    public EstimationExpress estimer(SaisieEstimation s) {
        if (s == null) {
            throw new IllegalArgumentException("Renseignez les chiffres de l'entreprise");
        }
        Ratios r = RATIOS;
        double conso = s.chiffreAffaires() * s.partAchats();
        double consoJour = conso / 365;
        double couverture = s.valeurStock() / consoJour;
        double reference = s.delaiFournisseurJours() * r.facteurDelai() + r.margeJours();
        double excedent = Math.min(s.valeurStock(), Math.max(0, couverture - reference) * consoJour);
        double plafond = s.valeurStock() * r.plafondStock();
        double haute = Math.min(excedent * r.partHaute(), plafond);
        double basse = Math.min(excedent * r.partBasse(), haute);
        int enjeu = Math.max(1, (int) Math.ceil(s.nbReferences() * r.partReferences()));

        List<Constat> constats = new ArrayList<>();
        boolean eleve = couverture > reference;
        constats.add(eleve ? Constat.COUVERTURE_ELEVEE : Constat.COUVERTURE_SERREE);
        if (s.tauxServiceRessenti() != null && s.tauxServiceRessenti() < r.seuilService()) {
            constats.add(eleve ? Constat.STOCK_MAL_REPARTI : Constat.SERVICE_A_SECURISER);
        }
        if (s.delaiFournisseurJours() > DELAI_LONG_JOURS) {
            constats.add(Constat.DELAI_LONG);
        }
        return new EstimationExpress(s, conso, couverture, reference, conso / s.valeurStock(), excedent, basse, haute,
                basse * s.tauxPossession(), haute * s.tauxPossession(), enjeu, constats, r);
    }
}
