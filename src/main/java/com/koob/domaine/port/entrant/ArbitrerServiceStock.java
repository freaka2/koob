package com.koob.domaine.port.entrant;

import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.arbitrage.ArbitrageService;

/** Cas d'usage : choisir les taux de service en voyant ce que chaque point coûte en stock. */
public interface ArbitrerServiceStock {

    ArbitrageService arbitrage(ParametresAnalyse parametres);
}
