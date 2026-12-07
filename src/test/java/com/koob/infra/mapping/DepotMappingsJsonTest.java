package com.koob.infra.mapping;

import com.koob.domaine.modele.TypeMouvement;
import com.koob.domaine.modele.mapping.ChampCible;
import com.koob.domaine.modele.mapping.ConventionSigne;
import com.koob.domaine.modele.mapping.Mapping;
import com.koob.domaine.modele.mapping.SourceChamp;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DepotMappingsJsonTest {

    private final JsonMapper json = JsonMapper.builder().build();

    private Mapping sapTables() throws Exception {
        try (InputStream flux = getClass().getResourceAsStream("/mappings/sap-tables.json")) {
            return DepotMappingsJson.lire(json, flux);
        }
    }

    @Test
    void charge_le_mapping_sap_predefini() throws Exception {
        Mapping sap = sapTables();

        assertThat(sap.anomalies()).isEmpty();
        assertThat(sap.conventionSigne()).isEqualTo(ConventionSigne.SELON_SENS);
        assertThat(sap.typeDe("261")).isEqualTo(TypeMouvement.CONSOMMATION);
        assertThat(sap.typeDe("101")).isEqualTo(TypeMouvement.RECEPTION);
        assertThat(sap.source(ChampCible.MOUVEMENT_SENS)).contains(SourceChamp.colonne("SHKZG"));
    }

    @Test
    void enregistre_relit_et_supprime_un_mapping_utilisateur(@TempDir Path repertoire) throws Exception {
        var depot = new DepotMappingsJson(json, repertoire, List.of(sapTables()));
        Mapping utilisateur = new Mapping("sage-x3", "Sage X3 usine", null, false,
                Map.of(ChampCible.ARTICLE_SITE, SourceChamp.fixe("LYON")), "dd/MM/yyyy",
                Map.of("6", TypeMouvement.CONSOMMATION), TypeMouvement.AUTRE, ConventionSigne.SELON_TYPE, Set.of(), false, null);

        depot.enregistrer(utilisateur);

        assertThat(Files.exists(repertoire.resolve("sage-x3.json"))).isTrue();
        assertThat(depot.obtenir("sage-x3")).contains(utilisateur);
        assertThat(depot.lister()).extracting(Mapping::id).containsExactly("sap-tables", "sage-x3");
        assertThat(depot.lister().getFirst().predefini()).isTrue();

        depot.supprimer("sage-x3");
        assertThat(depot.obtenir("sage-x3")).isEmpty();
    }

    @Test
    void ignore_un_fichier_abime_et_protege_les_identifiants_predefinis(@TempDir Path repertoire) throws Exception {
        Files.writeString(repertoire.resolve("abime.json"), "{ pas du json");
        var depot = new DepotMappingsJson(json, repertoire, List.of(sapTables()));

        assertThat(depot.lister()).extracting(Mapping::id).containsExactly("sap-tables");
        assertThatThrownBy(() -> depot.enregistrer(sapTables())).isInstanceOf(IllegalArgumentException.class);
    }
}
