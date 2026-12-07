package com.koob.infra.extraction;

import com.koob.domaine.modele.ExtractionInvalideException;
import com.koob.domaine.modele.FichierExtraction;
import com.koob.domaine.modele.Tableau;
import com.koob.domaine.port.sortant.LecteurTableau;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Lit les fichiers texte tabulaires exportés par les ERP : CSV (séparateur ; , ou tabulation)
 * ou listes « non converties » à séparateur | et lignes de tirets (SAP).
 * Encodage détecté entre UTF-8 et Windows-1252.
 */
public final class LecteurTableauTexte implements LecteurTableau {

    private static final char[] SEPARATEURS_CANDIDATS = {';', '\t', '|', ','};
    private static final Charset WINDOWS_1252 = Charset.forName("windows-1252");

    @Override
    public Tableau lire(FichierExtraction fichier) {
        String texte;
        try {
            texte = decoder(fichier.contenu().readAllBytes());
        } catch (IOException e) {
            throw new ExtractionInvalideException("Lecture impossible du fichier " + fichier.nom(), e);
        }
        String[] brutes = texte.split("\r\n|\n|\r", -1);
        Character separateur = null;
        List<String> entetes = null;
        List<Tableau.Ligne> lignes = new ArrayList<>();
        for (int i = 0; i < brutes.length; i++) {
            String brute = brutes[i];
            if (brute.isBlank() || estLigneDeTirets(brute)) {
                continue;
            }
            if (separateur == null) {
                separateur = detecterSeparateur(brute);
                entetes = decouper(brute, separateur);
                continue;
            }
            lignes.add(new Tableau.Ligne(i + 1L, decouper(brute, separateur)));
        }
        if (entetes == null) {
            throw new ExtractionInvalideException("Le fichier " + fichier.nom() + " est vide");
        }
        return new Tableau(fichier.nom(), entetes, lignes);
    }

    private static String decoder(byte[] octets) {
        String texte;
        try {
            texte = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(octets))
                    .toString();
        } catch (CharacterCodingException e) {
            texte = new String(octets, WINDOWS_1252);
        }
        return texte.startsWith("﻿") ? texte.substring(1) : texte;
    }

    private static boolean estLigneDeTirets(String ligne) {
        return ligne.strip().matches("[-|+= ]+");
    }

    private static char detecterSeparateur(String entete) {
        char meilleur = ';';
        long meilleurCompte = 0;
        for (char candidat : SEPARATEURS_CANDIDATS) {
            long compte = entete.chars().filter(c -> c == candidat).count();
            if (compte > meilleurCompte) {
                meilleur = candidat;
                meilleurCompte = compte;
            }
        }
        return meilleur;
    }

    /** Découpe une ligne en respectant les champs entre guillemets ("" = guillemet échappé). */
    static List<String> decouper(String ligne, char separateur) {
        String contenu = ligne;
        if (separateur == '|') {
            contenu = contenu.strip();
            if (contenu.startsWith("|")) {
                contenu = contenu.substring(1);
            }
            if (contenu.endsWith("|")) {
                contenu = contenu.substring(0, contenu.length() - 1);
            }
        }
        List<String> champs = new ArrayList<>();
        StringBuilder courant = new StringBuilder();
        boolean entreGuillemets = false;
        for (int i = 0; i < contenu.length(); i++) {
            char c = contenu.charAt(i);
            if (entreGuillemets) {
                if (c == '"' && i + 1 < contenu.length() && contenu.charAt(i + 1) == '"') {
                    courant.append('"');
                    i++;
                } else if (c == '"') {
                    entreGuillemets = false;
                } else {
                    courant.append(c);
                }
            } else if (c == '"') {
                entreGuillemets = true;
            } else if (c == separateur) {
                champs.add(courant.toString());
                courant.setLength(0);
            } else {
                courant.append(c);
            }
        }
        champs.add(courant.toString());
        return champs;
    }
}
