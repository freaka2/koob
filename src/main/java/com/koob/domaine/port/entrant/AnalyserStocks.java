package com.koob.domaine.port.entrant;

import com.koob.domaine.modele.CleArticle;
import com.koob.domaine.modele.analyse.CourbeStock;
import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.analyse.ResultatAnalyse;

/** Cas d'usage : classer les articles en ABC/XYZ et comparer leurs paramètres de gestion actuels aux cibles. */
public interface AnalyserStocks {

    ParametresAnalyse parametresParDefaut();

    ResultatAnalyse analyser(ParametresAnalyse parametres);

    CourbeStock courbe(CleArticle article, ParametresAnalyse parametres);
}
