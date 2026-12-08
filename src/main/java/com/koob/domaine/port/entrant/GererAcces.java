package com.koob.domaine.port.entrant;

import com.koob.domaine.modele.acces.CodeAcces;
import com.koob.domaine.modele.acces.CodeCree;
import com.koob.domaine.modele.acces.DemandeCode;
import com.koob.domaine.modele.acces.Espace;
import com.koob.domaine.modele.acces.EspaceCree;
import com.koob.domaine.modele.acces.EtatHebergement;

import java.util.List;
import java.util.Optional;

/** Codes d'accès, espaces de travail chiffrés et administration de la version hébergée. */
public interface GererAcces {

    /** Taille maximale de la table de correspondance des pseudonymes. */
    int CORRESPONDANCES_MAX_OCTETS = 64 * 1024 * 1024;

    EtatHebergement etat();

    /** Ouvre un espace avec un code d'accès, ou un espace de démonstration si le code est vide et que c'est permis. */
    EspaceCree creerEspace(String code);

    /**
     * Vérifie le jeton « identifiant.clé » et rend l'espace courant pour le fil d'exécution jusqu'à la fermeture
     * de la session.
     */
    Session entrer(String jeton);

    /** Supprime définitivement l'espace et toutes ses données. */
    void supprimerEspace(String jeton);

    void verifierAdmin(String jetonAdmin);

    CodeCree creerCode(DemandeCode demande);

    List<CodeAcces> codes();

    /** Le code ne peut plus ouvrir d'espace, et ses espaces deviennent inaccessibles puis sont supprimés. */
    void revoquerCode(String id);

    List<Espace> espaces();

    /** Taille sur disque d'un espace (données chiffrées), en octets. */
    long taille(String idEspace);

    /**
     * Table de correspondance des pseudonymes de l'espace ouvert pour la requête : chiffrée par le navigateur avant
     * l'envoi, illisible pour le serveur.
     */
    Optional<byte[]> correspondances();

    /** Remplace la table de correspondance de l'espace ouvert (64 Mo au plus). */
    void enregistrerCorrespondances(byte[] contenu);

    /** Supprime les espaces expirés, inactifs ou dont le code a été révoqué ; rend leur nombre. */
    int purger();

    /** Espace ouvert pour la requête en cours. */
    interface Session extends AutoCloseable {

        Espace espace();

        @Override
        void close();
    }
}
