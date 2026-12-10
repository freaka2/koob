package com.koob.api.rest;

import com.koob.domaine.modele.CelluleCsv;
import com.koob.domaine.modele.analyse.AnalyseArticle;
import com.koob.domaine.modele.analyse.AnalyseArticle.Intermediaires;
import com.koob.domaine.modele.analyse.AnalyseArticle.Simulation;
import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.analyse.ResultatAnalyse;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Analyse article par article au format CSV pour Excel (séparateur « ; », virgule décimale, valeurs non arrondies) :
 * toutes les grandeurs intermédiaires y figurent, pour refaire chaque calcul dans un tableur.
 */
final class ExportAnalyseCsv {

    private record Colonne(String titre, Function<AnalyseArticle, Object> valeur) {
    }

    private ExportAnalyseCsv() {
    }

    static String generer(ResultatAnalyse resultat) {
        ParametresAnalyse p = resultat.parametres();
        List<Colonne> colonnes = colonnes(p);
        StringBuilder csv = new StringBuilder();
        csv.append(String.join(";", colonnes.stream().map(c -> texte(c.titre)).toList())).append("\r\n");
        for (AnalyseArticle a : resultat.articles()) {
            List<String> cellules = new ArrayList<>(colonnes.size());
            for (Colonne c : colonnes) {
                cellules.add(cellule(c.valeur.apply(a)));
            }
            csv.append(String.join(";", cellules)).append("\r\n");
        }
        return csv.toString();
    }

    private static List<Colonne> colonnes(ParametresAnalyse p) {
        List<Colonne> c = new ArrayList<>();
        // Identification et segmentation
        c.add(new Colonne("Code", AnalyseArticle::code));
        c.add(new Colonne("Site", AnalyseArticle::site));
        c.add(new Colonne("Désignation", AnalyseArticle::designation));
        c.add(new Colonne("Famille", AnalyseArticle::famille));
        c.add(new Colonne("Unité", AnalyseArticle::unite));
        c.add(new Colonne("Prix unitaire (€)", AnalyseArticle::prix));
        c.add(new Colonne("Classe ABC", AnalyseArticle::classeAbc));
        c.add(new Colonne("Part cumulée du critère ABC (%)", AnalyseArticle::partValeurCumulee));
        c.add(new Colonne("Classe XYZ", AnalyseArticle::classeXyz));
        c.add(new Colonne("Segment", AnalyseArticle::segment));
        c.add(new Colonne("Politique", AnalyseArticle::politique));
        c.add(new Colonne("Méthode de lot", a -> a.methode().name()));
        c.add(new Colonne("Taux de service visé (α)", AnalyseArticle::tauxService));
        // Paramètres globaux, répétés pour que chaque ligne se recalcule seule
        c.add(new Colonne("Taux de possession annuel", a -> p.tauxPossession()));
        c.add(new Colonne("Coût de passation (€ / commande)", a -> p.coutCommande()));
        // Demande
        c.add(new Colonne("Jours ouvrés de la période", a -> i(a).joursOuvres()));
        c.add(new Colonne("Demande / jour ouvré", a -> i(a).demandeJour()));
        c.add(new Colonne("Demande annuelle (250 j ouvrés)", AnalyseArticle::consommationAnnuelle));
        c.add(new Colonne("Valeur consommée annuelle (€)", AnalyseArticle::valeurConsommationAnnuelle));
        c.add(new Colonne("Nombre de sorties", AnalyseArticle::nbSorties));
        c.add(new Colonne("Mailles de la période", a -> i(a).nbMailles()));
        c.add(new Colonne("Écart-type par maille", a -> i(a).ecartTypeMaille()));
        c.add(new Colonne("Coefficient de variation", AnalyseArticle::coefficientVariation));
        c.add(new Colonne("Intervalle moyen entre demandes (ADI)", a -> i(a).intervalleMoyenDemande()));
        c.add(new Colonne("Demande irrégulière (loi normale fragile)", a -> oui(a.demandeIrreguliere())));
        c.add(new Colonne("Écart-type / jour ouvré", a -> i(a).ecartTypeJour()));
        // Délai et stock de sécurité
        c.add(new Colonne("Délai (jours calendaires)", a -> i(a).delaiJours()));
        c.add(new Colonne("Délai par défaut", a -> oui(i(a).delaiParDefaut())));
        c.add(new Colonne("Délai (jours ouvrés)", a -> i(a).delaiOuvres()));
        c.add(new Colonne("z", a -> i(a).z()));
        c.add(new Colonne("Stock de sécurité avant arrondi", a -> i(a).securiteBrute()));
        c.add(new Colonne("Stock de sécurité sur la demande observée (demande irrégulière)",
                a -> i(a).securiteEmpirique()));
        c.add(new Colonne("Stock de sécurité cible", a -> a.cible().stockSecurite()));
        // Lot
        c.add(new Colonne("Quantité économique (Wilson)", a -> i(a).quantiteEconomique()));
        c.add(new Colonne("Lot selon la méthode, avant plancher et arrondi", a -> i(a).lotBrut()));
        c.add(new Colonne("Minimum de commande fournisseur", a -> i(a).minimumCommande()));
        c.add(new Colonne("Multiple de commande fournisseur", a -> i(a).multipleCommande()));
        c.add(new Colonne("Taille de lot cible", a -> a.cible().tailleLot()));
        c.add(new Colonne("Point de commande", AnalyseArticle::pointCommande));
        c.add(new Colonne("Stock maximum cible", AnalyseArticle::stockMaxCible));
        c.add(new Colonne("Commandes / an cible", a -> a.cible().frequenceAn()));
        // Simulation
        c.add(new Colonne("Stock moyen théorique (SS + lot / 2)", a -> s(a).stockMoyenTheorique()));
        c.add(new Colonne("Stock moyen simulé", a -> s(a).stockMoyen()));
        c.add(new Colonne("Taux de remplissage simulé (β)", a -> s(a).tauxRemplissage()));
        c.add(new Colonne("Jours de rupture simulés", a -> s(a).joursRupture()));
        c.add(new Colonne("Commandes simulées sur la période", a -> s(a).nbCommandes()));
        // Situation actuelle
        c.add(new Colonne("Taille de lot actuelle", a -> a.actuel().tailleLot()));
        c.add(new Colonne("Source lot actuel", AnalyseArticle::sourceLotActuel));
        c.add(new Colonne("Stock de sécurité actuel", a -> a.actuel().stockSecurite()));
        c.add(new Colonne("Source stock de sécurité actuel", AnalyseArticle::sourceSecuriteActuelle));
        c.add(new Colonne("Commandes / an actuelles", a -> a.actuel().frequenceAn()));
        c.add(new Colonne("Stock moyen actuel", a -> a.actuel().stockMoyen()));
        c.add(new Colonne("Stock final", AnalyseArticle::stockFinal));
        c.add(new Colonne("Stock final estimé", a -> oui(a.stockEstime())));
        // Coûts et gains
        c.add(new Colonne("Coût de possession actuel (€/an)", a -> a.actuel().coutPossession()));
        c.add(new Colonne("Coût de possession cible (€/an)", a -> a.cible().coutPossession()));
        c.add(new Colonne("Coût de passation actuel (€/an)", a -> a.actuel().coutPassation()));
        c.add(new Colonne("Coût de passation cible (€/an)", a -> a.cible().coutPassation()));
        c.add(new Colonne("Surstock (quantité)", a -> a.gains().surstockQuantite()));
        c.add(new Colonne("Surstock (€)", a -> a.gains().surstockValeur()));
        c.add(new Colonne("Gain annuel (€)", a -> a.gains().gainAnnuel()));
        c.add(new Colonne("Trésorerie libérée (€)", a -> a.gains().tresorerieLiberee()));
        c.add(new Colonne("Dormant", a -> oui(a.gains().dormant())));
        return c;
    }

    private static Intermediaires i(AnalyseArticle a) {
        return a.intermediaires();
    }

    private static Simulation s(AnalyseArticle a) {
        return a.simulation();
    }

    private static String oui(boolean b) {
        return b ? "oui" : "non";
    }

    private static String cellule(Object v) {
        if (v == null) {
            return "";
        }
        if (v instanceof Double d) {
            if (d.isNaN() || d.isInfinite()) {
                return "";
            }
            // Pas de notation scientifique ni de séparateur de milliers ; 6 décimales au plus.
            BigDecimal b = BigDecimal.valueOf(d).setScale(6, java.math.RoundingMode.HALF_UP).stripTrailingZeros();
            return b.toPlainString().replace('.', ',');
        }
        if (v instanceof Number n) {
            return n.toString();
        }
        return texte(v.toString());
    }

    private static String texte(String brut) {
        String s = CelluleCsv.neutraliser(brut);
        if (s.contains(";") || s.contains("\"") || s.contains("\n") || s.contains("\r")) {
            return '"' + s.replace("\"", "\"\"") + '"';
        }
        return s;
    }
}
