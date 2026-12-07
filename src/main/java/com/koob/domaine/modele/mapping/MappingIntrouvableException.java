package com.koob.domaine.modele.mapping;

public class MappingIntrouvableException extends RuntimeException {

    public MappingIntrouvableException(String id) {
        super("Mapping introuvable : " + id);
    }
}
