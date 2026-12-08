package com.koob.domaine.modele.organisation;

import com.koob.domaine.modele.CleArticle;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Référentiel de l'organisation : portefeuilles des approvisionneurs, postes de travail et bord de ligne.
 * Il survit aux imports de données : on le charge une fois, on l'ajuste ensuite dans koob.
 */
public record Organisation(List<AffectationArticle> affectations, List<PosteTravail> postes) {

    public static final Organisation VIDE = new Organisation(List.of(), List.of());

    public Organisation {
        affectations = affectations == null ? List.of() : List.copyOf(affectations);
        postes = postes == null ? List.of()
                : postes.stream().sorted(Comparator.comparing(PosteTravail::code)).toList();
    }

    public Map<CleArticle, AffectationArticle> parArticle() {
        return affectations.stream().collect(Collectors.toMap(AffectationArticle::cle, Function.identity(),
                (a, b) -> b, LinkedHashMap::new));
    }

    public Optional<PosteTravail> poste(String code) {
        return postes.stream().filter(p -> p.code().equals(code)).findFirst();
    }

    public Organisation avecPoste(PosteTravail poste) {
        List<PosteTravail> autres = postes.stream().filter(p -> !p.code().equals(poste.code())).toList();
        return new Organisation(affectations, Stream.concat(autres.stream(), Stream.of(poste)).toList());
    }

    public Organisation avecAffectation(AffectationArticle affectation) {
        List<AffectationArticle> autres = affectations.stream().filter(a -> !a.cle().equals(affectation.cle())).toList();
        return new Organisation(Stream.concat(autres.stream(), Stream.of(affectation)).toList(), postes);
    }
}
