package com.koob.domaine.service;

import com.koob.domaine.modele.analyse.ResultatAnalyse;
import com.koob.domaine.modele.cube.EtatEntrepot;
import com.koob.domaine.modele.historique.PointHistorique;
import com.koob.domaine.modele.qualite.RapportQualite;
import com.koob.domaine.port.entrant.AnalyserStocks;
import com.koob.domaine.port.entrant.ControlerQualite;
import com.koob.domaine.port.entrant.SuivreHistorique;
import com.koob.domaine.port.sortant.DepotHistorique;
import com.koob.domaine.port.sortant.EntrepotCube;

import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** Historique des indicateurs clés : une photographie par extraction importée. */
public final class ServiceHistorique implements SuivreHistorique {

    private static final Comparator<PointHistorique> CHRONOLOGIE = Comparator
            .comparing(PointHistorique::au)
            .thenComparing(PointHistorique::du)
            .thenComparing(PointHistorique::importeLe);

    private final DepotHistorique depot;
    private final EntrepotCube entrepot;
    private final AnalyserStocks analyse;
    private final ControlerQualite qualite;
    private final Clock horloge;

    public ServiceHistorique(DepotHistorique depot, EntrepotCube entrepot, AnalyserStocks analyse,
                             ControlerQualite qualite, Clock horloge) {
        this.depot = depot;
        this.entrepot = entrepot;
        this.analyse = analyse;
        this.qualite = qualite;
        this.horloge = horloge;
    }

    @Override
    public Optional<PointHistorique> photographier() {
        EtatEntrepot etat = entrepot.etat();
        if (etat.premiereDate() == null || etat.derniereDate() == null || etat.nbArticles() == 0) {
            return Optional.empty();
        }
        RapportQualite note = qualite.controler(0);
        ResultatAnalyse.Synthese s = analyse.analyser(analyse.parametresParDefaut()).synthese();
        int nbArticles = Math.toIntExact(etat.nbArticles());
        int nbMouvements = Math.toIntExact(etat.nbMouvements());
        PointHistorique point = new PointHistorique(
                PointHistorique.identifiant(etat.premiereDate(), etat.derniereDate(), nbArticles, nbMouvements),
                horloge.instant(), etat.premiereDate(), etat.derniereDate(), nbArticles, nbMouvements,
                s.valeurStockActuel(), s.surstockValeur(), s.stockDormantValeur(), s.gainAnnuel(),
                s.tresorerieLiberee(), s.nbAModifier(), s.tauxServiceObserveGlobal(),
                s.disponibiliteObserveeGlobale(), note.score(), note.niveau().name());
        depot.enregistrer(point);
        return Optional.of(point);
    }

    @Override
    public List<PointHistorique> lister() {
        return depot.lister().stream().sorted(CHRONOLOGIE).toList();
    }

    @Override
    public void effacer() {
        for (PointHistorique point : depot.lister()) {
            depot.supprimer(point.id());
        }
    }
}
