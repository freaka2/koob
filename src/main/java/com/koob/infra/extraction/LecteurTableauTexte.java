package com.koob.infra.extraction;

import com.koob.domaine.modele.ExtractionInvalideException;
import com.koob.domaine.modele.FichierExtraction;
import com.koob.domaine.modele.Tableau;
import com.koob.domaine.port.sortant.LecteurTableau;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/**
 * Lit les fichiers texte tabulaires exportés par les ERP : CSV (séparateur ; , ou tabulation)
 * ou listes « non converties » à séparateur | et lignes de tirets (SAP).
 * Encodage détecté entre UTF-8 et Windows-1252 ; fichier compressé en gzip accepté (le navigateur compresse ses
 * envois en version hébergée).
 * <p>
 * Le fichier n'est jamais chargé en entier : l'en-tête est lu tout de suite, les lignes au fil du parcours, en un
 * seul passage, tant que le flux du fichier reste ouvert.
 */
public final class LecteurTableauTexte implements LecteurTableau {

    /** Taille maximale d'un fichier compressé une fois décompressé, par défaut. */
    public static final long DECOMPRESSE_MAX_DEFAUT = 4L * 1024 * 1024 * 1024;

    private static final char[] SEPARATEURS_CANDIDATS = {';', '\t', '|', ','};
    private static final Pattern TIRETS = Pattern.compile("[-|+= ]+");

    private final long decompresseMax;

    public LecteurTableauTexte() {
        this(DECOMPRESSE_MAX_DEFAUT);
    }

    public LecteurTableauTexte(long decompresseMax) {
        this.decompresseMax = decompresseMax;
    }

    @Override
    public Tableau lire(FichierExtraction fichier) {
        try {
            BufferedReader lecteur = new BufferedReader(new DecodeurAdaptatif(decompresser(fichier)), 64 * 1024);
            long numero = 0;
            String brute;
            while ((brute = lecteur.readLine()) != null) {
                numero++;
                if (numero == 1 && brute.startsWith("﻿")) {
                    brute = brute.substring(1);
                }
                if (!brute.isBlank() && !estLigneDeTirets(brute)) {
                    char separateur = detecterSeparateur(brute);
                    return new Tableau(fichier.nom(), decouper(brute, separateur), new Lignes(lecteur, separateur, numero, fichier.nom()));
                }
            }
        } catch (IOException e) {
            throw new ExtractionInvalideException("Lecture impossible du fichier " + fichier.nom(), e);
        }
        throw new ExtractionInvalideException("Le fichier " + fichier.nom() + " est vide");
    }

    private InputStream decompresser(FichierExtraction fichier) throws IOException {
        BufferedInputStream entree = new BufferedInputStream(fichier.contenu(), 64 * 1024);
        entree.mark(2);
        int b1 = entree.read(), b2 = entree.read();
        entree.reset();
        if (b1 == 0x1f && b2 == 0x8b) {
            return new FluxBorne(new GZIPInputStream(entree, 64 * 1024), decompresseMax, fichier.nom());
        }
        return entree;
    }

    /** Lignes de données lues à la demande ; un seul parcours possible. */
    private static final class Lignes implements Iterable<Tableau.Ligne> {

        private final BufferedReader lecteur;
        private final char separateur;
        private final String nom;
        private final AtomicBoolean parcourues = new AtomicBoolean();
        private long numero;

        Lignes(BufferedReader lecteur, char separateur, long numeroEntete, String nom) {
            this.lecteur = lecteur;
            this.separateur = separateur;
            this.numero = numeroEntete;
            this.nom = nom;
        }

        @Override
        public Iterator<Tableau.Ligne> iterator() {
            if (parcourues.getAndSet(true)) {
                throw new IllegalStateException("Les lignes du fichier " + nom + " ne se lisent qu'une fois");
            }
            return new Iterator<>() {
                private Tableau.Ligne suivante = avancer();

                @Override
                public boolean hasNext() {
                    return suivante != null;
                }

                @Override
                public Tableau.Ligne next() {
                    if (suivante == null) {
                        throw new NoSuchElementException();
                    }
                    Tableau.Ligne l = suivante;
                    suivante = avancer();
                    return l;
                }
            };
        }

        private Tableau.Ligne avancer() {
            try {
                String brute;
                while ((brute = lecteur.readLine()) != null) {
                    numero++;
                    if (!brute.isBlank() && !estLigneDeTirets(brute)) {
                        return new Tableau.Ligne(numero, decouper(brute, separateur));
                    }
                }
                return null;
            } catch (IOException e) {
                throw new ExtractionInvalideException("Lecture impossible du fichier " + nom, new UncheckedIOException(e));
            }
        }
    }

    private static boolean estLigneDeTirets(String ligne) {
        return TIRETS.matcher(ligne.strip()).matches();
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
