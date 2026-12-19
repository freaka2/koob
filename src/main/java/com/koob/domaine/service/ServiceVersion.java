package com.koob.domaine.service;

import com.koob.domaine.modele.acces.Contact;
import com.koob.domaine.modele.version.EtatVersion;
import com.koob.domaine.modele.version.VersionPubliee;
import com.koob.domaine.port.entrant.VerifierVersion;
import com.koob.domaine.port.sortant.SourceVersions;

import java.util.Arrays;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compare la version installée à la dernière publiée. Rien n'est demandé à l'extérieur sans appel explicite à
 * {@link #verifier()} : c'est l'utilisateur qui l'active.
 */
public final class ServiceVersion implements VerifierVersion {

    private static final Pattern NUMERO = Pattern.compile("^v?(\\d+(?:\\.\\d+){0,3})");

    private final String actuelle;
    private final String codeSource;
    private final SourceVersions source;

    /**
     * @param actuelle   version installée ; nulle ou vide si elle n'est pas connue (la vérification est alors coupée)
     * @param codeSource adresse https du dépôt (GitHub, Forgejo, GitLab…) ; la barre finale est retirée
     */
    public ServiceVersion(String actuelle, String codeSource, SourceVersions source) {
        this.actuelle = actuelle == null || actuelle.isBlank() ? null : actuelle.strip();
        String adresse = codeSource == null ? "" : codeSource.strip();
        while (adresse.endsWith("/")) {
            adresse = adresse.substring(0, adresse.length() - 1);
        }
        this.codeSource = adresse;
        if (!Contact.url(this.codeSource)) {
            throw new IllegalArgumentException("Adresse du code source invalide : une adresse https est attendue, pas « "
                    + this.codeSource + " »");
        }
        this.source = source;
    }

    @Override
    public EtatVersion etat() {
        return new EtatVersion(actuelle, actuelle != null, null, null, false, codeSource);
    }

    @Override
    public EtatVersion verifier() {
        if (actuelle == null) {
            return etat();
        }
        Optional<VersionPubliee> derniere = source.derniere();
        if (derniere.isEmpty()) {
            return etat();
        }
        VersionPubliee v = derniere.get();
        return new EtatVersion(actuelle, true, v.numero(), v.adresse(), comparer(v.numero(), actuelle) > 0,
                codeSource);
    }

    /**
     * Compare deux numéros « 1.2.3 » nombre par nombre (« v » initial et suffixe « -beta » ignorés, nombres manquants
     * à zéro). Un numéro illisible est plus ancien que tout autre.
     */
    static int comparer(String a, String b) {
        int[] x = nombres(a);
        int[] y = nombres(b);
        if (x.length == 0 || y.length == 0) {
            return Integer.compare(x.length == 0 ? 0 : 1, y.length == 0 ? 0 : 1);
        }
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int c = Integer.compare(i < x.length ? x[i] : 0, i < y.length ? y[i] : 0);
            if (c != 0) {
                return c;
            }
        }
        return 0;
    }

    private static int[] nombres(String numero) {
        Matcher m = NUMERO.matcher(numero == null ? "" : numero.strip());
        if (!m.find()) {
            return new int[0];
        }
        return Arrays.stream(m.group(1).split("\\.")).mapToInt(n -> {
            try {
                return Integer.parseInt(n);
            } catch (NumberFormatException e) {
                return Integer.MAX_VALUE;
            }
        }).toArray();
    }
}
