package com.koob.domaine.port.entrant;

import com.koob.domaine.modele.qualite.RapportQualite;

/** Cas d'usage : noter la qualité des données chargées et dire quoi corriger dans l'ERP. */
public interface ControlerQualite {

    /** Au plus ce nombre d'articles par contrôle dans {@link #controler()}. */
    int ARTICLES_PAR_CONTROLE = 200;

    /** Rapport avec, pour chaque contrôle, les {@value #ARTICLES_PAR_CONTROLE} articles aux plus gros stocks. */
    default RapportQualite controler() {
        return controler(ARTICLES_PAR_CONTROLE);
    }

    /** Rapport avec, pour chaque contrôle, au plus {@code maxArticles} articles (les plus gros stocks d'abord). */
    RapportQualite controler(int maxArticles);
}
