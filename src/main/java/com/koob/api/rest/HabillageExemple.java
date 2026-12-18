package com.koob.api.rest;

import com.koob.domaine.modele.exemple.SecteurExemple;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.UnaryOperator;

/**
 * Donne à l'exemple SAP le vocabulaire d'un secteur : désignations, familles, fournisseurs, postes de travail et, pour
 * le négoce, des ventes à la place des consommations de production. Les quantités, les dates et les prix ne changent
 * pas : le diagnostic, les ruptures et le surstock de la démonstration restent ceux de l'exemple de base, qui sont
 * connus et testés. Les familles de base sont homogènes en unité (KG ou PC) : chaque famille de secteur garde la sienne.
 */
final class HabillageExemple {

    /** Famille d'un secteur : son code, et une désignation par article de la famille de base, dans l'ordre des codes. */
    record Famille(String code, List<String> designations) {
    }

    /** Poste de travail renommé. */
    record Poste(String code, String libelle) {
    }

    /** Vocabulaire d'un secteur, indexé par les codes de l'exemple de base. */
    record Vocabulaire(Map<String, Famille> familles, Map<String, String> fournisseurs, Map<String, Poste> postes,
                       Map<String, String> typesMouvement) {
    }

    static final String ARTICLES = "articles.csv";
    static final String MOUVEMENTS = "mouvements-mb51.csv";
    static final String RECEPTIONS = "receptions-achats.csv";
    static final String COMMANDES = "commandes-ouvertes.csv";
    static final String POSTES = "postes.csv";
    static final String AFFECTATIONS = "affectations.csv";

    private static final Map<SecteurExemple, Vocabulaire> VOCABULAIRES = new EnumMap<>(SecteurExemple.class);

    static {
        VOCABULAIRES.put(SecteurExemple.AGROALIMENTAIRE, new Vocabulaire(Map.of(
                "MP-PLAST", new Famille("INGR-SEC", combiner(List.of("Farine de blé T55", "Sucre semoule",
                        "Sel fin de Guérande", "Amidon de maïs", "Lait écrémé en poudre", "Chapelure", "Riz long grain",
                        "Lentilles vertes", "Semoule de blé dur", "Mélange d'épices curry"),
                        List.of("sac 25 kg", "big bag", "bio, sac 25 kg"))),
                "MP-ACIER", new Famille("FRAIS", combiner(List.of("Filet de poulet", "Bœuf haché 15 %",
                        "Lardons fumés", "Crème fraîche 35 %", "Beurre doux", "Carottes en rondelles",
                        "Haricots verts extra-fins", "Oignons émincés"),
                        List.of("origine France", "origine Union européenne", "bio"))),
                "COMPO-ELEC", new Famille("EMB-PRIMAIRE", combiner(List.of("Barquette PP", "Bocal verre",
                        "Boîte métal", "Pot carton", "Sachet doypack", "Opercule thermoscellable", "Couvercle twist-off",
                        "Étiquette produit", "Bouteille PET", "Plateau compartimenté"),
                        List.of("petit format", "format familial", "format restauration"))),
                "SOUS-ENS", new Famille("PLATS", combiner(List.of("Sauce bolognaise", "Blanquette de veau",
                        "Ratatouille", "Hachis parmentier", "Lasagnes", "Gratin dauphinois", "Poulet basquaise",
                        "Chili con carne", "Couscous", "Bœuf bourguignon", "Tajine de légumes"),
                        List.of("barquette 300 g", "plateau 2 kg"))),
                "VISSERIE", new Famille("HYGIENE", combiner(List.of("Gants nitrile bleus T8", "Gants nitrile bleus T9",
                        "Charlotte non tissée", "Tablier jetable PE", "Manchettes jetables", "Sur-chaussures",
                        "Masque hygiène 3 plis", "Essuie-mains en rouleau"),
                        List.of("carton de 100", "carton de 500", "carton de 1000"))),
                "EMBALLAGE", new Famille("EMB-EXPED", combiner(List.of("Carton américain", "Caisse plastique",
                        "Film étirable", "Coiffe palette", "Intercalaire carton", "Étiquette palette", "Feuillard PP",
                        "Cornière carton", "Caisse isotherme", "Plaque eutectique", "Housse palette"),
                        List.of("standard", "grand modèle")))),
                Map.of("300100", "Emballages du Val de Loire", "300200", "Hygiène Pro Service",
                        "300300", "Volailles et Viandes du Maine", "300400", "Minoterie et Épicerie Centrale",
                        "300500", "Cuisine Centrale Partenaire", "300600", "Verrerie et Métal Emballage"),
                postes("PREP", "Préparation des ingrédients", "CUIS", "Cuisson", "COND1", "Conditionnement ligne 1",
                        "COND2", "Conditionnement ligne 2", "EXP", "Palettisation et expédition",
                        "COND-2000", "Conditionnement site 2000"),
                Map.of()));
        VOCABULAIRES.put(SecteurExemple.NEGOCE, new Vocabulaire(Map.of(
                "MP-PLAST", new Famille("CABLES", combiner(List.of("Câble R2V 3G1,5", "Câble R2V 3G2,5",
                        "Câble U1000 5G6", "Fil H07V-U 2,5 mm²", "Fil H07V-K 1,5 mm²", "Câble aluminium 4x35",
                        "Tube cuivre recuit Ø14", "Tube cuivre recuit Ø16", "Tube cuivre écroui Ø22",
                        "Fil de soudure étain"),
                        List.of("en touret", "en couronne", "en chute"))),
                "MP-ACIER", new Famille("METAUX", combiner(List.of("Rail DIN acier", "Chemin de câbles galvanisé",
                        "Profilé rail de montage", "Tige filetée M8", "Tige filetée M10", "Fer plat",
                        "Cornière acier", "Tube acier noir"),
                        List.of("longueur 2 m", "longueur 3 m", "au poids"))),
                "COMPO-ELEC", new Famille("APPAREILLAGE", combiner(List.of("Disjoncteur 1P+N 16 A",
                        "Disjoncteur 1P+N 20 A", "Interrupteur différentiel 40 A 30 mA", "Contacteur jour-nuit 20 A",
                        "Prise 2P+T", "Interrupteur va-et-vient", "Détecteur de mouvement", "Télérupteur 16 A",
                        "Bornier de répartition", "Tableau électrique 2 rangées"),
                        List.of("marque A", "marque B", "premier prix"))),
                "SOUS-ENS", new Famille("CHAUFFAGE", combiner(List.of("Radiateur électrique 1000 W",
                        "Radiateur électrique 1500 W", "Chauffe-eau 200 L", "Chauffe-eau 300 L",
                        "Pompe à chaleur air-eau 8 kW", "Sèche-serviettes 750 W", "Climatiseur mural 3,5 kW",
                        "Thermostat connecté", "VMC simple flux", "VMC double flux", "Ballon thermodynamique 270 L"),
                        List.of("gamme confort", "gamme pro"))),
                "VISSERIE", new Famille("PETIT-MATERIEL", combiner(List.of("Boîte de dérivation", "Collier de serrage",
                        "Cheville à expansion", "Vis à bois", "Borne de connexion 3 entrées", "Embout de câblage",
                        "Barrette de connexion 12 plots", "Gaine thermorétractable"),
                        List.of("sachet de 10", "boîte de 100", "boîte de 500"))),
                "EMBALLAGE", new Famille("EMB-EXPED", combiner(List.of("Carton d'expédition", "Film étirable",
                        "Ruban adhésif", "Étiquette transport", "Palette Europe", "Sac kraft", "Calage papier",
                        "Enveloppe à bulles", "Coiffe palette", "Feuillard PP", "Intercalaire carton"),
                        List.of("petit modèle", "grand modèle")))),
                Map.of("300100", "Emballages Pro Distribution", "300200", "Visserie et Fixations Lyonnaises",
                        "300300", "Profilés et Supports Métalliques", "300400", "Câblerie du Nord",
                        "300500", "Thermique Confort Industrie", "300600", "Appareillage Électrique Import"),
                postes("RECEP", "Réception et contrôle", "STOCK", "Mise en stock", "PREP1", "Préparation zone 1",
                        "PREP2", "Préparation zone 2", "EXP", "Emballage et expédition",
                        "AGENCE-2000", "Comptoir agence 2000"),
                // Un négociant ne fabrique pas : ce qui sort du stock part chez ses clients.
                Map.of("261", "601", "262", "602")));
        VOCABULAIRES.put(SecteurExemple.BTP, new Vocabulaire(Map.of(
                "MP-PLAST", new Famille("LIANTS", combiner(List.of("Ciment CEM II 32,5", "Ciment CEM I 52,5",
                        "Chaux hydraulique NHL 3,5", "Mortier colle C2", "Enduit de façade", "Plâtre de construction",
                        "Ragréage autolissant", "Joint carrelage", "Colle à plaques de plâtre", "Béton sec prêt à gâcher"),
                        List.of("sac 25 kg", "sac 35 kg", "big bag"))),
                "MP-ACIER", new Famille("ACIERS", combiner(List.of("Treillis soudé ST25", "Fer à béton HA8",
                        "Fer à béton HA10", "Fer à béton HA12", "Chaînage filant", "Poutrelle IPN 120",
                        "Fil à ligaturer", "Cornière galvanisée"),
                        List.of("lot de 1 t", "lot de 500 kg", "au détail"))),
                "COMPO-ELEC", new Famille("SECOND-OEUVRE", combiner(List.of("Plaque de plâtre BA13",
                        "Rail R48", "Montant M48", "Bande à joint", "Laine de verre 100 mm", "Laine de roche 120 mm",
                        "Panneau OSB 18 mm", "Porte isoplane 83 cm", "Fenêtre PVC 120x135", "Bloc-porte coupe-feu"),
                        List.of("standard", "hydrofuge", "acoustique"))),
                "SOUS-ENS", new Famille("PREFA", combiner(List.of("Prédalle béton", "Escalier béton préfabriqué",
                        "Linteau précontraint", "Poutre treillis", "Bloc béton 20x20x50", "Bloc béton 15x20x50",
                        "Hourdis béton", "Regard béton 50x50", "Bordure de trottoir T2", "Caniveau CS1", "Planelle"),
                        List.of("standard", "grande longueur"))),
                "VISSERIE", new Famille("FIXATIONS", combiner(List.of("Cheville chimique", "Goujon d'ancrage M10",
                        "Vis plaque de plâtre 3,5x25", "Vis à bois 5x60", "Clou cranté", "Agrafe de couvreur",
                        "Tire-fond 8x100", "Cheville à frapper"),
                        List.of("boîte de 100", "boîte de 200", "seau de 1000"))),
                "EMBALLAGE", new Famille("EPI-CHANTIER", combiner(List.of("Casque de chantier",
                        "Gants de manutention", "Chaussures de sécurité", "Gilet haute visibilité",
                        "Lunettes de protection", "Bouchons d'oreilles", "Harnais antichute", "Bâche de protection",
                        "Ruban de signalisation", "Barrière de chantier", "Filet de sécurité"),
                        List.of("à l'unité", "lot de 10")))),
                Map.of("300100", "Protection Chantier Équipement", "300200", "Fixations Duval",
                        "300300", "Aciers pour Béton Rhône", "300400", "Matériaux et Liants du Sud-Est",
                        "300500", "Préfa Béton Savoie", "300600", "Plâtres et Isolants Distribution"),
                postes("FACON", "Débit et façonnage des aciers", "BETON", "Centrale à béton",
                        "CHANT1", "Chantier Les Tilleuls", "CHANT2", "Chantier Gare Sud",
                        "DEPOT", "Dépôt et logistique chantiers", "AGENCE-2000", "Agence site 2000"),
                Map.of()));
    }

    private final Vocabulaire vocabulaire;
    /** Article (sans zéros de tête) → désignation du secteur. */
    private final Map<String, String> designations = new HashMap<>();

    /**
     * @param articlesDeBase contenu du fichier articles de l'exemple de base, d'où viennent les familles
     */
    private HabillageExemple(Vocabulaire vocabulaire, String articlesDeBase) {
        this.vocabulaire = vocabulaire;
        Map<String, TreeSet<String>> parFamille = new LinkedHashMap<>();
        for (String[] c : lignes(articlesDeBase)) {
            parFamille.computeIfAbsent(c[4], f -> new TreeSet<>()).add(article(c[0]));
        }
        parFamille.forEach((famille, articles) -> {
            Famille f = famille(famille);
            if (articles.size() > f.designations().size()) {
                throw new IllegalStateException("Pas assez de désignations pour la famille " + famille);
            }
            int i = 0;
            for (String a : articles) {
                designations.put(a, f.designations().get(i++));
            }
        });
    }

    /** Pas d'habillage pour la mécanique : c'est l'exemple de base. */
    static HabillageExemple pour(SecteurExemple secteur, String articlesDeBase) {
        Vocabulaire v = VOCABULAIRES.get(secteur);
        return v == null ? null : new HabillageExemple(v, articlesDeBase);
    }

    static Charset encodage(String fichier) {
        return MOUVEMENTS.equals(fichier) ? StandardCharsets.ISO_8859_1 : StandardCharsets.UTF_8;
    }

    /** Le fichier de l'exemple de base, habillé ; l'en-tête et le séparateur ne changent pas. */
    InputStream habiller(String fichier, InputStream source) throws IOException {
        Charset cs = encodage(fichier);
        String texte = new String(source.readAllBytes(), cs);
        UnaryOperator<String[]> f = switch (fichier) {
            case ARTICLES -> c -> {
                c[1] = designations.getOrDefault(article(c[0]), c[1]);
                c[4] = famille(c[4]).code();
                return c;
            };
            case MOUVEMENTS -> c -> {
                c[3] = vocabulaire.typesMouvement().getOrDefault(c[3], c[3]);
                return c;
            };
            case RECEPTIONS, COMMANDES -> c -> {
                c[3] = vocabulaire.fournisseurs().getOrDefault(c[2], c[3]);
                return c;
            };
            case POSTES -> c -> {
                Poste p = vocabulaire.postes().get(c[0]);
                if (p != null) {
                    c[0] = p.code();
                    c[1] = p.libelle();
                }
                return c;
            };
            case AFFECTATIONS -> c -> {
                Poste p = vocabulaire.postes().get(c[3]);
                if (p != null) {
                    c[3] = p.code();
                }
                return c;
            };
            default -> throw new IllegalArgumentException("Fichier d'exemple inconnu : " + fichier);
        };
        StringBuilder sortie = new StringBuilder(texte.length() + 1024);
        String[] lignes = texte.split("\n", -1);
        for (int i = 0; i < lignes.length; i++) {
            String ligne = lignes[i];
            if (i > 0 && !ligne.isEmpty()) {
                boolean cr = ligne.endsWith("\r");
                String[] c = (cr ? ligne.substring(0, ligne.length() - 1) : ligne).split(";", -1);
                ligne = String.join(";", f.apply(c)) + (cr ? "\r" : "");
            }
            sortie.append(ligne);
            if (i < lignes.length - 1) {
                sortie.append('\n');
            }
        }
        return new ByteArrayInputStream(sortie.toString().getBytes(cs));
    }

    private Famille famille(String code) {
        Famille f = vocabulaire.familles().get(code);
        if (f == null) {
            throw new IllegalStateException("Famille de l'exemple sans habillage : " + code);
        }
        return f;
    }

    /** Lignes de données (sans l'en-tête), découpées. */
    private static List<String[]> lignes(String texte) {
        List<String[]> lignes = new ArrayList<>();
        String[] brutes = texte.split("\r?\n");
        for (int i = 1; i < brutes.length; i++) {
            if (!brutes[i].isBlank()) {
                lignes.add(brutes[i].split(";", -1));
            }
        }
        return lignes;
    }

    /** Code article sans zéros de tête : les mouvements SAP le complètent à 18 chiffres. */
    static String article(String code) {
        String s = code.strip();
        int i = 0;
        while (i < s.length() - 1 && s.charAt(i) == '0') {
            i++;
        }
        return s.substring(i);
    }

    /** Toutes les combinaisons « base, variante », base par base. */
    static List<String> combiner(List<String> bases, List<String> variantes) {
        List<String> r = new ArrayList<>();
        for (String v : variantes) {
            for (String b : bases) {
                r.add(b + ", " + v);
            }
        }
        return List.copyOf(r);
    }

    private static Map<String, Poste> postes(String... codesEtLibelles) {
        String[] base = {"DEC", "INJ", "ASM1", "ASM2", "EMB", "MONT-2000"};
        Map<String, Poste> m = new LinkedHashMap<>();
        for (int i = 0; i < base.length; i++) {
            m.put(base[i], new Poste(codesEtLibelles[2 * i], codesEtLibelles[2 * i + 1]));
        }
        return m;
    }
}
