package com.koob.domaine.service;

import com.koob.domaine.modele.analyse.ResultatAnalyse;
import com.koob.domaine.modele.cube.EtatEntrepot;
import com.koob.domaine.modele.analyse.AnalyseArticle;
import com.koob.domaine.modele.historique.EvolutionAnalyse;
import com.koob.domaine.modele.historique.PhotoArticles;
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
        ResultatAnalyse resultat = analyse.analyser(analyse.parametresParDefaut());
        ResultatAnalyse.Synthese s = resultat.synthese();
        int nbArticles = Math.toIntExact(etat.nbArticles());
        int nbMouvements = Math.toIntExact(etat.nbMouvements());
        PointHistorique point = new PointHistorique(
                PointHistorique.identifiant(etat.premiereDate(), etat.derniereDate(), nbArticles, nbMouvements),
                horloge.instant(), etat.premiereDate(), etat.derniereDate(), nbArticles, nbMouvements,
                s.valeurStockActuel(), s.surstockValeur(), s.stockDormantValeur(), s.gainAnnuel(),
                s.tresorerieLiberee(), s.nbAModifier(), s.tauxServiceObserveGlobal(),
                s.disponibiliteObserveeGlobale(), note.score(), note.niveau().name());
        depot.enregistrer(point);
        depot.enregistrerArticles(new PhotoArticles(point.id(),
                resultat.articles().stream().map(ServiceHistorique::etat).toList()));
        return Optional.of(point);
    }

    private static PhotoArticles.EtatArticle etat(AnalyseArticle a) {
        return new PhotoArticles.EtatArticle(a.code(), a.site(), a.designation(), a.famille(), a.classeAbc(),
                a.classeXyz(), a.prix(), a.consommationAnnuelle(), a.valeurConsommationAnnuelle(), a.stockFinal(),
                a.stockFinal() * a.prix(), a.gains().surstockValeur(), a.gains().dormant());
    }

    @Override
    public EvolutionAnalyse evolution(String idAvant, String idApres) {
        List<PointHistorique> points = lister();
        PointHistorique apres = idApres == null || idApres.isBlank() ? dernier(points, 1) : trouver(points, idApres);
        PointHistorique avant;
        if (idAvant == null || idAvant.isBlank()) {
            int i = apres == null ? -1 : points.indexOf(apres);
            avant = i > 0 ? points.get(i - 1) : null;
        } else {
            avant = trouver(points, idAvant);
        }
        if (avant == null || apres == null || avant.id().equals(apres.id())) {
            return ComparaisonAnalyses.indisponible(avant, apres);
        }
        Optional<PhotoArticles> photoAvant = depot.articles(avant.id());
        Optional<PhotoArticles> photoApres = depot.articles(apres.id());
        if (photoAvant.isEmpty() || photoApres.isEmpty()) {
            return ComparaisonAnalyses.indisponible(avant, apres);
        }
        return ComparaisonAnalyses.comparer(avant, photoAvant.get(), apres, photoApres.get());
    }

    private static PointHistorique dernier(List<PointHistorique> points, int rang) {
        return points.size() < rang ? null : points.get(points.size() - rang);
    }

    private static PointHistorique trouver(List<PointHistorique> points, String id) {
        return points.stream().filter(p -> p.id().equals(id)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Import inconnu dans l'historique : " + id));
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
