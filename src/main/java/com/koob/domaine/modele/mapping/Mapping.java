package com.koob.domaine.modele.mapping;

import com.koob.domaine.modele.TypeMouvement;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Correspondance entre les fichiers d'un ERP et le modèle interne de koob, définie par l'utilisateur.
 *
 * @param id                  identifiant technique (minuscules, chiffres, tirets)
 * @param predefini           mapping livré avec koob, non modifiable (on le duplique pour l'adapter)
 * @param champs              source de chaque champ interne
 * @param formatDate          motif de date (ex. dd.MM.yyyy) ; vide = détection automatique
 * @param typesMouvement      code de mouvement de l'ERP → type interne
 * @param typeParDefaut       type des codes absents de la table, ou de tous les mouvements si aucune colonne type
 * @param valeursSensEntree   valeurs de la colonne sens signifiant une entrée (convention {@link ConventionSigne#SELON_SENS})
 * @param supprimerZerosCode  retire les zéros de tête des codes article numériques (« 000000000000100230 » → « 100230 »)
 * @param formatNombre        séparateur décimal des nombres ; {@link FormatNombre#AUTO} par défaut
 */
public record Mapping(String id, String libelle, String description, boolean predefini,
                      Map<ChampCible, SourceChamp> champs, String formatDate,
                      Map<String, TypeMouvement> typesMouvement, TypeMouvement typeParDefaut,
                      ConventionSigne conventionSigne, Set<String> valeursSensEntree, boolean supprimerZerosCode,
                      FormatNombre formatNombre) {

    private static final Pattern ID = Pattern.compile("[a-z0-9][a-z0-9-]{0,63}");

    public Mapping {
        if (id == null || !ID.matcher(id).matches()) {
            throw new IllegalArgumentException(
                    "Identifiant de mapping invalide : « " + id + " » (minuscules, chiffres et tirets, 64 caractères au plus)");
        }
        libelle = libelle == null || libelle.isBlank() ? id : libelle.strip();
        champs = champs == null || champs.isEmpty() ? Map.of() : Map.copyOf(new EnumMap<>(champs));
        formatDate = formatDate == null || formatDate.isBlank() ? null : formatDate.strip();
        Map<String, TypeMouvement> types = new LinkedHashMap<>();
        if (typesMouvement != null) {
            typesMouvement.forEach((code, type) -> {
                if (code != null && !code.isBlank() && type != null) {
                    types.put(code.strip(), type);
                }
            });
        }
        typesMouvement = Map.copyOf(types);
        typeParDefaut = typeParDefaut == null ? TypeMouvement.AUTRE : typeParDefaut;
        conventionSigne = conventionSigne == null ? ConventionSigne.SIGNEE : conventionSigne;
        Set<String> sens = new LinkedHashSet<>();
        if (valeursSensEntree != null) {
            valeursSensEntree.stream().filter(v -> v != null && !v.isBlank()).map(String::strip).forEach(sens::add);
        }
        valeursSensEntree = Set.copyOf(sens);
        formatNombre = formatNombre == null ? FormatNombre.AUTO : formatNombre;
    }

    public Optional<SourceChamp> source(ChampCible champ) {
        return Optional.ofNullable(champs.get(champ));
    }

    public TypeMouvement typeDe(String codeSource) {
        if (codeSource == null || codeSource.isBlank()) {
            return typeParDefaut;
        }
        String code = codeSource.strip();
        TypeMouvement type = typesMouvement.get(code);
        if (type != null) {
            return type;
        }
        // Libellés exportés avec une casse variable selon l'ERP (« Purchase », « PURCHASE »…)
        return typesMouvement.entrySet().stream()
                .filter(e -> e.getKey().equalsIgnoreCase(code))
                .map(Map.Entry::getValue)
                .findFirst().orElse(typeParDefaut);
    }

    public boolean estEntreeSelonSens(String valeurSens) {
        return valeurSens != null && valeursSensEntree.stream().anyMatch(v -> v.equalsIgnoreCase(valeurSens.strip()));
    }

    public Mapping avecPredefini(boolean valeur) {
        return new Mapping(id, libelle, description, valeur, champs, formatDate, typesMouvement, typeParDefaut,
                conventionSigne, valeursSensEntree, supprimerZerosCode, formatNombre);
    }

    /** Ce qui empêche d'utiliser ce mapping pour un import ; vide s'il est complet. */
    public List<String> anomalies() {
        List<String> anomalies = new ArrayList<>();
        for (ChampCible champ : ChampCible.values()) {
            if (champ.obligatoire() && !champs.containsKey(champ)) {
                anomalies.add("Champ obligatoire non mappé : " + champ.libelle() + " (" + champ.nature().name().toLowerCase() + ")");
            }
        }
        if (conventionSigne == ConventionSigne.SELON_SENS) {
            if (!champs.containsKey(ChampCible.MOUVEMENT_SENS)) {
                anomalies.add("La convention « selon le sens » exige de mapper le champ Sens");
            }
            if (valeursSensEntree.isEmpty()) {
                anomalies.add("La convention « selon le sens » exige au moins une valeur signifiant une entrée");
            }
        }
        if (formatDate != null) {
            try {
                DateTimeFormatter.ofPattern(formatDate);
            } catch (IllegalArgumentException e) {
                anomalies.add("Format de date invalide : " + formatDate);
            }
        }
        return anomalies;
    }
}
