package com.koob.domaine.port.sortant;

import com.koob.domaine.modele.version.VersionPubliee;

import java.util.Optional;

/** Où koob apprend qu'une nouvelle version est publiée. */
public interface SourceVersions {

    /** Dernière version publiée ; vide si la source est injoignable ou ne répond pas comme prévu. */
    Optional<VersionPubliee> derniere();
}
