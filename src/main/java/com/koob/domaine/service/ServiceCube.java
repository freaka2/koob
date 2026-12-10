package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.CleArticle;
import com.koob.domaine.modele.analyse.AnalyseArticle;
import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.cube.Dimension;
import com.koob.domaine.modele.cube.EtatEntrepot;
import com.koob.domaine.modele.cube.PageMouvements;
import com.koob.domaine.modele.cube.RequeteCube;
import com.koob.domaine.modele.cube.ResultatRequete;
import com.koob.domaine.modele.cube.ResultatCube;
import com.koob.domaine.port.entrant.ConsulterCube;
import com.koob.domaine.port.sortant.EntrepotCube;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public final class ServiceCube implements ConsulterCube {

    private final EntrepotCube entrepot;
    private final ServiceAnalyse analyse;

    public ServiceCube(EntrepotCube entrepot) {
        this(entrepot, null);
    }

    /** @param analyse classe les articles pour les axes qui en sont issus ; null = ces axes sont refusés */
    public ServiceCube(EntrepotCube entrepot, ServiceAnalyse analyse) {
        this.entrepot = entrepot;
        this.analyse = analyse;
    }

    @Override
    public ResultatCube interroger(RequeteCube requete, ParametresAnalyse parametres) {
        ResultatCube r = entrepot.interroger(classer(requete, parametres));
        if (!r.dimensions().contains(Dimension.ARTICLE)) {
            return r;
        }
        Set<String> codes = new HashSet<>();
        r.cellules().forEach(c -> {
            String code = c.coordonnees().get(Dimension.ARTICLE);
            if (code != null) {
                codes.add(code);
            }
        });
        Map<String, String> libelles = new HashMap<>();
        for (Article a : entrepot.articles()) {
            if (a.designation() != null && codes.contains(a.code())) {
                libelles.putIfAbsent(a.code(), a.designation());
            }
        }
        return new ResultatCube(r.dimensions(), r.cellules(), libelles);
    }

    @Override
    public PageMouvements mouvements(RequeteCube requete, ParametresAnalyse parametres, int debut, int limite) {
        return entrepot.mouvements(classer(requete, parametres), Math.max(0, debut),
                Math.clamp(limite, 1, LIMITE_MOUVEMENTS));
    }

    @Override
    public ResultatRequete requeteLibre(String sql) {
        if (sql == null || sql.isBlank()) {
            throw new IllegalArgumentException("Requête vide");
        }
        if (sql.length() > 20_000) {
            throw new IllegalArgumentException("Requête trop longue (20 000 caractères au plus)");
        }
        return entrepot.requeteLibre(sql.strip(), LIMITE_SQL);
    }

    @Override
    public EtatEntrepot etat() {
        return entrepot.etat();
    }

    /** Joint à la requête le classement de chaque article, si elle porte sur un axe issu de l'analyse. */
    private RequeteCube classer(RequeteCube requete, ParametresAnalyse parametres) {
        if (!requete.utiliseLAnalyse()) {
            return requete;
        }
        if (analyse == null) {
            throw new IllegalArgumentException("Les axes issus de l'analyse ne sont pas disponibles ici");
        }
        ParametresAnalyse p = parametres == null ? analyse.parametresParDefaut() : parametres;
        Map<CleArticle, Map<Dimension, String>> classements = new HashMap<>();
        for (AnalyseArticle a : analyse.analyser(p).articles()) {
            Map<Dimension, String> c = new EnumMap<>(Dimension.class);
            c.put(Dimension.CLASSE_ABC, a.classeAbc());
            c.put(Dimension.CLASSE_XYZ, a.classeXyz());
            c.put(Dimension.SEGMENT, a.segment());
            c.put(Dimension.ETAT_STOCK, etatStock(a));
            classements.put(new CleArticle(a.code(), a.site()), c);
        }
        return requete.avecClassements(classements);
    }

    /** Situation du stock en fin de période, au regard des paramètres cibles. */
    static String etatStock(AnalyseArticle a) {
        if (a.gains() != null && a.gains().dormant() && a.stockFinal() > 0) {
            return "DORMANT";
        }
        if (a.stockFinal() <= 0 && !a.sansConsommation()) {
            return "RUPTURE";
        }
        if (a.gains() != null && a.gains().surstockQuantite() > 0) {
            return "SURSTOCK";
        }
        return "NORMAL";
    }
}
