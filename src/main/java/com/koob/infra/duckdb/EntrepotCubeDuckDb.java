package com.koob.infra.duckdb;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.ExtractionInvalideException;
import com.koob.domaine.modele.CleArticle;
import com.koob.domaine.modele.MouvementStock;
import com.koob.domaine.modele.analyse.FluxJournalier;
import com.koob.domaine.modele.TypeMouvement;
import com.koob.domaine.modele.cube.CelluleCube;
import com.koob.domaine.modele.cube.Dimension;
import com.koob.domaine.modele.cube.EtatEntrepot;
import com.koob.domaine.modele.cube.LigneMouvement;
import com.koob.domaine.modele.cube.PageMouvements;
import com.koob.domaine.modele.cube.RequeteCube;
import com.koob.domaine.modele.cube.ResultatCube;
import com.koob.domaine.modele.cube.ResultatRequete;
import com.koob.domaine.port.sortant.DepotReceptions;
import com.koob.domaine.port.sortant.EntrepotCube;
import com.koob.domaine.modele.appro.CommandeOuverte;
import com.koob.domaine.modele.appro.ReceptionAchat;
import org.duckdb.DuckDBAppender;
import org.duckdb.DuckDBConnection;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.function.Consumer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Entrepôt en étoile sur DuckDB (base fichier locale, ou en mémoire avec l'URL {@code jdbc:duckdb:}) :
 * table de faits {@code fait_mouvement} et dimension {@code dim_article}.
 * Les cubes sont calculés à la demande par GROUP BY / ROLLUP, le moteur colonnaire de DuckDB
 * rendant inutile la pré-agrégation à ces volumes.
 */
public final class EntrepotCubeDuckDb implements StockageCube {

    private static final String COLONNES_ARTICLE =
            "code, site, designation, unite, famille, prix_unitaire, stock_actuel, delai_jours, stock_securite, taille_lot, "
                    + "qte_palette, volume_unitaire, minimum_commande, multiple_commande";

    /** Expressions SQL des dimensions : construites uniquement à partir de l'énumération, jamais d'une saisie. */
    private static final Map<Dimension, String> EXPRESSIONS = new EnumMap<>(Map.ofEntries(
            Map.entry(Dimension.ARTICLE, "m.code_article"),
            Map.entry(Dimension.FAMILLE, "coalesce(a.famille, '(sans famille)')"),
            Map.entry(Dimension.SITE, "m.site"),
            Map.entry(Dimension.MAGASIN, "coalesce(m.magasin, '(sans magasin)')"),
            Map.entry(Dimension.TYPE_MOUVEMENT, "m.type"),
            Map.entry(Dimension.ANNEE, "CAST(year(m.date_mvt) AS VARCHAR)"),
            Map.entry(Dimension.MOIS, "strftime(m.date_mvt, '%Y-%m')"),
            Map.entry(Dimension.CLASSE_ABC, "coalesce(c.classe_abc, '" + RequeteCube.NON_CLASSE + "')"),
            Map.entry(Dimension.CLASSE_XYZ, "coalesce(c.classe_xyz, '" + RequeteCube.NON_CLASSE + "')"),
            Map.entry(Dimension.SEGMENT, "coalesce(c.segment, '" + RequeteCube.NON_CLASSE + "')"),
            Map.entry(Dimension.ETAT_STOCK, "coalesce(c.etat_stock, '" + RequeteCube.NON_CLASSE + "')")));

    /** Colonnes du classement joint aux mouvements, dans l'ordre des tableaux passés en paramètres. */
    private static final List<Dimension> CLASSEMENT =
            List.of(Dimension.CLASSE_ABC, Dimension.CLASSE_XYZ, Dimension.SEGMENT, Dimension.ETAT_STOCK);

    private final Connection connexion;
    /** Tirée au hasard à l'ouverture puis à chaque écriture validée : propre à cet entrepôt. */
    private volatile String version = nouvelleVersion();

    public EntrepotCubeDuckDb(String urlJdbc) {
        this(urlJdbc, null);
    }

    /** {@code preparation} configure la connexion (base attachée, limites) avant la création du schéma. */
    private EntrepotCubeDuckDb(String urlJdbc, Preparation preparation) {
        try {
            this.connexion = DriverManager.getConnection(urlJdbc);
        } catch (SQLException e) {
            throw new IllegalStateException("Ouverture de la base DuckDB impossible : " + urlJdbc, e);
        }
        try {
            if (preparation != null) {
                try (Statement st = connexion.createStatement()) {
                    preparation.executer(st);
                }
            }
            creerSchema();
        } catch (SQLException e) {
            close();
            throw new IllegalStateException("Ouverture de la base DuckDB impossible", e);
        }
    }

    @FunctionalInterface
    private interface Preparation {
        void executer(Statement st) throws SQLException;
    }

    private void creerSchema() throws SQLException {
        try (Statement st = connexion.createStatement()) {
            st.execute("""
                    CREATE TABLE IF NOT EXISTS dim_article (
                        code          VARCHAR NOT NULL,
                        site          VARCHAR NOT NULL,
                        designation   VARCHAR,
                        unite         VARCHAR,
                        famille       VARCHAR,
                        prix_unitaire DECIMAL(18, 6) NOT NULL)""");
            // Colonnes ajoutées après la première version : migration des bases existantes.
            st.execute("ALTER TABLE dim_article ADD COLUMN IF NOT EXISTS stock_actuel DECIMAL(18, 3)");
            st.execute("ALTER TABLE dim_article ADD COLUMN IF NOT EXISTS delai_jours INTEGER");
            st.execute("ALTER TABLE dim_article ADD COLUMN IF NOT EXISTS stock_securite DECIMAL(18, 3)");
            st.execute("ALTER TABLE dim_article ADD COLUMN IF NOT EXISTS taille_lot DECIMAL(18, 3)");
            st.execute("ALTER TABLE dim_article ADD COLUMN IF NOT EXISTS qte_palette DECIMAL(18, 3)");
            st.execute("ALTER TABLE dim_article ADD COLUMN IF NOT EXISTS volume_unitaire DECIMAL(18, 6)");
            st.execute("ALTER TABLE dim_article ADD COLUMN IF NOT EXISTS minimum_commande DECIMAL(18, 3)");
            st.execute("ALTER TABLE dim_article ADD COLUMN IF NOT EXISTS multiple_commande DECIMAL(18, 3)");
            st.execute("""
                    CREATE TABLE IF NOT EXISTS fait_mouvement (
                        code_article VARCHAR NOT NULL,
                        site         VARCHAR NOT NULL,
                        magasin      VARCHAR,
                        date_mvt     DATE NOT NULL,
                        type         VARCHAR NOT NULL,
                        code_origine VARCHAR,
                        quantite     DECIMAL(18, 3) NOT NULL)""");
            st.execute("""
                    CREATE TABLE IF NOT EXISTS fait_reception (
                        code_article   VARCHAR NOT NULL,
                        site           VARCHAR NOT NULL,
                        fournisseur    VARCHAR NOT NULL,
                        commande       VARCHAR,
                        date_commande  DATE NOT NULL,
                        date_prevue    DATE,
                        date_reception DATE NOT NULL,
                        quantite       DECIMAL(18, 3))""");
            st.execute("""
                    CREATE TABLE IF NOT EXISTS fait_commande_ouverte (
                        code_article  VARCHAR NOT NULL,
                        site          VARCHAR NOT NULL,
                        fournisseur   VARCHAR,
                        commande      VARCHAR,
                        poste         VARCHAR,
                        quantite      DECIMAL(18, 3) NOT NULL,
                        date_prevue   DATE NOT NULL,
                        date_commande DATE)""");
        }
    }

    /**
     * Les mouvements sont écrits au fil de leur parcours, sans être gardés en mémoire. Si le parcours échoue
     * (fichier illisible en cours de route), la transaction est annulée : le contenu précédent reste en place.
     */
    @Override
    public synchronized void remplacer(List<Article> articles, Iterable<MouvementStock> mouvements) {
        long ecrits = 0;
        try {
            connexion.setAutoCommit(false);
            try (Statement st = connexion.createStatement()) {
                st.execute("DELETE FROM fait_reception");
                st.execute("DELETE FROM fait_commande_ouverte");
                st.execute("DELETE FROM fait_mouvement");
                st.execute("DELETE FROM dim_article");
            }
            // Appender, comme pour les mouvements : un INSERT préparé exécuté par lot reste ligne à ligne dans DuckDB
            // (une demi-minute pour 15 000 articles). Les colonnes suivent l'ordre de la table (COLONNES_ARTICLE).
            try (DuckDBAppender appender = connexion.unwrap(DuckDBConnection.class)
                    .createAppender(DuckDBConnection.DEFAULT_SCHEMA, "dim_article")) {
                for (Article a : articles) {
                    appender.beginRow();
                    appender.append(a.code());
                    appender.append(a.site());
                    texteOuNull(appender, a.designation());
                    texteOuNull(appender, a.unite());
                    texteOuNull(appender, a.famille());
                    decimalOuNull(appender, a.prixUnitaire(), 6);
                    decimalOuNull(appender, a.stockActuel(), 3);
                    if (a.delaiJours() == null) {
                        appender.appendNull();
                    } else {
                        appender.append(a.delaiJours());
                    }
                    decimalOuNull(appender, a.stockSecurite(), 3);
                    decimalOuNull(appender, a.tailleLot(), 3);
                    decimalOuNull(appender, a.quantiteParPalette(), 3);
                    decimalOuNull(appender, a.volumeUnitaire(), 6);
                    decimalOuNull(appender, a.minimumCommande(), 3);
                    decimalOuNull(appender, a.multipleCommande(), 3);
                    appender.endRow();
                }
            }
            // L'appender DuckDB écrit par blocs colonnaires : des centaines de milliers de lignes par seconde,
            // là où un INSERT par ligne plafonne à quelques milliers.
            try (DuckDBAppender appender = connexion.unwrap(DuckDBConnection.class)
                    .createAppender(DuckDBConnection.DEFAULT_SCHEMA, "fait_mouvement")) {
                for (MouvementStock m : mouvements) {
                    appender.beginRow();
                    appender.append(m.codeArticle());
                    appender.append(m.site());
                    texteOuNull(appender, m.magasin());
                    appender.append(m.date());
                    appender.append(m.type().name());
                    texteOuNull(appender, m.codeOrigine());
                    appender.append(m.quantite().setScale(3, RoundingMode.HALF_UP));
                    appender.endRow();
                    ecrits++;
                }
            }
            connexion.commit();
            version = nouvelleVersion();
        } catch (SQLException e) {
            annuler();
            String message = String.valueOf(e.getMessage());
            if (message.contains("Out of Memory") || message.contains("could not allocate")) {
                // Mémoire de la base plafonnée et débordement sur disque impossible. Le cube précédent reste en place.
                throw new ExtractionInvalideException(String.format(java.util.Locale.FRANCE,
                        "Mémoire insuffisante pour charger l'extraction (arrêt après %,d mouvements). Réduisez la "
                                + "période ou le nombre de sites de l'extraction.", ecrits));
            }
            throw new IllegalStateException("Chargement de l'entrepôt DuckDB impossible", e);
        } catch (RuntimeException e) {
            annuler();
            throw e;
        } finally {
            retablirAutoCommit();
        }
    }

    @Override
    public synchronized ResultatCube interroger(RequeteCube requete) {
        List<Dimension> dimensions = requete.dimensions();
        List<String> expressions = dimensions.stream().map(EXPRESSIONS::get).toList();
        List<Object> parametres = new ArrayList<>();

        StringBuilder sql = new StringBuilder("SELECT ");
        for (int i = 0; i < expressions.size(); i++) {
            sql.append(expressions.get(i)).append(" AS d").append(i).append(", ");
        }
        sql.append("""
                coalesce(sum(m.quantite), 0) AS quantite,
                coalesce(round(sum(m.quantite * a.prix_unitaire), 2), 0) AS valeur,
                count(*) AS nb""");
        sql.append(depuis(requete, parametres));
        if (!expressions.isEmpty()) {
            String liste = String.join(", ", expressions);
            sql.append(requete.sousTotaux() ? " GROUP BY ROLLUP (" + liste + ")" : " GROUP BY " + liste);
            sql.append(" ORDER BY ");
            for (int i = 0; i < expressions.size(); i++) {
                sql.append(i == 0 ? "" : ", ").append("d").append(i).append(" NULLS LAST");
            }
        }

        try (PreparedStatement ps = connexion.prepareStatement(sql.toString())) {
            lier(ps, parametres);
            List<CelluleCube> cellules = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Map<Dimension, String> coordonnees = new LinkedHashMap<>();
                    for (int i = 0; i < dimensions.size(); i++) {
                        coordonnees.put(dimensions.get(i), rs.getString("d" + i));
                    }
                    cellules.add(new CelluleCube(coordonnees, rs.getBigDecimal("quantite"),
                            rs.getBigDecimal("valeur"), rs.getLong("nb")));
                }
            }
            return new ResultatCube(dimensions, cellules);
        } catch (SQLException e) {
            throw new IllegalStateException("Interrogation du cube impossible", e);
        }
    }

    @Override
    public synchronized PageMouvements mouvements(RequeteCube requete, int debut, int limite) {
        List<Object> parametres = new ArrayList<>();
        String depuis = depuis(requete, parametres);
        try {
            long total;
            try (PreparedStatement ps = connexion.prepareStatement("SELECT count(*)" + depuis)) {
                lier(ps, parametres);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    total = rs.getLong(1);
                }
            }
            List<LigneMouvement> lignes = new ArrayList<>();
            try (PreparedStatement ps = connexion.prepareStatement("""
                    SELECT CAST(m.date_mvt AS VARCHAR) AS date_mvt, m.code_article, a.designation, m.site, m.magasin,
                           m.type, m.code_origine, m.quantite, round(m.quantite * a.prix_unitaire, 2) AS valeur"""
                    + depuis + " ORDER BY m.date_mvt DESC, m.code_article, m.site, m.magasin LIMIT ? OFFSET ?")) {
                lier(ps, parametres);
                ps.setInt(parametres.size() + 1, limite);
                ps.setInt(parametres.size() + 2, debut);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        lignes.add(new LigneMouvement(date(rs.getString("date_mvt")), rs.getString("code_article"),
                                rs.getString("designation"), rs.getString("site"), rs.getString("magasin"),
                                TypeMouvement.valueOf(rs.getString("type")), rs.getString("code_origine"),
                                rs.getBigDecimal("quantite"), rs.getBigDecimal("valeur")));
                    }
                }
            }
            return new PageMouvements(total, debut, lignes);
        } catch (SQLException e) {
            throw new IllegalStateException("Lecture des mouvements impossible", e);
        }
    }

    @Override
    public synchronized ResultatRequete requeteLibre(String sql, int limite) {
        return RequetesLibres.executer(connexion, sql, limite);
    }

    /**
     * Clauses FROM et WHERE communes au cube et au détail : jointure de l'article (et du classement issu de
     * l'analyse si la requête en a besoin), types, dates, filtres et exclusions. Seules les valeurs passent en
     * paramètres ; les expressions viennent de l'énumération.
     */
    private String depuis(RequeteCube requete, List<Object> parametres) {
        StringBuilder sql = new StringBuilder("""

                FROM fait_mouvement m
                LEFT JOIN dim_article a ON a.code = m.code_article AND a.site = m.site""");
        if (requete.utiliseLAnalyse()) {
            // Classement passé en tableaux : rien n'est écrit dans la base pour une simple lecture.
            int n = requete.classements().size();
            List<List<String>> colonnes = new ArrayList<>();
            for (int i = 0; i < 2 + CLASSEMENT.size(); i++) {
                colonnes.add(new ArrayList<>(n));
            }
            requete.classements().forEach((cle, classes) -> {
                colonnes.get(0).add(cle.code());
                colonnes.get(1).add(cle.site());
                for (int i = 0; i < CLASSEMENT.size(); i++) {
                    colonnes.get(2 + i).add(classes.get(CLASSEMENT.get(i)));
                }
            });
            sql.append("""

                    LEFT JOIN (SELECT unnest(?::VARCHAR[]) AS code, unnest(?::VARCHAR[]) AS site,
                                      unnest(?::VARCHAR[]) AS classe_abc, unnest(?::VARCHAR[]) AS classe_xyz,
                                      unnest(?::VARCHAR[]) AS segment, unnest(?::VARCHAR[]) AS etat_stock) c
                           ON c.code = m.code_article AND c.site = m.site""");
            parametres.addAll(colonnes);
        }
        sql.append("\nWHERE 1 = 1");
        if (!requete.types().isEmpty()) {
            sql.append(" AND m.type IN (")
                    .append(requete.types().stream().map(t -> "?").collect(Collectors.joining(", ")))
                    .append(')');
            requete.types().stream().map(TypeMouvement::name).sorted().forEach(parametres::add);
        }
        if (requete.du() != null) {
            sql.append(" AND m.date_mvt >= CAST(? AS DATE)");
            parametres.add(requete.du().toString());
        }
        if (requete.au() != null) {
            sql.append(" AND m.date_mvt <= CAST(? AS DATE)");
            parametres.add(requete.au().toString());
        }
        requete.filtres().forEach((d, valeurs) -> {
            sql.append(" AND list_contains(?::VARCHAR[], ").append(EXPRESSIONS.get(d)).append(')');
            parametres.add(List.copyOf(valeurs));
        });
        requete.exclusions().forEach((d, valeurs) -> {
            sql.append(" AND NOT list_contains(?::VARCHAR[], ").append(EXPRESSIONS.get(d)).append(')');
            parametres.add(List.copyOf(valeurs));
        });
        return sql.toString();
    }

    private void lier(PreparedStatement ps, List<Object> parametres) throws SQLException {
        for (int i = 0; i < parametres.size(); i++) {
            if (parametres.get(i) instanceof List<?> liste) {
                ps.setArray(i + 1, connexion.createArrayOf("VARCHAR", liste.toArray()));
            } else {
                ps.setString(i + 1, (String) parametres.get(i));
            }
        }
    }

    @Override
    public synchronized EtatEntrepot etat() {
        String sql = """
                SELECT (SELECT count(*) FROM dim_article),
                       (SELECT count(*) FROM fait_mouvement),
                       (SELECT CAST(min(date_mvt) AS VARCHAR) FROM fait_mouvement),
                       (SELECT CAST(max(date_mvt) AS VARCHAR) FROM fait_mouvement)""";
        try (Statement st = connexion.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            rs.next();
            return new EtatEntrepot(rs.getLong(1), rs.getLong(2), date(rs.getString(3)), date(rs.getString(4)));
        } catch (SQLException e) {
            throw new IllegalStateException("Lecture de l'état de l'entrepôt impossible", e);
        }
    }

    @Override
    public synchronized List<Article> articles() {
        String sql = "SELECT " + COLONNES_ARTICLE + " FROM dim_article ORDER BY code, site";
        try (Statement st = connexion.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            List<Article> articles = new ArrayList<>();
            while (rs.next()) {
                Object delai = rs.getObject("delai_jours");
                articles.add(new Article(rs.getString("code"), rs.getString("site"), rs.getString("designation"),
                        rs.getString("unite"), rs.getString("famille"), rs.getBigDecimal("prix_unitaire"),
                        rs.getBigDecimal("stock_actuel"), delai == null ? null : ((Number) delai).intValue(),
                        rs.getBigDecimal("stock_securite"), rs.getBigDecimal("taille_lot"),
                        rs.getBigDecimal("qte_palette"), rs.getBigDecimal("volume_unitaire"),
                        rs.getBigDecimal("minimum_commande"), rs.getBigDecimal("multiple_commande")));
            }
            return articles;
        } catch (SQLException e) {
            throw new IllegalStateException("Lecture des articles impossible", e);
        }
    }

    @Override
    public synchronized void parcourirFluxJournaliers(Consumer<FluxJournalier> consommateur) {
        String sql = """
                SELECT code_article, site, CAST(date_mvt AS VARCHAR) AS jour,
                       sum(quantite) AS net,
                       sum(CASE WHEN type IN ('CONSOMMATION', 'VENTE') THEN -quantite ELSE 0 END) AS conso,
                       sum(CASE WHEN type = 'RECEPTION' AND quantite > 0 THEN quantite ELSE 0 END) AS recu,
                       count(*) FILTER (WHERE type = 'RECEPTION' AND quantite > 0) AS nb_rec,
                       count(*) FILTER (WHERE type IN ('CONSOMMATION', 'VENTE') AND quantite < 0) AS nb_sorties
                FROM fait_mouvement
                GROUP BY code_article, site, date_mvt
                ORDER BY code_article, site, date_mvt""";
        try (Statement st = connexion.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            CleArticle courante = null;
            while (rs.next()) {
                String code = rs.getString(1);
                String site = rs.getString(2);
                if (courante == null || !courante.code().equals(code) || !courante.site().equals(site)) {
                    courante = new CleArticle(code, site);
                }
                consommateur.accept(new FluxJournalier(courante, LocalDate.parse(rs.getString(3)),
                        rs.getDouble(4), rs.getDouble(5), rs.getDouble(6), rs.getInt(7), rs.getInt(8)));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Lecture des flux journaliers impossible", e);
        }
    }

    @Override
    public synchronized Map<CleArticle, String> magasinsDeConsommation() {
        String sql = """
                SELECT code_article, site, arg_max(magasin, sortie) FROM (
                    SELECT code_article, site, magasin, -sum(quantite) AS sortie
                    FROM fait_mouvement
                    WHERE type IN ('CONSOMMATION', 'VENTE') AND magasin IS NOT NULL
                    GROUP BY ALL)
                GROUP BY code_article, site""";
        try (Statement st = connexion.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            Map<CleArticle, String> resultat = new HashMap<>();
            while (rs.next()) {
                resultat.put(new CleArticle(rs.getString(1), rs.getString(2)), rs.getString(3));
            }
            return resultat;
        } catch (SQLException e) {
            throw new IllegalStateException("Lecture des magasins de consommation impossible", e);
        }
    }


    @Override
    public synchronized void remplacer(List<ReceptionAchat> receptions) {
        try {
            connexion.setAutoCommit(false);
            try (Statement st = connexion.createStatement()) {
                st.execute("DELETE FROM fait_reception");
            }
            try (DuckDBAppender appender = connexion.unwrap(DuckDBConnection.class)
                    .createAppender(DuckDBConnection.DEFAULT_SCHEMA, "fait_reception")) {
                for (ReceptionAchat r : receptions) {
                    appender.beginRow();
                    appender.append(r.codeArticle());
                    appender.append(r.site());
                    appender.append(r.fournisseur());
                    texteOuNull(appender, r.commande());
                    appender.append(r.dateCommande());
                    if (r.datePrevue() == null) {
                        appender.appendNull();
                    } else {
                        appender.append(r.datePrevue());
                    }
                    appender.append(r.dateReception());
                    if (r.quantite() == null) {
                        appender.appendNull();
                    } else {
                        appender.append(r.quantite().setScale(3, RoundingMode.HALF_UP));
                    }
                    appender.endRow();
                }
            }
            connexion.commit();
            version = nouvelleVersion();
        } catch (SQLException e) {
            annuler();
            throw new IllegalStateException("Chargement des réceptions impossible", e);
        } finally {
            retablirAutoCommit();
        }
    }

    @Override
    public synchronized List<ReceptionAchat> toutes() {
        String sql = """
                SELECT code_article, site, fournisseur, commande, CAST(date_commande AS VARCHAR),
                       CAST(date_prevue AS VARCHAR), CAST(date_reception AS VARCHAR), quantite
                FROM fait_reception ORDER BY code_article, site, date_reception""";
        try (Statement st = connexion.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            List<ReceptionAchat> receptions = new ArrayList<>();
            while (rs.next()) {
                receptions.add(new ReceptionAchat(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        date(rs.getString(5)), date(rs.getString(6)), date(rs.getString(7)), rs.getBigDecimal(8)));
            }
            return receptions;
        } catch (SQLException e) {
            throw new IllegalStateException("Lecture des réceptions impossible", e);
        }
    }

    @Override
    public synchronized void remplacerCommandesOuvertes(List<CommandeOuverte> commandes) {
        try {
            connexion.setAutoCommit(false);
            try (Statement st = connexion.createStatement()) {
                st.execute("DELETE FROM fait_commande_ouverte");
            }
            try (DuckDBAppender appender = connexion.unwrap(DuckDBConnection.class)
                    .createAppender(DuckDBConnection.DEFAULT_SCHEMA, "fait_commande_ouverte")) {
                for (CommandeOuverte c : commandes) {
                    appender.beginRow();
                    appender.append(c.codeArticle());
                    appender.append(c.site());
                    texteOuNull(appender, c.fournisseur());
                    texteOuNull(appender, c.commande());
                    texteOuNull(appender, c.poste());
                    appender.append(c.quantite().setScale(3, RoundingMode.HALF_UP));
                    appender.append(c.datePrevue());
                    if (c.dateCommande() == null) {
                        appender.appendNull();
                    } else {
                        appender.append(c.dateCommande());
                    }
                    appender.endRow();
                }
            }
            connexion.commit();
            version = nouvelleVersion();
        } catch (SQLException e) {
            annuler();
            throw new IllegalStateException("Chargement des commandes ouvertes impossible", e);
        } finally {
            retablirAutoCommit();
        }
    }

    @Override
    public synchronized List<CommandeOuverte> commandesOuvertes() {
        String sql = """
                SELECT code_article, site, fournisseur, commande, poste, quantite, CAST(date_prevue AS VARCHAR),
                       CAST(date_commande AS VARCHAR)
                FROM fait_commande_ouverte ORDER BY code_article, site, date_prevue, commande, poste""";
        try (Statement st = connexion.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            List<CommandeOuverte> commandes = new ArrayList<>();
            while (rs.next()) {
                commandes.add(new CommandeOuverte(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getString(5), rs.getBigDecimal(6), date(rs.getString(7)), date(rs.getString(8))));
            }
            return commandes;
        } catch (SQLException e) {
            throw new IllegalStateException("Lecture des commandes ouvertes impossible", e);
        }
    }

    @Override
    public synchronized void close() {
        try {
            connexion.close();
        } catch (SQLException e) {
            throw new IllegalStateException("Fermeture de la base DuckDB impossible", e);
        }
    }

    /**
     * Base d'un espace hébergé, sur disque et chiffrée par DuckDB (AES-256-GCM) : fichier de base, journal et
     * fichiers temporaires de débordement. La mémoire n'est qu'un cache plafonné : le volume de données n'est plus
     * limité par elle. Une fois la base attachée, le SQL ne peut plus ni lire ni écrire d'autre fichier.
     *
     * @param cle 32 octets ; une clé différente de celle de création est refusée
     */
    public static EntrepotCubeDuckDb chiffre(Path fichier, byte[] cle, Path temporaires, int memoireMaxMo) {
        if (cle.length != 32) {
            throw new IllegalArgumentException("Clé de 256 bits attendue");
        }
        return new EntrepotCubeDuckDb("jdbc:duckdb:", st -> {
            st.execute("SET memory_limit = '" + Math.max(64, memoireMaxMo) + "MB'");
            st.execute("SET temp_directory = " + litteral(temporaires.toAbsolutePath().toString()));
            st.execute("SET temp_file_encryption = true");
            st.execute("ATTACH " + litteral(fichier.toAbsolutePath().toString()) + " AS espace (ENCRYPTION_KEY "
                    + litteral(HexFormat.of().formatHex(cle)) + ")");
            st.execute("USE espace");
            st.execute("SET enable_external_access = false");
            st.execute("SET lock_configuration = true");
        });
    }

    @Override
    public String version() {
        return version;
    }

    private static String nouvelleVersion() {
        return java.util.UUID.randomUUID().toString();
    }

    private static String litteral(String texte) {
        return "'" + texte.replace("'", "''") + "'";
    }

    private static void texteOuNull(DuckDBAppender appender, String valeur) throws SQLException {
        if (valeur == null) {
            appender.appendNull();
        } else {
            appender.append(valeur);
        }
    }

    private static void decimalOuNull(DuckDBAppender appender, BigDecimal valeur, int echelle) throws SQLException {
        if (valeur == null) {
            appender.appendNull();
        } else {
            appender.append(valeur.setScale(echelle, RoundingMode.HALF_UP));
        }
    }

    private static LocalDate date(String texte) {
        return texte == null ? null : LocalDate.parse(texte);
    }

    private void annuler() {
        try {
            connexion.rollback();
        } catch (SQLException ignoree) {
            // l'erreur d'origine est remontée
        }
    }

    private void retablirAutoCommit() {
        try {
            connexion.setAutoCommit(true);
        } catch (SQLException ignoree) {
            // connexion inutilisable : l'erreur sera remontée au prochain appel
        }
    }
}
