package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.CleArticle;
import com.koob.domaine.modele.analyse.AnalyseArticle;
import com.koob.domaine.modele.analyse.AnalyseArticle.Gains;
import com.koob.domaine.modele.analyse.AnalyseArticle.Intermediaires;
import com.koob.domaine.modele.analyse.AnalyseArticle.Simulation;
import com.koob.domaine.modele.analyse.AnalyseArticle.Parametres;
import com.koob.domaine.modele.analyse.CourbeStock;
import com.koob.domaine.modele.analyse.FluxJournalier;
import com.koob.domaine.modele.analyse.Parametrage.CritereXyz;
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

import java.lang.ref.SoftReference;
import java.util.ArrayDeque;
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
    /** Fenêtres de délai observées au minimum pour calculer un stock de sécurité empirique. */
    static final int MIN_FENETRES_EMPIRIQUES = 30;
    private static final double EPSILON = 1e-9;
    private static final int MAX_POINTS_PARETO = 200;
    /** Unités continues : les autres (pièces, cartons...) sont arrondies à l'entier supérieur. */
    private static final Set<String> UNITES_CONTINUES =
            Set.of("KG", "G", "T", "TO", "L", "ML", "M", "M2", "M3", "CM", "MM", "KM", "H");

    private final EntrepotCube entrepot;
    private final DepotReceptions receptions;

    /**
     * Dernier calcul, réutilisé tant que les données (versions de l'entrepôt et des réceptions) et les paramètres
     * n'ont pas changé : chaque écran (proposition, fournisseurs, prévision, cube par classe...) part de la même
     * analyse, qui prend plusieurs secondes sur un million de mouvements. Référence souple : la mémoire reste
     * récupérable si elle vient à manquer.
     */
    private Memoire memoire;
    private final Object verrou = new Object();

    private record Cle(String entrepot, String receptions, ParametresAnalyse parametres) {
    }

    private record Memoire(Cle cle, SoftReference<Calcul> calcul) {
    }

    /**
     * Articles et flux journaliers lus dans l'entrepôt : ne dépendent que des données, pas des paramètres. Gardés
     * pour la version lue, ils évitent de relire un million de mouvements à chaque « Et si… ? ».
     */
    private record Lecture(String version, List<Article> articles, Map<CleArticle, List<FluxJournalier>> flux,
                           LocalDate premierJour, LocalDate dernierJour) {
    }

    private SoftReference<Lecture> derniereLecture = new SoftReference<>(null);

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
        // Même rejeu que l'analyse, avec le délai qu'elle a retenu (observé sur les réceptions, sinon ERP)
        Rejeu rejeu = rejouer(h, calcul.du, calcul.au, a.intermediaires().delaiJours(), a.cible().stockSecurite(),
                a.cible().tailleLot() == null ? 0 : a.cible().tailleLot(), a.pointCommande(),
                a.intermediaires().demandeJour(), true);
        return new CourbeStock(cle.code(), cle.site(), rejeu.points, a.cible().stockSecurite(), a.pointCommande(),
                a.stockMaxCible(), rejeu.joursRupture);
    }

    /** Résultat d'un rejeu de la politique cible ; les points ne sont gardés que pour la courbe. */
    record Rejeu(double stockMoyen, double consoDemandee, double consoServie, int joursRupture, int nbCommandes,
                 List<CourbeStock.Point> points) {

        Double tauxRemplissage() {
            return consoDemandee > EPSILON ? consoServie / consoDemandee : null;
        }
    }

    /**
     * Rejoue la politique cible sur la consommation réelle, jour calendaire par jour calendaire : commande d'un lot
     * dès que la position (stock + commandes en cours) atteint le point de commande, réception après le délai,
     * consommation non servie perdue (comptée en rupture).
     *
     * <p>Départ en régime établi, pour ne pas fabriquer de ruptures ou de surstock de démarrage : stock physique au
     * stock moyen théorique (sécurité + lot / 2) et, pendant le premier délai, des réceptions régulières égales à la
     * consommation moyenne attendue sur ce délai (ce qui serait déjà en commande).</p>
     */
    static Rejeu rejouer(HistoriqueArticle h, LocalDate du, LocalDate au, int delaiJours, double securite, double lot,
                         double pointCommande, double demandeJour, boolean avecPoints) {
        List<CourbeStock.Point> points = avecPoints ? new ArrayList<>() : null;
        ArrayDeque<double[]> enCours = new ArrayDeque<>();
        double stock = securite + lot / 2;
        double enCommande = 0;
        if (lot > 0 && delaiJours > 0) {
            double parJour = demandeJour * 5.0 / 7.0; // consommation moyenne par jour calendaire
            for (int i = 1; i <= delaiJours; i++) {
                enCours.add(new double[]{du.toEpochDay() + i - 1, parJour});
                enCommande += parJour;
            }
        }
        double somme = 0, demandee = 0, servie = 0;
        int jours = 0, ruptures = 0, commandes = 0;
        for (long jour = du.toEpochDay(), fin = au.toEpochDay(); jour <= fin; jour++) {
            while (!enCours.isEmpty() && enCours.peekFirst()[0] <= jour) {
                double[] reception = enCours.pollFirst();
                stock += reception[1];
                enCommande -= reception[1];
            }
            double conso = Math.max(0, h.consommation(jour));
            double sert = Math.min(conso, Math.max(0, stock));
            demandee += conso;
            servie += sert;
            if (sert < conso - EPSILON) {
                ruptures++;
            }
            stock -= sert;
            while (lot > 0 && stock + enCommande <= pointCommande) {
                enCours.add(new double[]{jour + delaiJours, lot});
                enCommande += lot;
                commandes++;
            }
            somme += stock;
            jours++;
            if (avecPoints) {
                LocalDate d = LocalDate.ofEpochDay(jour);
                points.add(new CourbeStock.Point(d, Math.max(0, h.niveau(d)), stock));
            }
        }
        return new Rejeu(jours == 0 ? 0 : somme / jours, demandee, servie, ruptures, commandes, points);
    }

    /** État intermédiaire partagé par l'analyse, la courbe d'un article et les analyses de réseau. */
    record Calcul(LocalDate du, LocalDate au, int joursOuvres, List<HistoriqueArticle> historiques,
                  Map<HistoriqueArticle, AnalyseArticle> analyses, ResultatAnalyse resultat) {
    }

    Calcul calculer(ParametresAnalyse p) {
        String versionEntrepot = entrepot.version();
        String versionReceptions = receptions.version();
        if (versionEntrepot == null || versionReceptions == null) {
            return calculer(p, VueDonnees.IDENTITE);
        }
        // Versions lues avant le calcul : si les données changent pendant, le résultat porte l'ancienne version et
        // l'appel suivant recalcule. Le verrou évite que des écrans ouverts ensemble lancent chacun le même calcul.
        Cle cle = new Cle(versionEntrepot, versionReceptions, p);
        synchronized (verrou) {
            Calcul deja = memoire != null && memoire.cle().equals(cle) ? memoire.calcul().get() : null;
            if (deja != null) {
                return deja;
            }
            Calcul calcul = calculer(p, VueDonnees.IDENTITE);
            memoire = new Memoire(cle, new SoftReference<>(calcul));
            return calcul;
        }
    }

    private Lecture lire() {
        String version = entrepot.version();
        synchronized (verrou) {
            Lecture deja = derniereLecture.get();
            if (version != null && deja != null && version.equals(deja.version())) {
                return deja;
            }
        }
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
        flux.replaceAll((cle, liste) -> List.copyOf(liste));
        Lecture lecture = new Lecture(version, List.copyOf(articles), Map.copyOf(flux), bornes[0], bornes[1]);
        if (version != null) {
            synchronized (verrou) {
                derniereLecture = new SoftReference<>(lecture);
            }
        }
        return lecture;
    }

    /** Analyse sur les données vues à travers une transformation (projection de volumes, regroupement de sites...). */
    Calcul calculer(ParametresAnalyse p, VueDonnees vue) {
        Lecture lecture = lire();
        List<Article> articles = lecture.articles();
        Map<CleArticle, List<FluxJournalier>> flux = lecture.flux();
        LocalDate[] bornes = {lecture.premierJour(), lecture.dernierJour()};
        LocalDate du = p.du() != null ? p.du() : bornes[0];
        LocalDate au = p.au() != null ? p.au() : bornes[1];
        JoursOuvres calendrier = JoursOuvres.de(p.calendrier());
        int joursOuvres = calendrier.entre(du, au);
        if (joursOuvres == 0) {
            throw new IllegalArgumentException("La période analysée ne contient aucun jour ouvré");
        }

        Periode periode = new Periode(du, au, calendrier);
        VueDonnees.Donnees donnees = vue.appliquer(articles, flux);
        Map<CleArticle, List<FluxJournalier>> fluxVus = donnees.flux();
        List<HistoriqueArticle> historiques = donnees.articles().stream()
                .map(a -> new HistoriqueArticle(a, fluxVus.getOrDefault(a.cle(), List.of()), periode, p.maille()))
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
        // Somme dans l'ordre du classement : celui d'une IdentityHashMap change d'une exécution à l'autre, et avec
        // lui le dernier chiffre des parts cumulées.
        double total = tries.stream().mapToDouble(critere::get).sum();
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

        Map<CleArticle, String> magasins = vue.magasins(entrepot.magasinsDeConsommation());
        List<ReceptionAchat> achats = receptions.toutes();
        Map<CleArticle, DelaisObserves.Stats> delais = DelaisObserves.parArticle(achats);
        Map<HistoriqueArticle, AnalyseArticle> analyses = new IdentityHashMap<>();
        for (HistoriqueArticle h : historiques) {
            String xyz = classeXyz(p.critereXyz() == CritereXyz.PRIX_UNITAIRE ? Double.valueOf(h.prix)
                    : h.coefficientVariation(), p.classesXyz());
            analyses.put(h, analyserArticle(h, abc.get(h), xyz, partCumulee.get(h), p, du, au, joursOuvres,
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
        // Périmètre fournisseurs : les classes restent celles de l'ensemble, seuls les articles retenus sont décrits.
        ResultatAnalyse.Perimetre perimetre = perimetre(liste, p);
        List<AnalyseArticle> retenus = liste.stream().filter(a -> p.dansPerimetre(fournisseurPrincipal(a))).toList();
        List<ResultatAnalyse.AnalyseFournisseur> fiabilite = DelaisObserves.parFournisseur(achats, delais, delaisErp, liste)
                .stream().filter(f -> p.fournisseurs().isEmpty() || p.fournisseurs().contains(f.fournisseur())).toList();
        ResultatAnalyse resultat = new ResultatAnalyse(p, synthese(retenus, du, au, joursOuvres),
                matrice(retenus, p), pareto, retenus, fiabilite, perimetre);
        return new Calcul(du, au, joursOuvres, historiques, analyses, resultat);
    }

    /** Fournisseur ayant livré le plus de lignes de l'article ; nul sans réception chargée. */
    static String fournisseurPrincipal(AnalyseArticle a) {
        return a.appro() == null ? null : a.appro().fournisseur();
    }

    private static ResultatAnalyse.Perimetre perimetre(List<AnalyseArticle> tous, ParametresAnalyse p) {
        Map<String, int[]> nb = new HashMap<>();
        Map<String, Double> valeur = new HashMap<>();
        for (AnalyseArticle a : tous) {
            String f = fournisseurPrincipal(a);
            String cle = f == null ? ParametresAnalyse.SANS_FOURNISSEUR : f;
            nb.computeIfAbsent(cle, k -> new int[1])[0]++;
            valeur.merge(cle, a.stockFinal() * a.prix(), Double::sum);
        }
        List<ResultatAnalyse.FournisseurPerimetre> disponibles = nb.keySet().stream()
                .map(f -> new ResultatAnalyse.FournisseurPerimetre(f, nb.get(f)[0], valeur.get(f)))
                .sorted(Comparator.comparingDouble(ResultatAnalyse.FournisseurPerimetre::valeurStockActuel).reversed()
                        .thenComparing(ResultatAnalyse.FournisseurPerimetre::fournisseur))
                .toList();
        return new ResultatAnalyse.Perimetre(p.fournisseurs(), disponibles, tous.size());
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
                                           ParametresAnalyse p, LocalDate du, LocalDate au, int joursOuvres,
                                           String magasin, DelaisObserves.Stats delaisObserves) {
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
        double z = LoiNormale.quantile(tauxService);
        double sigmaJour = 0;
        double securiteBrute = 0;
        double lotBrut = 0;
        Double quantiteEconomique = null;
        double securite = 0;
        double lot = 0;
        double sigmaDelai = 0;
        double securiteAlea = 0;
        Double securiteEmpirique = null;
        if (!sansConso) {
            // σ par maille ramené au jour ouvré en supposant des jours indépendants : σ jour = σ maille / √(jours par maille).
            sigmaJour = h.nbMailles > 1 ? h.ecartTypeMaille / Math.sqrt((double) joursOuvres / h.nbMailles) : 0;
            // Demande et délai aléatoires et indépendants : σ² = L × σ_demande² + demande² × σ_délai²
            double sigmaDemandeSeule = sigmaJour * Math.sqrt(delaiOuvres);
            sigmaDelai = Math.sqrt(sigmaDemandeSeule * sigmaDemandeSeule
                    + Math.pow(demandeJour * sigmaDelaiOuvres, 2));
            securiteBrute = z * sigmaDelai;
            securite = securiteBrute;
            securiteAlea = z * (sigmaDelai - sigmaDemandeSeule);
            // Demande irrégulière : la loi normale sous-estime en général le risque. Le stock de sécurité est alors au
            // moins l'écart entre le quantile α et la moyenne de la demande réellement observée sur un délai
            // (fenêtres glissantes de la période), plus la part due à l'irrégularité du fournisseur.
            if (p.securiteEmpirique()
                    && AnalyseArticle.irreguliere(h.intervalleMoyenDemande(), h.coefficientVariation())) {
                double[] demandes = h.demandesGlissantes(Math.max(1, (int) Math.round(delai)));
                if (demandes.length >= MIN_FENETRES_EMPIRIQUES) {
                    securiteEmpirique = Math.max(0, quantileEmpirique(demandes, tauxService) - moyenne(demandes))
                            + securiteAlea;
                    securite = Math.max(securite, securiteEmpirique);
                }
            }
            quantiteEconomique = prix > EPSILON && coutCommande > 0
                    ? Math.sqrt(2 * demandeAn * coutCommande / (tauxPossession * prix))
                    : null;
            lotBrut = switch (politique.methode()) {
                case EOQ -> quantiteEconomique != null ? quantiteEconomique : demandeJour * 20;
                case COUVERTURE -> demandeJour * politique.couvertureJours();
                case LOT_POUR_LOT -> h.consoTotale / Math.max(1, h.nbJoursAvecConso);
            };
            lot = lotBrut;
            if (p.plancherEconomique() && quantiteEconomique != null) {
                lot = Math.max(lot, quantiteEconomique);
            }
            lot = Math.max(lot, demandeJour);
            // Contraintes du fournisseur : minimum de commande, puis arrondi au multiple supérieur.
            if (article.minimumCommande() != null) {
                lot = Math.max(lot, article.minimumCommande().doubleValue());
            }
            if (article.multipleCommande() != null) {
                double multiple = article.multipleCommande().doubleValue();
                lot = Math.max(1, Math.ceil(lot / multiple - EPSILON)) * multiple;
            }
            if (entier) {
                securite = Math.max(0.0, Math.ceil(securite - EPSILON)); // jamais « -0 »
                lot = Math.ceil(lot - EPSILON);
            }
        }
        // Taux de remplissage β = 1 − σ_L × G(SS / σ_L) / Q, avec le stock de sécurité réellement retenu (arrondi)
        Double tauxRemplissage = sansConso ? null
                : sigmaDelai <= EPSILON ? 1.0
                : Math.clamp(1 - sigmaDelai * LoiNormale.perte(securite / sigmaDelai) / lot, 0.0, 1.0);
        double stockMoyenTheorique = securite + lot / 2;
        double stockMaxCible = securite + lot;
        double pointCommande = sansConso ? 0 : demandeJour * delaiOuvres + securite;
        double frequenceCible = lot > 0 ? demandeAn / lot : 0;
        int delaiJours = (int) Math.round(delai);
        Rejeu rejeu = rejouer(h, du, au, delaiJours, securite, lot, pointCommande, demandeJour, false);
        double stockMoyenCible = sansConso ? 0 : rejeu.stockMoyen();
        Simulation simulation = new Simulation(stockMoyenTheorique, stockMoyenCible, rejeu.tauxRemplissage(),
                rejeu.joursRupture(), rejeu.nbCommandes());
        Intermediaires intermediaires = new Intermediaires(joursOuvres, demandeJour, h.nbMailles, h.ecartTypeMaille,
                sigmaJour, delaiJours, !delaiObserve && article.delaiJours() == null, delaiOuvres, z, quantiteEconomique, securiteBrute,
                lotBrut, h.intervalleMoyenDemande(),
                article.minimumCommande() == null ? null : article.minimumCommande().doubleValue(),
                article.multipleCommande() == null ? null : article.multipleCommande().doubleValue(),
                securiteEmpirique);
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
                politique.emplacement(), pointCommande, stockMaxCible, intermediaires, simulation,
                !sansConso && AnalyseArticle.irreguliere(h.intervalleMoyenDemande(), h.coefficientVariation()),
                gains, appro);
    }

    private static Double couverture(double stock, double demandeJour) {
        return demandeJour > EPSILON ? stock / demandeJour : null;
    }

    private static Synthese synthese(List<AnalyseArticle> articles, LocalDate du, LocalDate au, int joursOuvres) {
        double stockActuel = 0, moyenActuel = 0, moyenCible = 0, moyenTheorique = 0, surstock = 0, ecoSurstock = 0;
        double dormant = 0, consoServie = 0, consoSimulee = 0;
        int avecRupture = 0, irreguliers = 0;
        double ecoPossession = 0, ecoPassation = 0, tresorerie = 0, coutActuel = 0, coutCible = 0;

        int aModifier = 0, enSurstock = 0, dormants = 0, personnalises = 0;
        boolean estimes = false;
        for (AnalyseArticle a : articles) {
            Gains g = a.gains();
            stockActuel += a.stockFinal() * a.prix();
            moyenActuel += a.actuel().stockMoyen() * a.prix();
            moyenCible += a.cible().stockMoyen() * a.prix();
            moyenTheorique += a.simulation().stockMoyenTheorique() * a.prix();
            if (a.simulation().tauxRemplissage() != null) {
                consoSimulee += a.valeurConsommationAnnuelle();
                consoServie += a.valeurConsommationAnnuelle() * a.simulation().tauxRemplissage();
            }
            if (a.simulation().joursRupture() > 0) {
                avecRupture++;
            }
            if (a.demandeIrreguliere()) {
                irreguliers++;
            }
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
                moyenTheorique, consoSimulee > EPSILON ? consoServie / consoSimulee : null, avecRupture, irreguliers,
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

    /** Quantile empirique (interpolation linéaire entre les valeurs triées encadrantes). */
    static double quantileEmpirique(double[] valeurs, double probabilite) {
        double[] tries = valeurs.clone();
        java.util.Arrays.sort(tries);
        double position = probabilite * (tries.length - 1);
        int bas = (int) Math.floor(position);
        int haut = Math.min(tries.length - 1, bas + 1);
        return tries[bas] + (position - bas) * (tries[haut] - tries[bas]);
    }

    private static double moyenne(double[] valeurs) {
        double s = 0;
        for (double v : valeurs) {
            s += v;
        }
        return s / valeurs.length;
    }

    /** Jours du lundi au vendredi de du à au, bornes comprises (sans calendrier). */
    static int joursOuvres(LocalDate du, LocalDate au) {
        return JoursOuvres.SEMAINE.entre(du, au);
    }
}
