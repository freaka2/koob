package com.koob.domaine.service;

import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.analyse.ResultatAnalyse;
import com.koob.domaine.modele.proposition.ChiffrageProposition;
import com.koob.domaine.modele.proposition.ChiffrageProposition.LigneChiffree;
import com.koob.domaine.modele.proposition.ChiffrageProposition.PointCumul;
import com.koob.domaine.modele.proposition.HypothesesRetour;
import com.koob.domaine.modele.proposition.LigneOffre;
import com.koob.domaine.port.entrant.AnalyserStocks;
import com.koob.domaine.port.entrant.ChiffrerProposition;

import java.util.ArrayList;
import java.util.List;

/**
 * Retour sur investissement d'un accompagnement : les jours se paient au lancement, les forfaits chaque mois de leur
 * durée ; le gain annuel de l'analyse, réduit au taux de réalisation, arrive par douzièmes après le délai de
 * démarrage. La trésorerie libérée est montrée à part : c'est un montant de bilan, dont le coût du capital est déjà
 * compté dans le gain annuel.
 */
public final class ServiceProposition implements ChiffrerProposition {

    private final AnalyserStocks analyse;

    public ServiceProposition(AnalyserStocks analyse) {
        this.analyse = analyse;
    }

    @Override
    public ChiffrageProposition chiffrer(ParametresAnalyse parametres, List<LigneOffre> lignes,
                                         HypothesesRetour hypotheses) {
        if (lignes == null || lignes.isEmpty()) {
            throw new IllegalArgumentException("Choisissez au moins une prestation");
        }
        if (lignes.stream().anyMatch(java.util.Objects::isNull)) {
            throw new IllegalArgumentException("Prestation vide");
        }
        if (lignes.size() > NB_LIGNES_MAX) {
            throw new IllegalArgumentException("Trop de prestations (" + NB_LIGNES_MAX + " au plus)");
        }
        ResultatAnalyse.Synthese s = analyse.analyser(parametres == null ? analyse.parametresParDefaut() : parametres)
                .synthese();
        return chiffrer(lignes, hypotheses == null ? HypothesesRetour.PAR_DEFAUT : hypotheses,
                Math.max(0, s.gainAnnuel()), Math.max(0, s.tresorerieLiberee()));
    }

    static ChiffrageProposition chiffrer(List<LigneOffre> lignes, HypothesesRetour h, double gainAnnuel,
                                         double tresorerie) {
        List<LigneChiffree> chiffrees = lignes.stream().map(l -> new LigneChiffree(l.libelle(), l.jours(),
                l.tarifJour(), l.forfaitMensuel(), l.mois(), l.cout())).toList();
        double coutTotal = lignes.stream().mapToDouble(LigneOffre::cout).sum();
        double gainAnnuelRetenu = gainAnnuel * h.tauxRealisation();
        double tresorerieRetenue = tresorerie * h.tauxRealisation();

        Integer moisRetour = null;
        List<PointCumul> cumul = new ArrayList<>();
        for (int k = 0; k <= Math.max(h.horizonMois(), ChiffrageProposition.MOIS_RECHERCHE_MAX); k++) {
            double couts = coutsCumules(lignes, k);
            double gains = gainsCumules(gainAnnuelRetenu, h.delaiDemarrageMois(), k);
            if (moisRetour == null && (coutTotal == 0 || gains > 0 && gains >= couts)) {
                moisRetour = k;
            }
            if (k <= h.horizonMois()) {
                cumul.add(new PointCumul(k, gains, couts));
            }
        }
        PointCumul fin = cumul.getLast();
        return new ChiffrageProposition(chiffrees, coutTotal, gainAnnuel, tresorerie, h, gainAnnuelRetenu,
                tresorerieRetenue, moisRetour, fin.gains(), fin.couts(), fin.gains() - fin.couts(),
                fin.couts() > 0 ? fin.gains() / fin.couts() : null,
                coutTotal > 0 ? tresorerieRetenue / coutTotal : null, cumul);
    }

    /** Jours payés au mois 0, puis chaque forfait mensuel du mois 1 au mois de sa durée. */
    static double coutsCumules(List<LigneOffre> lignes, int mois) {
        return lignes.stream().mapToDouble(l -> l.coutPonctuel() + l.forfaitMensuel() * Math.min(mois, l.mois()))
                .sum();
    }

    /** Un douzième du gain annuel retenu par mois écoulé après le délai de démarrage. */
    static double gainsCumules(double gainAnnuelRetenu, int delai, int mois) {
        return Math.max(0, mois - delai) * gainAnnuelRetenu / 12;
    }
}
