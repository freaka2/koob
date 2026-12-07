package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.CleArticle;
import com.koob.domaine.modele.analyse.AnalyseArticle;
import com.koob.domaine.modele.analyse.AnalyseArticle.Gains;
import com.koob.domaine.modele.analyse.AnalyseArticle.Parametres;
import com.koob.domaine.modele.analyse.CourbeStock;
import com.koob.domaine.modele.analyse.FluxJournalier;
import com.koob.domaine.modele.analyse.Parametrage.PolitiqueCible;
import com.koob.domaine.modele.analyse.Parametrage.Seuil;
import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.analyse.ResultatAnalyse;
import com.koob.domaine.modele.analyse.ResultatAnalyse.CelluleMatrice;
import com.koob.domaine.modele.analyse.ResultatAnalyse.PointPareto;
import com.koob.domaine.modele.analyse.ResultatAnalyse.Synthese;
import com.koob.domaine.port.entrant.AnalyserStocks;
import com.koob.domaine.modele.appro.ReceptionAchat;
import com.koob.domaine.port.sortant.DepotReceptions;
import com.koob.domaine.port.sortant.EntrepotCube;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Classe les articles en ABC/XYZ selon les seuils de l'utilisateur, calcule pour chacun
 * les paramètres de gestion cibles de son segment et les compare aux paramètres actuels.
 */
public final class ServiceAnalyse implements AnalyserStocks {

    /** Jours ouvrés par an pour annualiser consommations et fréquences. */
    static final int JOURS_OUVRES_AN = 250;
    private static final double EPSILON = 1e-9;
    private static final int MAX_POINTS_PARETO = 200;
    /** Unités continues : les autres (pièces, cartons...) sont arrondies à l'entier supérieur. */
    private static final Set<String> UNITES_CONTINUES =
            Set.of("KG", "G", "T", "TO", "L", "ML", "M", "M2", "M3", "CM", "MM", "KM", "H");

    private final EntrepotCube entrepot;
    private final DepotReceptions receptions;

    public ServiceAnalyse(EntrepotCube entrepot) {
        this(entrepot, DepotReceptions.VIDE);
    }

    public ServiceAnalyse(EntrepotCube entrepot, DepotReceptions receptions) {
        this.entrepot = entrepot;
        this.receptions = receptions;
    }

    @Override
    public ParametresAnalyse parametresParDefaut() {
        return ParametresAnalyse.parDefaut();
    }

    @Override
    public ResultatAnalyse analyser(ParametresAnalyse parametres) {
        return calculer(parametres).resultat;
    }

    @Override
    public CourbeStock courbe(CleArticle cle, ParametresAnalyse parametres) {
        Calcul calcul = calculer(parametres);
        HistoriqueArticle h = calcul.historiques.stream()
                .filter(x -> x.article.cle().equals(cle))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Article inconnu : " + cle.code() + " (site " + cle.site() + ")"));
        AnalyseArticle a = calcul.analyses.get(h);
        // Délai retenu par l'analyse (observé sur les réceptions, sinon ERP), ramené en jours calendaires
        long delai = Math.round(a.delaiOuvres() * 7 / 5);
        double lot = a.cible().tailleLot() == null ? 0 : a.cible().tailleLot();

        // Simulation de la politique cible sur la consommation réelle : commande d'un lot dès que
        // la position (stock + commandes en cours) atteint le point de commande, livraison après le délai.
        List<CourbeStock.Point> points = new ArrayList<>();
        List<double[]> enCours = new ArrayList<>();
        double stock = a.stockMaxCible();
        int ruptures = 0;
        for (LocalDate d = calcul.du; !d.isAfter(calcul.au); d = d.plusDays(1)) {
            long jour = d.toEpochDay();
            double arrive = 0;
            for (var it = enCours.iterator(); it.hasNext(); ) {
                double[] commande = it.next();
                if (commande[0] <= jour) {
                    arrive += commande[1];
                    it.remove();
                }
            }
            stock += arrive - h.consoParJour.getOrDefault(d, 0.0);
            if (stock < -EPSILON) {
                ruptures++;
                stock = 0;
            }
            double position = stock + enCours.stream().mapToDouble(c -> c[1]).sum();
            while (lot > 0 && position <= a.pointCommande()) {
                enCours.add(new double[]{jour + delai, lot});
                position += lot;
            }
            points.add(new CourbeStock.Point(d, Math.max(0, h.niveau(d)), stock));
        }
        return new CourbeStock(cle.code(), cle.site(), points, a.cible().stockSecurite(), a.pointCommande(),
                a.stockMaxCible(), ruptures);
    }

    /** État intermédiaire partagé par l'analyse et la courbe d'un article. */
    private record Calcul(LocalDate du, LocalDate au, List<HistoriqueArticle> historiques,
                          Map<HistoriqueArticle, AnalyseArticle> analyses, ResultatAnalyse resultat) {
    }

    private Calcul calculer(ParametresAnalyse p) {
        List<Article> articles = entrepot.articles();
        if (articles.isEmpty()) {
            throw new IllegalArgumentException("Aucune donnée : importez une extraction avant de lancer l'analyse");
        }
        Map<CleArticle, List<FluxJournalier>> flux = new HashMap<>();
        LocalDate[] bornes = new LocalDate[2];
        entrepot.parcourirFluxJournaliers(f -> {
            flux.computeIfAbsent(f.article(), c -> new ArrayList<>()).add(f);
            if (bornes[0] == null || f.date().isBefore(bornes[0])) {
                bornes[0] = f.date();
            }
            if (bornes[1] == null || f.date().isAfter(bornes[1])) {
                bornes[1] = f.date();
            }
        });
        if (bornes[0] == null) {
            throw new IllegalArgumentException("Aucun mouvement : importez une extraction avant de lancer l'analyse");
        }
        LocalDate du = p.du() != null ? p.du() : bornes[0];
        LocalDate au = p.au() != null ? p.au() : bornes[1];
        int joursOuvres = joursOuvres(du, au);
        if (joursOuvres == 0) {
            throw new IllegalArgumentException("La période analysée ne contient aucun jour ouvré");
        }

        List<HistoriqueArticle> historiques = articles.stream()
                .map(a -> new HistoriqueArticle(a, flux.getOrDefault(a.cle(), List.of()), du, au, p.maille()))
                .toList();

        // Classement ABC : tri décroissant sur le critère, classe selon la part cumulée article inclus
        // (A tant qu'elle reste ≤ 80 %...). Le premier article est toujours dans la première classe.
        Map<HistoriqueArticle, Double> critere = new IdentityHashMap<>();
        historiques.forEach(h -> critere.put(h, switch (p.critere()) {
            case VALEUR -> h.consoTotale * h.prix;
            case QUANTITE -> h.consoTotale;
            case NB_SORTIES -> (double) h.nbSorties;
        }));
        List<HistoriqueArticle> tries = new ArrayList<>(historiques);
        tries.sort(Comparator.comparing((HistoriqueArticle h) -> critere.get(h)).reversed()
                .thenComparing(h -> h.article.code()).thenComparing(h -> h.article.site()));
        double total = critere.values().stream().mapToDouble(Double::doubleValue).sum();
        Map<HistoriqueArticle, String> abc = new IdentityHashMap<>();
        Map<HistoriqueArticle, Double> partCumulee = new IdentityHashMap<>();
        List<PointPareto> pareto = new ArrayList<>();
        pareto.add(new PointPareto(0, 0));
        double cumul = 0;
        int pas = Math.max(1, tries.size() / MAX_POINTS_PARETO);
        for (int i = 0; i < tries.size(); i++) {
            HistoriqueArticle h = tries.get(i);
            double valeur = critere.get(h);
            cumul += valeur;
            double partApres = total > 0 ? cumul / total * 100 : 100;
            String classe = valeur <= EPSILON ? p.classesAbc().getLast().classe()
                    : i == 0 ? p.classesAbc().getFirst().classe()
                    : classeAbc(partApres, p.classesAbc());
            abc.put(h, classe);
            partCumulee.put(h, partApres);
            if ((i + 1) % pas == 0 || i == tries.size() - 1) {
                pareto.add(new PointPareto((i + 1) * 100.0 / tries.size(), partApres));
            }
        }

        Map<CleArticle, String> magasins = entrepot.magasinsDeConsommation();
        List<ReceptionAchat> achats = receptions.toutes();
        Map<CleArticle, DelaisObserves.Stats> delais = DelaisObserves.parArticle(achats);
        Map<HistoriqueArticle, AnalyseArticle> analyses = new IdentityHashMap<>();
        for (HistoriqueArticle h : historiques) {
            String xyz = classeXyz(h.coefficientVariation(), p.classesXyz());
            analyses.put(h, analyserArticle(h, abc.get(h), xyz, partCumulee.get(h), p, joursOuvres,
                    magasins.get(h.article.cle()), delais.get(h.article.cle())));
        }

        List<AnalyseArticle> liste = new ArrayList<>(analyses.values());
        liste.sort(Comparator.comparingDouble((AnalyseArticle a) -> a.gains().surstockValeur()).reversed()
                .thenComparing(Comparator.comparingDouble((AnalyseArticle a) -> a.gains().gainAnnuel()).reversed())
                .thenComparing(AnalyseArticle::code).thenComparing(AnalyseArticle::site));
        Map<CleArticle, Integer> delaisErp = new HashMap<>();
        articles.forEach(a -> {
            if (a.delaiJours() != null) {
                delaisErp.put(a.cle(), a.delaiJours());
            }
        });
        ResultatAnalyse resultat = new ResultatAnalyse(p, synthese(liste, du, au, joursOuvres),
                matrice(liste, p), pareto, liste, DelaisObserves.parFournisseur(achats, delais, delaisErp, liste));
        return new Calcul(du, au, historiques, analyses, resultat);
    }

    private static String classeAbc(double partCumulee, List<Seuil> classes) {
        for (Seuil s : classes) {
            if (s.borne() == null || partCumulee <= s.borne() + EPSILON) {
                return s.classe();
            }
        }
        return classes.getLast().classe();
    }

    private static String classeXyz(Double cv, List<Seuil> classes) {
        if (cv == null) {
            return classes.getLast().classe();
        }
        for (Seuil s : classes) {
            if (s.borne() == null || cv <= s.borne() + EPSILON) {
                return s.classe();
            }
        }
        return classes.getLast().classe();
    }

    private AnalyseArticle analyserArticle(HistoriqueArticle h, String abc, String xyz, double partCumulee,
                                           ParametresAnalyse p, int joursOuvres, String magasin,
                                           DelaisObserves.Stats delaisObserves) {
        Article article = h.article;
        double prix = h.prix;
        double tauxPossession = p.tauxPossession();
        double coutCommande = p.coutCommande();
        boolean sansConso = h.sansConsommation();
        double demandeJour = h.consoTotale / joursOuvres;
        double demandeAn = demandeJour * JOURS_OUVRES_AN;
        String segment = abc + xyz;
        PolitiqueCible politique = p.politique(segment);
        // Délai : celui observé sur les réceptions s'il y en a assez (et que l'option est active), sinon celui de l'ERP
        boolean delaiObserve = delaisObserves != null && delaisObserves.n() >= DelaisObserves.MIN_LIVRAISONS
                && p.aleaFournisseur();
        double delai = delaiObserve ? delaisObserves.moyenne()
                : article.delaiJours() != null ? article.delaiJours() : p.delaiDefautJours();
        double delaiOuvres = delai * 5.0 / 7.0;
        double sigmaDelaiOuvres = delaiObserve ? delaisObserves.ecartType() * 5.0 / 7.0 : 0;
        boolean entier = article.unite() == null || !UNITES_CONTINUES.contains(article.unite().toUpperCase(Locale.ROOT));
        Double tauxArticle = p.tauxServiceArticle(article.code(), article.site());
        double tauxService = tauxArticle != null ? tauxArticle : politique.tauxService();

        // ---- Cible ----
        double securite = 0;
        double lot = 0;
        double sigmaDelai = 0;
        double securiteAlea = 0;
        if (!sansConso) {
            double sigmaJour = h.nbMailles > 1 ? h.ecartTypeMaille / Math.sqrt((double) joursOuvres / h.nbMailles) : 0;
            // Demande et délai aléatoires et indépendants : σ² = L × σ_demande² + demande² × σ_délai²
            double sigmaDemandeSeule = sigmaJour * Math.sqrt(delaiOuvres);
            sigmaDelai = Math.sqrt(sigmaDemandeSeule * sigmaDemandeSeule
                    + Math.pow(demandeJour * sigmaDelaiOuvres, 2));
            double z = LoiNormale.quantile(tauxService);
            securite = z * sigmaDelai;
            securiteAlea = z * (sigmaDelai - sigmaDemandeSeule);
            Double quantiteEconomique = prix > EPSILON && coutCommande > 0
                    ? Math.sqrt(2 * demandeAn * coutCommande / (tauxPossession * prix))
                    : null;
            lot = switch (politique.methode()) {
                case EOQ -> quantiteEconomique != null ? quantiteEconomique : demandeJour * 20;
                case COUVERTURE -> demandeJour * politique.couvertureJours();
                case LOT_POUR_LOT -> h.consoTotale / Math.max(1, h.nbJoursAvecConso);
            };
            if (p.plancherEconomique() && quantiteEconomique != null) {
                lot = Math.max(lot, quantiteEconomique);
            }
            lot = Math.max(lot, demandeJour);
            if (entier) {
                securite = Math.max(0.0, Math.ceil(securite - EPSILON)); // jamais « -0 »
                lot = Math.ceil(lot - EPSILON);
            }
        }
        // Taux de remplissage β = 1 − σ_L × G(SS / σ_L) / Q, avec le stock de sécurité réellement retenu (arrondi)
        Double tauxRemplissage = sansConso ? null
                : sigmaDelai <= EPSILON ? 1.0
                : Math.clamp(1 - sigmaDelai * LoiNormale.perte(securite / sigmaDelai) / lot, 0.0, 1.0);
        double stockMoyenCible = securite + lot / 2;
        double stockMaxCible = securite + lot;
        double pointCommande = sansConso ? 0 : demandeJour * delaiOuvres + securite;
        double frequenceCible = lot > 0 ? demandeAn / lot : 0;
        Parametres cible = new Parametres(sansConso ? null : lot, frequenceCible, securite, stockMoyenCible,
                couverture(stockMoyenCible, demandeJour), stockMoyenCible * prix * tauxPossession,
                frequenceCible * coutCommande);

        // ---- Actuel ----
        double frequenceActuelle = h.nbReceptions * (double) JOURS_OUVRES_AN / joursOuvres;
        Double lotActuel = null;
        String sourceLot = null;
        if (article.tailleLot() != null) {
            lotActuel = article.tailleLot().doubleValue();
            sourceLot = "ERP";
        } else if (h.nbReceptions > 0) {
            lotActuel = h.qteRecue / h.nbReceptions;
            sourceLot = "observé";
        }
        Double securiteActuelle = null;
        String sourceSecurite = null;
        if (article.stockSecurite() != null) {
            securiteActuelle = article.stockSecurite().doubleValue();
            sourceSecurite = "ERP";
        } else if (h.stockAvantReception != null) {
            securiteActuelle = h.stockAvantReception;
            sourceSecurite = "observé";
        }
        Parametres actuel = new Parametres(lotActuel, frequenceActuelle, securiteActuelle, h.stockMoyen,
                couverture(h.stockMoyen, demandeJour), h.stockMoyen * prix * tauxPossession,
                frequenceActuelle * coutCommande);

        // ---- Gains ----
        double economiePossession = actuel.coutPossession() - cible.coutPossession();
        double economiePassation = actuel.coutPassation() - cible.coutPassation();
        double surstock = Math.max(0, h.stockFinal - stockMaxCible);
        double surstockValeur = surstock * prix;
        Gains gains = new Gains(surstock, surstockValeur, surstockValeur * tauxPossession, economiePossession,
                economiePassation, economiePossession + economiePassation,
                Math.max(0, h.stockMoyen - stockMoyenCible) * prix, sansConso && h.stockFinal > EPSILON);

        AnalyseArticle.Approvisionnement appro = delaisObserves == null ? null
                : new AnalyseArticle.Approvisionnement(delaisObserves.fournisseur(), delaisObserves.n(),
                        article.delaiJours(), delaisObserves.moyenne(), delaisObserves.ecartType(),
                        delaisObserves.tauxALHeure(), delaisObserves.retardMoyen(), delaiObserve,
                        Math.max(0, securiteAlea));

        return new AnalyseArticle(article.code(), article.site(), article.designation(), article.famille(),
                article.unite(), prix, abc, xyz, segment, partCumulee, demandeAn, demandeAn * prix,
                h.coefficientVariation(), h.nbSorties, sansConso, h.stockFinal, h.stockEstime, magasin,
                actuel, sourceLot, sourceSecurite, cible,
                sansConso ? "Sans consommation : écouler, retourner ou déprécier" : politique.libelle(),
                politique.methode(), tauxService, tauxArticle != null, tauxRemplissage, sigmaDelai, delaiOuvres,
                h.tauxServiceObserve(), h.disponibiliteObservee(), h.cyclesEnRupture,
                politique.emplacement(), pointCommande, stockMaxCible,
                gains, appro);
    }

    private static Double couverture(double stock, double demandeJour) {
        return demandeJour > EPSILON ? stock / demandeJour : null;
    }

    private static Synthese synthese(List<AnalyseArticle> articles, LocalDate du, LocalDate au, int joursOuvres) {
        double stockActuel = 0, moyenActuel = 0, moyenCible = 0, surstock = 0, ecoSurstock = 0, dormant = 0;
        double ecoPossession = 0, ecoPassation = 0, tresorerie = 0, coutActuel = 0, coutCible = 0;

        int aModifier = 0, enSurstock = 0, dormants = 0, personnalises = 0;
        boolean estimes = false;
        for (AnalyseArticle a : articles) {
            Gains g = a.gains();
            stockActuel += a.stockFinal() * a.prix();
            moyenActuel += a.actuel().stockMoyen() * a.prix();
            moyenCible += a.cible().stockMoyen() * a.prix();
            surstock += g.surstockValeur();
            ecoSurstock += g.economieSurstockAn();
            ecoPossession += g.economiePossession();
            ecoPassation += g.economiePassation();
            tresorerie += g.tresorerieLiberee();
            coutActuel += a.actuel().coutTotal();
            coutCible += a.cible().coutTotal();
            if (g.aModifier()) {
                aModifier++;
            }
            if (g.surstockValeur() >= Gains.SURSTOCK_SIGNIFICATIF) {
                enSurstock++;
            }
            if (g.dormant()) {
                dormants++;
                dormant += a.stockFinal() * a.prix();
            }
            estimes |= a.stockEstime();
            if (a.tauxServicePersonnalise()) {
                personnalises++;
            }
        }
        Double tauxGlobal = moyennePonderee(articles, AnalyseArticle::tauxService);
        Double remplissageGlobal = moyennePonderee(articles, AnalyseArticle::tauxRemplissage);
        return new Synthese(du, au, joursOuvres, articles.size(), aModifier, stockActuel, moyenActuel, moyenCible,
                surstock, ecoSurstock, enSurstock, dormant, dormants, ecoPossession, ecoPassation,
                ecoPossession + ecoPassation, tresorerie, coutActuel, coutCible, estimes,
                tauxGlobal == null ? 0 : tauxGlobal, remplissageGlobal == null ? 0 : remplissageGlobal, personnalises,
                moyennePonderee(articles, AnalyseArticle::tauxServiceObserve),
                moyennePonderee(articles, AnalyseArticle::disponibiliteObservee));
    }

    /**
     * Moyenne d'un taux sur les articles consommés qui en ont un, pondérée par la valeur consommée ;
     * à défaut de prix, moyenne simple. Nulle si aucun article n'a de valeur.
     */
    static Double moyennePonderee(List<AnalyseArticle> articles, Function<AnalyseArticle, Double> taux) {
        double sommePonderee = 0, poids = 0, sommeSimple = 0;
        int n = 0;
        for (AnalyseArticle a : articles) {
            Double t = a.sansConsommation() ? null : taux.apply(a);
            if (t == null) {
                continue;
            }
            sommePonderee += t * a.valeurConsommationAnnuelle();
            poids += a.valeurConsommationAnnuelle();
            sommeSimple += t;
            n++;
        }
        if (poids > EPSILON) {
            return sommePonderee / poids;
        }
        return n > 0 ? Double.valueOf(sommeSimple / n) : null;
    }

    private static List<CelluleMatrice> matrice(List<AnalyseArticle> articles, ParametresAnalyse p) {
        double totalConso = articles.stream().mapToDouble(AnalyseArticle::valeurConsommationAnnuelle).sum();
        List<CelluleMatrice> cellules = new ArrayList<>();
        for (Seuil abc : p.classesAbc()) {
            for (Seuil xyz : p.classesXyz()) {
                List<AnalyseArticle> dedans = articles.stream()
                        .filter(a -> a.classeAbc().equals(abc.classe()) && a.classeXyz().equals(xyz.classe()))
                        .toList();
                double conso = dedans.stream().mapToDouble(AnalyseArticle::valeurConsommationAnnuelle).sum();
                cellules.add(new CelluleMatrice(abc.classe(), xyz.classe(),
                        p.politique(abc.classe() + xyz.classe()).libelle(), dedans.size(),
                        totalConso > 0 ? conso / totalConso * 100 : 0,
                        dedans.stream().mapToDouble(a -> a.stockFinal() * a.prix()).sum(),
                        dedans.stream().mapToDouble(a -> a.gains().surstockValeur()).sum(),
                        dedans.stream().mapToDouble(a -> a.gains().gainAnnuel()).sum()));
            }
        }
        return cellules;
    }

    static int joursOuvres(LocalDate du, LocalDate au) {
        int n = 0;
        for (LocalDate d = du; !d.isAfter(au); d = d.plusDays(1)) {
            if (d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY) {
                n++;
            }
        }
        return n;
    }
}
