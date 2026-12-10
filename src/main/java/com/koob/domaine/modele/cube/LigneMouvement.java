package com.koob.domaine.modele.cube;

import com.koob.domaine.modele.TypeMouvement;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Un mouvement tel qu'importé, avec la désignation et la valeur de l'article : le détail d'une case du cube. */
public record LigneMouvement(LocalDate date, String codeArticle, String designation, String site, String magasin,
                             TypeMouvement type, String codeOrigine, BigDecimal quantite, BigDecimal valeur) {
}
