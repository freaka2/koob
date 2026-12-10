package com.koob.infra.duckdb;

import com.koob.domaine.modele.cube.ResultatRequete;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Requêtes SQL libres, en lecture seule, sur des tables publiées sous des noms stables.
 *
 * <p>La requête est d'abord analysée par DuckDB lui-même ({@code json_serialize_sql}, qui ne sait sérialiser que des
 * SELECT) : une seule instruction, et dans son arbre, que des tables publiées ou des sous-requêtes nommées, aucune
 * fonction de table (lecture de fichiers…) ni fonction système. Elle est ensuite exécutée dans une sous-requête, avec
 * une limite de lignes et un délai au-delà duquel elle est interrompue.
 */
final class RequetesLibres {

    /** Tables publiées : nom pour l'utilisateur → requête sur le schéma interne. */
    static final Map<String, String> TABLES = new LinkedHashMap<>();

    static {
        TABLES.put("articles", "SELECT code, site, designation, unite, famille, prix_unitaire, stock_actuel, "
                + "delai_jours, stock_securite, taille_lot, qte_palette, volume_unitaire, minimum_commande, "
                + "multiple_commande FROM dim_article");
        TABLES.put("mouvements", "SELECT code_article, site, magasin, date_mvt, type, code_origine, quantite "
                + "FROM fait_mouvement");
        TABLES.put("receptions", "SELECT code_article, site, fournisseur, commande, date_commande, date_prevue, "
                + "date_reception, quantite FROM fait_reception");
        TABLES.put("commandes_ouvertes", "SELECT code_article, site, fournisseur, commande, poste, quantite, "
                + "date_prevue, date_commande FROM fait_commande_ouverte");
    }

    /** Fonctions qui lisent hors des tables (fichiers, environnement, réglages, catalogue) ou changent un état. */
    private static final Pattern FONCTIONS_INTERDITES = Pattern.compile(
            "^(read_.*|.*_scan|glob|getenv|current_setting|duckdb_.*|pragma_.*|sqlite_.*|parquet_.*|iceberg_.*|"
                    + "delta_.*|sniff_csv|which_secret|query|query_table|nextval|currval|setseed|checkpoint|"
                    + "force_checkpoint|load_.*|install_.*|enable_.*|disable_.*|set_.*|ducklake_.*|postgres_.*|"
                    + "mysql_.*|http_.*|json_execute_serialized_sql|json_deserialize_sql|"
                    + "repository|extensions?|temp_.*|test_.*|pg_.*|has_.*_privilege|current_schemas?|"
                    + "current_database|current_catalog|current_query)$",
            Pattern.CASE_INSENSITIVE);

    /** Fonctions de table sans accès extérieur : suites de nombres ou de dates. */
    private static final Set<String> FONCTIONS_DE_TABLE_PERMISES = Set.of("range", "generate_series");

    static final long DELAI_SECONDES = 15;

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final ScheduledExecutorService MINUTERIE = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "koob-sql-minuterie");
        t.setDaemon(true);
        return t;
    });

    private RequetesLibres() {
    }

    /**
     * Retire les points-virgules finaux, chacun éventuellement suivi de commentaires « -- ». Une boucle plutôt qu'une
     * expression régulière : chaque caractère est lu une fois au plus, quelle que soit la requête reçue.
     */
    static String sansFin(String sql) {
        String r = sql.strip();
        int fin = r.length();
        for (int i = r.lastIndexOf(';', fin - 1); i >= 0 && queDesCommentaires(r, i + 1, fin);
                i = r.lastIndexOf(';', fin - 1)) {
            fin = i;
        }
        return r.substring(0, fin).strip();
    }

    /** Vrai si chaque ligne de {@code r[debut, fin)} est vide ou commence par « -- ». */
    private static boolean queDesCommentaires(String r, int debut, int fin) {
        boolean debutDeLigne = true;
        for (int i = debut; i < fin; i++) {
            char c = r.charAt(i);
            if (c == '\n') {
                debutDeLigne = true;
            } else if (debutDeLigne && !Character.isWhitespace(c)) {
                if (!r.startsWith("--", i)) {
                    return false;
                }
                debutDeLigne = false;
            }
        }
        return true;
    }

    static ResultatRequete executer(Connection connexion, String sql, int limite) {
        // Point-virgule final, éventuellement suivi de commentaires de fin de ligne : retiré avant l'encapsulation.
        String requete = sansFin(sql);
        valider(connexion, requete);
        String cte = TABLES.entrySet().stream().map(e -> e.getKey() + " AS (" + e.getValue() + ")")
                .collect(Collectors.joining(",\n"));
        // Retour à la ligne avant la parenthèse : un commentaire « -- » en fin de requête ne la masque pas.
        String complete = "WITH " + cte + "\nSELECT * FROM (\n" + requete + "\n) AS resultat LIMIT " + (limite + 1);
        long debut = System.nanoTime();
        try (Statement st = connexion.createStatement()) {
            ScheduledFuture<?> minuterie = MINUTERIE.schedule(() -> {
                try {
                    st.cancel();
                } catch (SQLException ignoree) {
                    // la requête vient de se terminer
                }
            }, DELAI_SECONDES, TimeUnit.SECONDS);
            try (ResultSet rs = st.executeQuery(complete)) {
                ResultSetMetaData meta = rs.getMetaData();
                List<String> colonnes = new ArrayList<>();
                for (int i = 1; i <= meta.getColumnCount(); i++) {
                    colonnes.add(meta.getColumnLabel(i));
                }
                List<List<Object>> lignes = new ArrayList<>();
                boolean tronque = false;
                while (rs.next()) {
                    if (lignes.size() == limite) {
                        tronque = true;
                        break;
                    }
                    List<Object> ligne = new ArrayList<>(colonnes.size());
                    for (int i = 1; i <= colonnes.size(); i++) {
                        ligne.add(valeur(rs.getObject(i)));
                    }
                    lignes.add(ligne);
                }
                return new ResultatRequete(colonnes, lignes, tronque, (System.nanoTime() - debut) / 1_000_000);
            } finally {
                minuterie.cancel(false);
            }
        } catch (SQLException e) {
            String message = e.getMessage() == null ? "" : e.getMessage();
            if (message.contains("Interrupt")) {
                throw new IllegalArgumentException("Requête interrompue au bout de " + DELAI_SECONDES + " secondes");
            }
            throw new IllegalArgumentException("Requête refusée par DuckDB : " + premiereLigne(message));
        }
    }

    private static Object valeur(Object v) {
        if (v == null || v instanceof Number || v instanceof Boolean) {
            return v instanceof BigDecimal b ? b.stripTrailingZeros() : v;
        }
        return v.toString();
    }

    private static String premiereLigne(String message) {
        int i = message.indexOf('\n');
        return i < 0 ? message : message.substring(0, i);
    }

    /** Refuse tout ce qui n'est pas une seule lecture des tables publiées. */
    static void valider(Connection connexion, String sql) {
        JsonNode arbre;
        try (PreparedStatement ps = connexion.prepareStatement("SELECT json_serialize_sql(?::VARCHAR)")) {
            ps.setString(1, sql);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                arbre = JSON.readTree(rs.getString(1));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Analyse de la requête impossible", e);
        }
        if (arbre.path("error").asBoolean(false)) {
            if ("not implemented".equals(arbre.path("error_type").asString(""))) {
                throw new IllegalArgumentException("Seules les requêtes de lecture (SELECT) sont acceptées, une à la fois");
            }
            throw new IllegalArgumentException("Requête invalide : " + premiereLigne(arbre.path("error_message").asString("")));
        }
        if (arbre.path("statements").size() != 1) {
            throw new IllegalArgumentException("Une seule requête à la fois");
        }
        Set<String> nommees = new HashSet<>();
        collecterSousRequetesNommees(arbre, nommees);
        for (String nom : nommees) {
            if (relationExiste(connexion, nom)) {
                throw new IllegalArgumentException("Nom de sous-requête réservé : " + nom);
            }
        }
        Set<String> permises = new HashSet<>(TABLES.keySet());
        permises.addAll(nommees);
        parcourir(arbre, permises);
    }

    private static void collecterSousRequetesNommees(JsonNode n, Set<String> noms) {
        if (n.isObject()) {
            JsonNode map = n.path("cte_map").path("map");
            map.forEach(e -> noms.add(e.path("key").asString("").toLowerCase(Locale.ROOT)));
        }
        n.forEach(enfant -> collecterSousRequetesNommees(enfant, noms));
    }

    private static void parcourir(JsonNode n, Set<String> permises) {
        if (n.isObject()) {
            String type = n.path("type").asString("");
            if ("TABLE_FUNCTION".equals(type)
                    && !FONCTIONS_DE_TABLE_PERMISES.contains(n.path("function").path("function_name").asString(""))) {
                throw new IllegalArgumentException("Fonctions de table interdites : "
                        + n.path("function").path("function_name").asString("?"));
            }
            // DESCRIBE et SUMMARIZE d'une table publiée ; pas SHOW TABLES, qui listerait le schéma interne.
            if ("SHOW_REF".equals(type) && !permises.contains(n.path("table_name").asString("").toLowerCase(Locale.ROOT))
                    && n.path("query").isNull()) {
                throw new IllegalArgumentException("Seules les tables publiées peuvent être décrites : "
                        + String.join(", ", TABLES.keySet()));
            }
            if ("BASE_TABLE".equals(type)) {
                String table = n.path("table_name").asString("").toLowerCase(Locale.ROOT);
                if (!n.path("schema_name").asString("").isEmpty() || !n.path("catalog_name").asString("").isEmpty()
                        || !permises.contains(table)) {
                    throw new IllegalArgumentException("Table inconnue : " + n.path("table_name").asString("")
                            + ". Tables disponibles : " + String.join(", ", TABLES.keySet()));
                }
            }
            if (n.has("function_name") && FONCTIONS_INTERDITES.matcher(n.path("function_name").asString("")).matches()) {
                throw new IllegalArgumentException("Fonction interdite : " + n.path("function_name").asString(""));
            }
        }
        n.forEach(enfant -> parcourir(enfant, permises));
    }

    /** Vrai si le nom désigne déjà une table ou une vue (du schéma ou du système) : il ne peut pas être masqué. */
    private static boolean relationExiste(Connection connexion, String nom) {
        try (PreparedStatement ps = connexion.prepareStatement("""
                SELECT count(*) FROM (SELECT table_name AS n FROM duckdb_tables()
                                      UNION ALL SELECT view_name FROM duckdb_views())
                WHERE lower(n) = ?""")) {
            ps.setString(1, nom);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getLong(1) > 0 || TABLES.containsKey(nom);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Lecture du catalogue impossible", e);
        }
    }
}
