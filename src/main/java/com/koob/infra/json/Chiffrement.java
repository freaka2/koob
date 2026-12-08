package com.koob.infra.json;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.HexFormat;

/**
 * Chiffrement des fichiers d'un espace de travail. {@link #AUCUN} sur le poste de l'utilisateur ;
 * AES-256-GCM (chiffrement authentifié : toute altération est détectée) dans la version hébergée.
 */
public interface Chiffrement {

    Chiffrement AUCUN = new Chiffrement() {
        @Override
        public byte[] chiffrer(byte[] clair) {
            return clair;
        }

        @Override
        public byte[] dechiffrer(byte[] chiffre) {
            return chiffre;
        }

        @Override
        public String nomFichier(String id) {
            return id;
        }
    };

    byte[] chiffrer(byte[] clair);

    /** @throws IllegalStateException si la clé est fausse ou le fichier altéré */
    byte[] dechiffrer(byte[] chiffre);

    /** Nom de fichier d'un objet : sans clé, l'identifiant (souvent tiré d'un libellé) ne se lit pas sur le disque. */
    String nomFichier(String id);

    /**
     * AES-256-GCM avec une clé dérivée de la clé maîtresse de l'espace (HMAC-SHA-256 sur un usage), et un
     * vecteur d'initialisation aléatoire de 96 bits par fichier, placé en tête.
     */
    static Chiffrement aesGcm(byte[] cleMaitresse) {
        byte[] cleDonnees = deriver(cleMaitresse, "koob/donnees");
        byte[] cleNoms = deriver(cleMaitresse, "koob/noms");
        SecureRandom aleatoire = new SecureRandom();
        return new Chiffrement() {
            private static final int IV = 12;
            private static final int TAG_BITS = 128;

            @Override
            public byte[] chiffrer(byte[] clair) {
                try {
                    byte[] iv = new byte[IV];
                    aleatoire.nextBytes(iv);
                    Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
                    c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(cleDonnees, "AES"), new GCMParameterSpec(TAG_BITS, iv));
                    byte[] chiffre = c.doFinal(clair);
                    byte[] sortie = new byte[IV + chiffre.length];
                    System.arraycopy(iv, 0, sortie, 0, IV);
                    System.arraycopy(chiffre, 0, sortie, IV, chiffre.length);
                    return sortie;
                } catch (GeneralSecurityException e) {
                    throw new IllegalStateException("Chiffrement impossible", e);
                }
            }

            @Override
            public byte[] dechiffrer(byte[] chiffre) {
                if (chiffre.length < IV + TAG_BITS / 8) {
                    throw new IllegalStateException("Fichier chiffré tronqué");
                }
                try {
                    Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
                    c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(cleDonnees, "AES"),
                            new GCMParameterSpec(TAG_BITS, chiffre, 0, IV));
                    return c.doFinal(chiffre, IV, chiffre.length - IV);
                } catch (GeneralSecurityException e) {
                    throw new IllegalStateException("Clé incorrecte ou fichier altéré", e);
                }
            }

            @Override
            public String nomFichier(String id) {
                return HexFormat.of().formatHex(hmac(cleNoms, id.getBytes(StandardCharsets.UTF_8)), 0, 16);
            }
        };
    }

    static byte[] deriver(byte[] cleMaitresse, String usage) {
        return hmac(cleMaitresse, usage.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] hmac(byte[] cle, byte[] donnees) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(cle, "HmacSHA256"));
            return mac.doFinal(donnees);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
