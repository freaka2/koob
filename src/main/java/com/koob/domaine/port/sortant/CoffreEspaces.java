package com.koob.domaine.port.sortant;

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

    interface Ouverture extends AutoCloseable {
        @Override
        void close();
    }
}
