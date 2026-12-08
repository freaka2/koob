package com.koob.infra.extraction;

import com.koob.domaine.modele.ExtractionInvalideException;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;

/** Refuse de lire au-delà d'une taille donnée : protège d'un fichier compressé qui se décompresserait sans fin. */
final class FluxBorne extends FilterInputStream {

    private final long maximum;
    private final String nom;
    private long lus;

    FluxBorne(InputStream entree, long maximum, String nom) {
        super(entree);
        this.maximum = maximum;
        this.nom = nom;
    }

    @Override
    public int read() throws IOException {
        int c = super.read();
        if (c >= 0) {
            compter(1);
        }
        return c;
    }

    @Override
    public int read(byte[] b, int debut, int longueur) throws IOException {
        int n = super.read(b, debut, longueur);
        if (n > 0) {
            compter(n);
        }
        return n;
    }

    private void compter(int n) {
        lus += n;
        if (lus > maximum) {
            throw new ExtractionInvalideException("Le fichier " + nom + " dépasse " + Math.max(1, maximum / (1024 * 1024))
                    + " Mo une fois décompressé");
        }
    }

    @Override
    public void close() {
        // Le flux appartient à l'appelant.
    }
}
