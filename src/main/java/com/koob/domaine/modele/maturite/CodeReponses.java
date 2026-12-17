package com.koob.domaine.modele.maturite;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.CRC32;

/**
 * Le code de réponses que renvoie un questionnaire rempli à distance : un texte à recopier ou à envoyer par e-mail,
 * qui transporte l'entreprise, le répondant, la date, les notes et le commentaire.
 *
 * <p>Forme : {@code KOOB1.<données>.<contrôle>.FIN}. Les données sont des lignes {@code clé=valeur} (valeurs encodées
 * comme dans une URL), en UTF-8 puis en Base64 « URL » sans remplissage ; le contrôle est le CRC-32 des données, en
 * hexadécimal. Le code se retrouve au milieu d'un e-mail, même coupé en plusieurs lignes ou cité avec des « > ».
 * Le contenu n'est qu'une saisie : notes et longueurs sont validées ensuite comme une saisie à l'écran.
 */
public final class CodeReponses {

    public static final String DEBUT = "KOOB1.";
    public static final String FIN = ".FIN";
    /** Un questionnaire complet avec un long commentaire tient en quelques milliers de caractères. */
    static final int LONGUEUR_TEXTE_MAX = 50_000;
    static final int LONGUEUR_DONNEES_MAX = 16_000;
    static final int NB_NOTES_MAX = 100;

    private static final String ABIME = "Code de réponses abîmé : recopiez-le en entier, de KOOB1. jusqu'à .FIN";

    private CodeReponses() {
    }

    /** Le code d'une saisie (la page du questionnaire fait le même calcul en JavaScript). */
    public static String encoder(SaisieEvaluation saisie) {
        StringBuilder notes = new StringBuilder();
        saisie.reponses().entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e -> {
            if (!notes.isEmpty()) {
                notes.append(',');
            }
            notes.append(e.getKey()).append(':').append(e.getValue());
        });
        String charge = "e=" + enUrl(saisie.entreprise()) + "\nr=" + enUrl(saisie.repondant())
                + "\nd=" + (saisie.date() == null ? "" : saisie.date()) + "\nn=" + notes
                + "\nc=" + enUrl(saisie.commentaire());
        String donnees = Base64.getUrlEncoder().withoutPadding().encodeToString(charge.getBytes(StandardCharsets.UTF_8));
        return DEBUT + donnees + "." + controle(donnees) + FIN;
    }

    /**
     * Retrouve le code dans un texte (le code seul ou tout l'e-mail reçu) et le lit.
     *
     * @throws IllegalArgumentException si le code manque, est incomplet ou abîmé
     */
    public static SaisieEvaluation decoder(String texte) {
        if (texte == null || texte.length() > LONGUEUR_TEXTE_MAX) {
            throw new IllegalArgumentException("Texte trop long pour un code de réponses (" + LONGUEUR_TEXTE_MAX
                    + " caractères au plus)");
        }
        int debut = texte.indexOf(DEBUT);
        if (debut < 0) {
            throw new IllegalArgumentException("Code de réponses introuvable : collez le texte qui commence par KOOB1.");
        }
        int fin = texte.indexOf(FIN, debut + DEBUT.length());
        if (fin < 0) {
            throw new IllegalArgumentException("Code de réponses incomplet : il se termine par .FIN");
        }
        // Les messageries coupent les longues lignes et citent les réponses avec « > » : on les retire.
        StringBuilder corps = new StringBuilder();
        texte.substring(debut + DEBUT.length(), fin).chars()
                .filter(c -> !Character.isWhitespace(c) && c != '>')
                .forEach(c -> corps.append((char) c));
        int point = corps.lastIndexOf(".");
        if (point < 0) {
            throw new IllegalArgumentException(ABIME);
        }
        String donnees = corps.substring(0, point);
        String controle = corps.substring(point + 1);
        if (donnees.isEmpty() || donnees.length() > LONGUEUR_DONNEES_MAX || !base64Url(donnees)
                || !controle.equals(controle(donnees))) {
            throw new IllegalArgumentException(ABIME);
        }
        return lire(utf8(donnees));
    }

    private static SaisieEvaluation lire(String charge) {
        Map<String, String> champs = new HashMap<>();
        for (String ligne : charge.split("\n", -1)) {
            int egal = ligne.indexOf('=');
            String cle = egal < 0 ? "" : ligne.substring(0, egal);
            if (!(cle.equals("e") || cle.equals("r") || cle.equals("d") || cle.equals("n") || cle.equals("c"))
                    || champs.put(cle, ligne.substring(egal + 1)) != null) {
                throw new IllegalArgumentException(ABIME);
            }
        }
        LocalDate date;
        try {
            String d = champs.getOrDefault("d", "");
            date = d.isEmpty() ? null : LocalDate.parse(d);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(ABIME, e);
        }
        return new SaisieEvaluation(depuisUrl(champs.get("e")), depuisUrl(champs.get("r")), date,
                notes(champs.getOrDefault("n", "")), depuisUrl(champs.get("c")));
    }

    private static Map<String, Integer> notes(String liste) {
        Map<String, Integer> notes = new LinkedHashMap<>();
        if (liste.isEmpty()) {
            return notes;
        }
        String[] paires = liste.split(",", -1);
        if (paires.length > NB_NOTES_MAX) {
            throw new IllegalArgumentException(ABIME);
        }
        for (String paire : paires) {
            int deuxPoints = paire.indexOf(':');
            String chiffres = deuxPoints < 0 ? "" : paire.substring(deuxPoints + 1);
            if (deuxPoints <= 0 || chiffres.isEmpty() || chiffres.length() > 2
                    || !chiffres.chars().allMatch(c -> c >= '0' && c <= '9')
                    || notes.put(paire.substring(0, deuxPoints), Integer.parseInt(chiffres)) != null) {
                throw new IllegalArgumentException(ABIME);
            }
        }
        return notes;
    }

    private static String enUrl(String valeur) {
        return valeur == null ? "" : URLEncoder.encode(valeur, StandardCharsets.UTF_8);
    }

    private static String depuisUrl(String valeur) {
        if (valeur == null || valeur.isEmpty()) {
            return null;
        }
        try {
            return URLDecoder.decode(valeur, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(ABIME, e);
        }
    }

    private static boolean base64Url(String s) {
        return s.chars().allMatch(c -> c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z' || c >= '0' && c <= '9'
                || c == '-' || c == '_');
    }

    private static String utf8(String donnees) {
        try {
            byte[] octets = Base64.getUrlDecoder().decode(donnees);
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(octets)).toString();
        } catch (IllegalArgumentException | CharacterCodingException e) {
            throw new IllegalArgumentException(ABIME, e);
        }
    }

    private static String controle(String donnees) {
        CRC32 crc = new CRC32();
        crc.update(donnees.getBytes(StandardCharsets.US_ASCII));
        return String.format("%08x", crc.getValue());
    }
}
