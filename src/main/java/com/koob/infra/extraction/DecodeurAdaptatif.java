package com.koob.infra.extraction;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CoderResult;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/**
 * Décode au fil de l'eau un fichier en UTF-8 ou en Windows-1252, sans le charger en entier : le décodage commence
 * en UTF-8 et passe en Windows-1252 pour la suite à la première séquence invalide. Un fichier Windows-1252 n'a, en
 * pratique, aucune séquence UTF-8 valide avant son premier caractère accentué : le texte déjà lu ne change pas.
 * Ne ferme pas le flux d'entrée.
 */
final class DecodeurAdaptatif extends Reader {

    static final Charset WINDOWS_1252 = Charset.forName("windows-1252");

    private final InputStream entree;
    private final ByteBuffer octets = ByteBuffer.allocate(64 * 1024).flip();
    private CharsetDecoder decodeur = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT);
    private boolean finEntree;
    private boolean vide;

    DecodeurAdaptatif(InputStream entree) {
        this.entree = entree;
    }

    @Override
    public int read(char[] tampon, int debut, int longueur) throws IOException {
        if (longueur == 0) {
            return 0;
        }
        if (vide) {
            return -1;
        }
        CharBuffer sortie = CharBuffer.wrap(tampon, debut, longueur);
        while (sortie.position() == debut) {
            CoderResult r = decodeur.decode(octets, sortie, finEntree);
            if (r.isError()) {
                // Position laissée au début de la séquence invalide : on la relit en Windows-1252.
                decodeur = WINDOWS_1252.newDecoder()
                        .onMalformedInput(CodingErrorAction.REPLACE)
                        .onUnmappableCharacter(CodingErrorAction.REPLACE);
            } else if (r.isOverflow()) {
                break;
            } else if (finEntree) {
                decodeur.flush(sortie);
                if (sortie.position() == debut) {
                    vide = true;
                    return -1;
                }
            } else {
                remplir();
            }
        }
        return sortie.position() - debut;
    }

    private void remplir() throws IOException {
        octets.compact();
        int lus = entree.read(octets.array(), octets.position(), octets.remaining());
        if (lus < 0) {
            finEntree = true;
        } else {
            octets.position(octets.position() + lus);
        }
        octets.flip();
    }

    @Override
    public void close() {
        // Le flux appartient à l'appelant.
    }
}
