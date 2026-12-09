package com.koob.domaine.port.entrant;

import com.koob.domaine.modele.version.EtatVersion;

/** Cas d'usage : savoir si une nouvelle version de koob est disponible, sur demande de l'utilisateur. */
public interface VerifierVersion {

    /** Version installée, sans rien demander à l'extérieur. */
    EtatVersion etat();

    /** Version installée comparée à la dernière publiée : interroge la source des versions. */
    EtatVersion verifier();
}
