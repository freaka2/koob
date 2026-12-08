package com.koob.domaine.port.sortant;

import java.util.Optional;

/** Données chiffrées des espaces de travail. */
public interface CoffreEspaces {

    /** Crée un espace vide et rend sa clé, que le coffre ne conserve pas. */
    String creer(String idEspace);

    /**
     * Ouvre l'espace avec sa clé et le rend courant pour le fil d'exécution jusqu'à la fermeture.
     *
     * @throws com.koob.domaine.modele.acces.AccesRefuseException si la clé est fausse
     */
    Ouverture ouvrir(String idEspace, String cle);

    /** Efface l'espace et ses données, même s'il est ouvert. */
    void detruire(String idEspace);

    long taille(String idEspace);

    /**
     * Table de correspondance des pseudonymes de l'espace ouvert pour la requête en cours. Le navigateur la chiffre
     * avec une clé que le serveur n'a jamais : le coffre la garde telle quelle (et la chiffre en plus).
     */
    Optional<byte[]> lireCorrespondances();

    void enregistrerCorrespondances(byte[] contenu);

    interface Ouverture extends AutoCloseable {
        @Override
        void close();
    }
}
