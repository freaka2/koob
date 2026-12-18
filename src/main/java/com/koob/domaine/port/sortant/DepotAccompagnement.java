package com.koob.domaine.port.sortant;

import java.util.Optional;

import com.koob.domaine.modele.suivi.Accompagnement;

/** L'accompagnement de l'entreprise suivie dans cet espace : un au plus. */
public interface DepotAccompagnement {

    Optional<Accompagnement> lire();

    void enregistrer(Accompagnement accompagnement);

    /** Met fin à l'accompagnement : engagement et comptes rendus sont effacés. */
    void supprimer();
}
