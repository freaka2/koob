/*
 * Visites guidées, pour une démonstration : chaque étape éclaire une zone d'un écran et dit quoi regarder ou quoi
 * faire, avec les chiffres affichés. Les étapes « à faire » attendent le geste (clic dans la matrice, curseur bougé,
 * ligne cochée…) puis avancent seules ; « Passer » reste toujours possible.
 *
 * Deux sortes de visites :
 *   - la visite courte (2 minutes) du tableau de bord ;
 *   - une visite par profil de parcours.js (direction, supply chain, approvisionneur…), qui enchaîne les écrans du
 *     profil. Passer à une étape d'un autre écran ouvre cet écran ; la visite y reprend toute seule.
 *
 * Lancement : bandeau « Par où commencer ? » du tableau de bord (ou son en-tête quand ce bandeau est masqué), bouton de
 * la page d'accueil vide (qui charge l'exemple), bouton « Visite guidée » du bandeau de parcours d'un profil, ou lien
 * /?visite (visite courte) ou /?visite=<profil> (à envoyer avant un rendez-vous). La visite en cours est gardée pour
 * l'onglet (sessionStorage) : un rechargement ou un changement d'écran la reprend où elle en était.
 *
 * Les pages se redessinent entièrement à chaque recalcul : les cibles sont donc cherchées à chaque image, jamais
 * gardées. Le test de bout en bout (src/test/e2e) déroule chaque visite et vérifie que chaque cible existe.
 */
(() => {
  const CLE = "koob.visite";
  const COURTE = "courte";
  const $ = s => document.querySelector(s);
  const fmt0 = new Intl.NumberFormat("fr-FR", { maximumFractionDigits: 0 });
  const fmt1 = new Intl.NumberFormat("fr-FR", { maximumFractionDigits: 1 });
  const esc = s => String(s ?? "").replace(/[&<>"']/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
  const euros = v => {
    const a = Math.abs(v);
    if (a >= 1e6) return fmt1.format(v / 1e6) + " M€";
    if (a >= 1e4) return fmt0.format(v / 1e3) + " k€";
    return fmt0.format(v) + " €";
  };
  /** Analyse affichée par le tableau de bord (variable globale de index.html), ou null ailleurs ou tant qu'elle n'est pas là. */
  const analyse = () => (typeof resultat !== "undefined" && resultat && resultat.synthese ? resultat : null);
  const tiroirOuvert = () => !!$("#tiroirArticle.ouvert");
  const fermerFiche = () => { if (typeof fermerTiroirs === "function" && tiroirOuvert()) fermerTiroirs(); };

  /** Bloc (carte ou section) dont le titre commence par ce texte. */
  const carte = debut => () => {
    // Titre d'origine, en français même quand la page est affichée en anglais (i18n.js).
    const texte = e => (window.koobI18n ? window.koobI18n.original(e) : e.textContent).trim();
    const t = [...document.querySelectorAll("h2, h3")].find(h => texte(h).startsWith(debut));
    return t ? t.closest(".carte, section, .poste") || t : null;
  };
  /** Valeur affichée d'un indicateur dont le libellé commence par ce texte (toutes les pages ont leurs .kpi). */
  function kpi(debut) {
    const libelle = e => e ? (window.koobI18n ? window.koobI18n.original(e) : e.textContent) : "";
    const k = [...document.querySelectorAll(".kpi")].find(e => libelle(e.querySelector(".l, .libelle")).trim().startsWith(debut));
    const v = k?.querySelector(".v, .valeur")?.textContent.replace(/\s+/g, " ").trim();
    return v ? `<b>${esc(v)}</b>` : "…";
  }
  const texteDe = s => esc(($(s)?.textContent || "").replace(/\s+/g, " ").trim());

  /** Ce qui a été vu pendant la visite, pour les étapes qui comparent avant / après. */
  const memo = {};

  /** Segment qui porte le plus de surstock : c'est la case à montrer en premier. */
  function segmentPrincipal() {
    const r = analyse();
    if (!r || !r.matrice?.length) return null;
    return r.matrice.reduce((m, c) => (c.surstockValeur > m.surstockValeur ? c : m));
  }

  /*
   * Une étape : page (chemin) et vue (ancre qui choisit la vue d'une page, pour Pilotage), cible (sélecteur, ou
   * fonction qui rend l'élément), zone (conteneur à éclairer autour de la cible), titre, texte (fonction lue au
   * moment de l'afficher). Pour une étape « à faire » : fait() dit si le geste a eu lieu. avant() prépare la page en
   * entrant dans l'étape ; quitter() la range en sortant.
   */

  /* ---------- Étapes du tableau de bord, partagées par plusieurs visites ---------- */

  const CHARGER = {
    page: "/", cible: "#btnExemple",
    titre: "Charger l'exemple",
    texte: () => $("#btnExemple")
      ? "Une extraction SAP fournie avec koob : un an de mouvements de stock. <b>Cliquez « Charger l'exemple SAP »</b>."
      : "Chargement de l'analyse…",
    fait: () => !!analyse(),
    // Analyse déjà affichée : l'étape est franchie sans délai.
    immediat: true,
  };
  const SURSTOCK = {
    page: "/", cible: ".hero .principal",
    titre: "L'argent qui dort",
    texte: () => {
      const s = analyse().synthese;
      const part = s.valeurStockActuel ? s.surstockValeur / s.valeurStockActuel : 0;
      return `<b>${euros(s.surstockValeur)}</b> de stock au-delà du besoin, soit <b>${fmt0.format(part * 100)} %</b> du stock, `
        + `sur ${s.nbArticlesEnSurstock} références. Ce surstock coûte <b>${euros(s.economieSurstockAn)} par an</b> `
        + "(capital immobilisé, place, assurance, obsolescence).";
    },
  };
  const GAINS = {
    page: "/", cible: ".kpis",
    titre: "Ce que l'on gagne à agir",
    texte: () => {
      const s = analyse().synthese;
      return `Avec les paramètres cibles : <b>${euros(s.tresorerieLiberee)}</b> de trésorerie libérée en une fois, `
        + `puis <b>${euros(s.gainAnnuel)} par an</b>. ${s.nbAModifier} références sur ${s.nbArticles} sont à reparamétrer dans l'ERP.`;
    },
  };
  const MATRICE = {
    page: "/", cible: "#matrice",
    titre: "Où est le surstock ?",
    avant: () => { memo.segment = segmentPrincipal(); },
    texte: () => {
      const c = memo.segment || segmentPrincipal();
      const conseil = c ? `La case la plus foncée, <b>${esc(c.classeAbc + c.classeXyz)}</b>, en porte <b>${euros(c.surstockValeur)}</b>. ` : "";
      return "Chaque case croise la valeur consommée (A, B, C) et la régularité de la demande (X, Y, Z), "
        + `avec sa politique de stock. ${conseil}<b>Cliquez une case</b> pour filtrer les références.`;
    },
    fait: () => !!$("#matrice .cellule.choisie"),
  };
  const TOP = {
    page: "/", cible: "#corpsTop", zone: "section",
    titre: "Les références à traiter",
    texte: () => {
      const seg = $("#matrice .cellule.choisie")?.dataset.seg;
      return `${seg ? `Les références du segment <b>${esc(seg)}</b>` : "Les références"}, classées par surstock : `
        + "paramètres actuels de l'ERP → paramètres cibles. <b>Cliquez la première ligne</b> pour ouvrir sa fiche.";
    },
    fait: tiroirOuvert,
  };
  const FICHE = {
    page: "/", cible: "#tiroirArticle",
    titre: "Une référence à la loupe",
    texte: () => "La courbe compare le <b>stock réel</b> (gris) au stock <b>simulé jour par jour</b> avec les paramètres "
      + "cibles (bleu), sur la vraie consommation. Plus bas : le détail de chaque formule, pour vérifier à la main.",
    avant: () => { if (!tiroirOuvert()) $("#corpsTop tr[data-i]")?.click(); },
    quitter: fermerFiche,
  };
  const ET_SI = {
    page: "/", cible: ".simulateur",
    titre: "Et si… ?",
    avant: () => { fermerFiche(); memo.resultatAvant = analyse(); memo.surstockAvant = memo.resultatAvant?.synthese.surstockValeur; },
    texte: () => "Les hypothèses se discutent en séance : coût du capital, coût d'une commande, taux de service visé. "
      + "<b>Bougez un curseur</b> : toute l'analyse est recalculée.",
    // Chaque recalcul remplace l'analyse affichée.
    fait: () => !!analyse() && analyse() !== memo.resultatAvant,
  };
  const EFFET = {
    page: "/", cible: ".hero",
    titre: "Le chiffre a bougé",
    texte: () => {
      const avant = memo.surstockAvant, apres = analyse().synthese.surstockValeur;
      const ecart = avant == null ? 0 : apres - avant;
      const sens = Math.abs(ecart) < 1 ? "est inchangé" : `passe de <b>${euros(avant)}</b> à <b>${euros(apres)}</b>`;
      return `Le surstock ${sens}. Chaque réglage peut être enregistré comme <b>scénario</b>, pour comparer `
        + "plusieurs politiques côte à côte.";
    },
  };
  const EXPORT = {
    page: "/", cible: "#btnExport",
    titre: "Passer à l'action",
    texte: () => "L'export donne, référence par référence, les paramètres cibles à saisir dans l'ERP "
      + "(lot, stock de sécurité, point de commande), avec les grandeurs intermédiaires de chaque calcul.",
  };
  const FOURNISSEURS = {
    page: "/", cible: "#fournisseurs",
    titre: "Fiabilité des fournisseurs",
    texte: () => "Délais réels mesurés sur les réceptions, comparés aux délais de l'ERP. Un fournisseur en retard "
      + "oblige à garder plus de stock de sécurité : la colonne de droite chiffre ce que coûte son aléa.",
  };
  const IMPLANTATION = {
    page: "/", cible: "#implantation", zone: "section",
    titre: "Magasin ou bord de ligne ?",
    texte: () => "Emplacement où chaque référence est consommée aujourd'hui, comparé à celui que préconise la politique "
      + "de son segment : les références à rapprocher de la ligne, et celles à rapatrier au magasin.",
  };
  const DECIDER = {
    page: "/decisions.html", cible: carte("Journal des décisions"),
    titre: "Décider, puis mesurer",
    texte: () => "Chaque décision fige les paramètres cibles d'un périmètre et le gain attendu. Une fois appliquée dans "
      + "l'ERP, koob <b>mesure le gain réel</b> sur les extractions suivantes.",
  };
  const PLAN = {
    page: "/actions.html", cible: ".kpis",
    titre: "Le plan d'actions",
    texte: () => `${kpi("Actions ouvertes")} actions ouvertes, dont ${kpi("En retard")} en retard : quoi, qui, pour quand. `
      + "Le point quotidien, la revue hebdomadaire et la revue mensuelle lisent ce même plan (bouton <b>Rituels</b>).",
  };
  const PROPOSER = {
    page: "/commandes.html", cible: ".kpis",
    titre: "Le fichier pour l'ERP",
    texte: () => `${kpi("Lignes à commander")} lignes, ${kpi("Valeur à commander")} : les quantités respectent le minimum, `
      + "le multiple et la palette du fournisseur, et déduisent ce qui est déjà en commande. Corrigez, décochez, exportez.",
  };
  const ECHELONNER = {
    page: "/echelonnement.html", cible: ".kpis",
    titre: "Les commandes déjà passées",
    texte: () => `Sur les commandes ouvertes, ${kpi("Échéances à revoir")} échéances sont à décaler, réduire ou annuler : `
      + `${kpi("Commandes en moins")} de commandes en moins, sans passer sous le stock de sécurité.`,
  };

  /* ---------- Les visites ---------- */

  const VISITES = {
    [COURTE]: {
      titre: "Visite guidée",
      etapes: [CHARGER, SURSTOCK, GAINS, MATRICE, TOP, FICHE, ET_SI, EFFET, EXPORT],
      fin: "Vous avez vu le surstock, où il se trouve, une référence en détail, l'effet d'une hypothèse et l'export "
        + "vers l'ERP. Avec vos propres extractions, koob refait la même analyse en quelques minutes.",
    },
    direction: {
      titre: "Visite Direction",
      etapes: [CHARGER, SURSTOCK, GAINS,
        { page: "/pilotage.html", vue: "#direction", cible: ".kpis",
          titre: "Le stock vu par la direction",
          texte: () => `${kpi("Valeur du stock")} de stock, dont ${kpi("Trésorerie libérable")} libérables sans dégrader le service. `
            + `${kpi("Provision à examiner")} n'ont pas bougé de la période : une provision à examiner.` },
        { page: "/pilotage.html", vue: "#direction", cible: carte("Ce que coûte le stock"),
          titre: "Famille par famille",
          texte: () => "Ce que coûte chaque famille chaque année (capital, place, assurance, obsolescence), son surstock, "
            + "son stock dormant et ses ruptures : où agir en premier." },
        { page: "/pilotage.html", vue: "#direction", cible: carte("Lecture pour le comité"),
          titre: "Prêt pour le comité",
          texte: () => "La même analyse, rédigée : trésorerie, service, atelier, provisions, organisation. "
            + "À reprendre telle quelle dans un support de comité de direction." },
        DECIDER],
      fin: "Vous avez vu l'argent immobilisé, ce qu'il coûte famille par famille et comment suivre les décisions. "
        + "La présentation reprend ces chiffres, prête à projeter.",
    },
    supply: {
      titre: "Visite Supply chain",
      etapes: [CHARGER, MATRICE, ET_SI, EFFET,
        { page: "/pilotage.html", vue: "#manager", cible: carte("Portefeuilles des approvisionneurs"),
          titre: "Les portefeuilles",
          texte: () => "Surstock, dormants, service obtenu et actions ouvertes, approvisionneur par approvisionneur. "
            + "<b>Cliquez une ligne</b> pour voir le portefeuille comme son approvisionneur le voit." },
        { page: "/pilotage.html", vue: "#manager", cible: carte("Fournisseurs à recadrer"),
          titre: "Les fournisseurs à recadrer",
          texte: () => "Un fournisseur en retard oblige tous les portefeuilles à surstocker : retards et délais réels, "
            + "et le stock de sécurité que coûte chacun." },
        ECHELONNER, DECIDER, PLAN],
      fin: "Vous avez vu où est le surstock, l'effet d'une politique, les portefeuilles et les fournisseurs à recadrer, "
        + "puis comment consigner et mesurer les décisions et suivre le plan d'actions des rituels.",
    },
    appro: {
      titre: "Visite Approvisionneur",
      etapes: [CHARGER,
        { page: "/pilotage.html", vue: "#appro", cible: ".kpis",
          titre: "Ma journée",
          texte: () => `${kpi("Urgent")} références urgentes, ${kpi("À commander")} à commander aujourd'hui, `
            + `${kpi("À reporter")} à reporter ou annuler. Le portefeuille se choisit en haut de l'écran.` },
        { page: "/pilotage.html", vue: "#appro", cible: carte("Commandes à passer"),
          titre: "Les commandes du jour",
          texte: () => "Regroupées par fournisseur, avec les besoins des prochains jours pour remplir un envoi. "
            + "Chaque ligne dit pourquoi. <b>Cochez une ligne</b> quand elle est traitée.",
          fait: () => !!carte("Commandes à passer")()?.querySelector("input[type=checkbox]:checked") },
        { page: "/pilotage.html", vue: "#appro", cible: carte("Commandes en cours"),
          titre: "Les commandes à décaler",
          texte: () => "Commandes déjà passées dont la livraison arriverait trop tôt : à décaler ou annuler avant "
            + "qu'elles ne deviennent du surstock." },
        { page: "/pilotage.html", vue: "#appro", cible: carte("Stocks dormants"),
          titre: "Ne plus commander",
          texte: () => "Références sans consommation sur la période : à ne plus réapprovisionner." },
        PROPOSER, ECHELONNER, FOURNISSEURS],
      fin: "Vous avez vu les commandes du jour, celles à décaler, les dormants et la fiabilité des fournisseurs. "
        + "La proposition de commandes s'exporte au format de l'ERP.",
    },
    logistique: {
      titre: "Visite Logistique",
      etapes: [CHARGER, IMPLANTATION,
        { page: "/pilotage.html", vue: "#atelier", cible: ".goulot",
          titre: "Le goulot",
          texte: () => `${texteDe(".goulot b")} : c'est lui qui fixe le débit de l'atelier. Son bord de ligne passe en premier, `
            + "l'amont se cale sur son rythme." },
        { page: "/pilotage.html", vue: "#atelier", cible: ".poste",
          titre: "Chaque poste",
          texte: () => "Charge, place en bord de ligne, encours et fréquence des tournées, avec des conseils chiffrés. "
            + "« Régler le poste » montre l'effet d'un changement de capacité ou de place." },
        { page: "/pilotage.html", vue: "#cariste", cible: ".carte",
          titre: "Les tournées",
          texte: () => "Pour le cariste : ce qu'il faut livrer à chaque tournée, emplacement par emplacement, en contenants entiers." },
        { page: "/pilotage.html", vue: "#operateur", cible: ".cartes-kanban",
          titre: "Les cartes kanban",
          texte: () => "Une carte par bac, à imprimer et poser sur le bac : quand il est vide, la carte part au magasin." },
        { page: "/reseau.html", cible: "#emplacements",
          titre: "Les surfaces",
          texte: () => "Positions palettes et mètres carrés nécessaires, aujourd'hui et avec les paramètres cibles, site par site." }],
      fin: "Vous avez vu l'implantation, le goulot, les postes, les tournées, les cartes kanban et les surfaces.",
    },
    reseau: {
      titre: "Visite Schéma directeur",
      etapes: [CHARGER,
        { page: "/reseau.html", cible: ".kpis",
          titre: "Le réseau en chiffres",
          texte: () => `${kpi("Stock à date")} de stock sur tous les sites, ${kpi("Références gérées")} références gérées sur plusieurs sites, `
            + `et ${kpi("Gain de la mutualisation")} à gagner en partageant leur stock.` },
        { page: "/reseau.html", cible: "#sites",
          titre: "Site par site",
          texte: () => "Stock, couverture, surstock et transferts de chaque site, avec le stock moyen actuel et cible." },
        { page: "/reseau.html", cible: "#mutualisation",
          titre: "Mutualiser",
          texte: () => "Le stock nécessaire si les sites partageaient un stock unique. Plus les demandes se compensent, "
            + "plus le gain est grand." },
        { page: "/reseau.html", cible: "#emplacements",
          titre: "Les surfaces",
          texte: () => "Positions palettes et mètres carrés nécessaires, à comparer aux surfaces disponibles." },
        { page: "/reseau.html", cible: "#scenarios",
          titre: "Les scénarios",
          texte: () => "Sites regroupés, volumes projetés, coûts et investissements : chaque scénario de schéma directeur "
            + "est chiffré et comparable aux autres." }],
      fin: "Vous avez vu le diagnostic du réseau, la mutualisation, les surfaces et les scénarios de schéma directeur.",
    },
    donnees: {
      titre: "Visite Données",
      etapes: [
        { page: "/import.html", cible: "#e1",
          titre: "Deux extractions suffisent",
          texte: () => "Les articles et les mouvements de stock, tels que l'ERP les exporte. koob reconnaît le format "
            + "(SAP, Sage, Dynamics, Oracle…) à partir des en-têtes ; sinon, on associe les colonnes une fois pour toutes." },
        { page: "/donnees.html", cible: "#receptions",
          titre: "Les réceptions",
          texte: () => "Facultatif : les réceptions de commandes d'achat, pour mesurer les délais réels des fournisseurs." },
        { page: "/donnees.html", cible: "#commandes",
          titre: "Les commandes ouvertes",
          texte: () => "Facultatif : les commandes en cours, pour proposer de les décaler, réduire ou annuler." },
        { page: "/donnees.html", cible: "#organisation",
          titre: "L'organisation",
          texte: () => "Facultatif : portefeuilles des approvisionneurs et postes de travail, pour les écrans de pilotage." },
        { page: "/donnees.html", cible: "#mappings",
          titre: "Les mappings",
          texte: () => "Comment chaque colonne de l'ERP alimente le modèle de koob : modifiables, et réutilisés à chaque import." },
        { page: "/donnees.html", cible: "#cube",
          titre: "Contrôler",
          texte: () => "Les totaux par article, site, type de mouvement et mois, à rapprocher de l'ERP avant de présenter les résultats." }],
      fin: "Vous avez vu comment alimenter koob et contrôler les données. Le tableau de bord montre le résultat.",
    },
    consultant: {
      titre: "Visite Consultant",
      etapes: [CHARGER, SURSTOCK,
        { page: "/donnees.html", cible: "#cube",
          titre: "Contrôler avec le client",
          texte: () => "Avant tout diagnostic : les totaux par site, type de mouvement et mois, à rapprocher de l'ERP avec le client." },
        MATRICE, FOURNISSEURS, ET_SI, EFFET, DECIDER, PLAN],
      fin: "Vous avez vu le diagnostic, son contrôle, les leviers chiffrés et le plan d'actions. "
        + "La présentation sert de restitution au comité, sur les chiffres du client.",
    },
  };

  const ECRANS = { "/": "Tableau de bord", "/pilotage.html": "Pilotage", "/decisions.html": "Décisions",
    "/reseau.html": "Réseau & SDLI", "/echelonnement.html": "Échelonnement", "/commandes.html": "Proposition de commandes", "/fournisseurs.html": "Fiabilité fournisseurs", "/prevision.html": "Prévision de consommation", "/revue.html": "Revue mensuelle", "/actions.html": "Plan d'actions", "/maturite.html": "Auto-évaluation de maturité", "/prediagnostic.html": "Pré-diagnostic", "/proposition.html": "Proposition d'accompagnement", "/estimation.html": "Estimation express", "/import.html": "Importer",
    "/donnees.html": "Données & mappings" };

  /* ---------- État ---------- */

  let visite = null, indice = -1;
  let halo, bulle, image = 0, attente = 0, zoneVue = null, vueA = 0, defileA = 0;

  function lireEtat() {
    try {
      const v = sessionStorage.getItem(CLE);
      if (v == null) return null;
      if (/^\d+$/.test(v)) return { id: COURTE, i: +v };   // ancienne forme : la visite courte seule
      const e = JSON.parse(v);
      return VISITES[e.id] ? e : null;
    } catch (_) { return null; }
  }
  function ecrireEtat() {
    try { visite ? sessionStorage.setItem(CLE, JSON.stringify({ id: visite.id, i: indice })) : sessionStorage.removeItem(CLE); } catch (_) {}
  }

  const etapes = () => visite.etapes;
  const derniere = () => etapes().length;   // l'étape de fin vient après les étapes de la visite
  /** La première étape (charger l'exemple) n'a lieu que sur le tableau de bord vide. */
  const premiere = () => (etapes()[0] === CHARGER && location.pathname === "/" && !analyse() ? 0 : etapes()[0] === CHARGER ? 1 : 0);
  const etape = () => (indice >= derniere() ? { titre: "C'est tout", texte: () => esc(visite.fin), fin: true } : etapes()[indice]);
  const surPage = e => !e.page || (e.page === location.pathname && (!e.vue || e.vue === location.hash));

  /* ---------- Affichage ---------- */

  function style() {
    const s = document.createElement("style");
    s.textContent = `
.visite-halo { position: fixed; z-index: 1000; pointer-events: none; border-radius: 12px;
  box-shadow: 0 0 0 4px var(--accent, #2f5bea), 0 0 0 9999px rgba(10, 12, 16, .55);
  transition: top .3s ease, left .3s ease, width .3s ease, height .3s ease; }
.visite-halo.sans-cible { box-shadow: 0 0 0 9999px rgba(10, 12, 16, .55); }
.visite-bulle { position: fixed; z-index: 1001; width: min(380px, calc(100vw - 24px)); background: var(--carte, #fff);
  color: var(--texte, #16181d); border-radius: 14px; padding: 16px 18px 14px; font: 14px/1.5 system-ui, sans-serif;
  box-shadow: 0 12px 40px rgba(0, 0, 0, .3); border: 1px solid var(--trait, #e3e6eb); transition: top .3s ease, left .3s ease; }
.visite-bulle .compteur { font-size: 12px; font-weight: 700; color: var(--accent, #2f5bea); letter-spacing: .04em; }
.visite-bulle h3 { margin: 2px 0 6px; font-size: 16px; }
.visite-bulle p { margin: 0; }
.visite-bulle .progression { height: 4px; border-radius: 2px; background: var(--trait, #e3e6eb); margin: 12px 0 10px; overflow: hidden; }
.visite-bulle .progression i { display: block; height: 100%; background: var(--accent, #2f5bea); transition: width .3s ease; }
.visite-bulle .boutons { display: flex; gap: 8px; align-items: center; flex-wrap: wrap; }
.visite-bulle .boutons button, .visite-bulle .boutons a { font: inherit; cursor: pointer; text-decoration: none; border-radius: 8px;
  padding: 7px 14px; border: 1px solid var(--trait, #e3e6eb); background: var(--carte, #fff); color: inherit; }
.visite-bulle .boutons .primaire { background: var(--accent, #2f5bea); border-color: var(--accent, #2f5bea); color: #fff; font-weight: 600; }
.visite-bulle .boutons .quitter { margin-right: auto; border: 0; background: transparent; color: var(--doux, #5d6470); padding: 4px 0; }
.visite-bulle .attente { font-size: 12.5px; color: var(--accent, #2f5bea); font-weight: 600; margin-top: 8px; }
.visite-bulle .attente::before { content: ""; display: inline-block; width: 8px; height: 8px; border-radius: 50%;
  background: currentColor; margin-right: 6px; animation: visite-pouls 1.2s ease-in-out infinite; }
@keyframes visite-pouls { 50% { opacity: .25; } }
@media (prefers-reduced-motion: reduce) { .visite-halo, .visite-bulle { transition: none; } .visite-bulle .attente::before { animation: none; } }
.bouton-visite { white-space: nowrap; }
@media print { .visite-halo, .visite-bulle, .bouton-visite { display: none !important; } }`;
    document.head.appendChild(s);
  }

  /** Zone éclairée de l'étape : l'élément visé, ou son conteneur quand l'étape le demande ; rien sur un autre écran. */
  function zone(e) {
    if (!e.cible || !surPage(e)) return null;
    const el = typeof e.cible === "function" ? e.cible() : $(e.cible);
    if (!el) return null;
    return e.zone ? el.closest(e.zone) || el : el;
  }

  /** reprise : la visite était en cours (rechargement, changement d'écran), elle n'ouvre pas d'elle-même un autre écran. */
  function lancer(id = COURTE, depuis = 0, reprise = false) {
    if (typeof id === "number") { depuis = id; id = COURTE; }   // lancer(1) : visite courte
    if (!VISITES[id]) return;
    document.querySelector(".profils")?.remove();   // choix du profil : il attendra la fin de la visite
    visite = { id, ...VISITES[id] };
    if (!halo) {
      halo = document.createElement("div");
      halo.className = "visite-halo";
      bulle = document.createElement("div");
      bulle.className = "visite-bulle";
      bulle.setAttribute("role", "dialog");
      bulle.setAttribute("aria-live", "polite");
      document.body.append(halo, bulle);
      bulle.addEventListener("click", clicBulle);
      document.addEventListener("keydown", clavier);
      window.addEventListener("resize", placer);
      window.addEventListener("scroll", placer, { passive: true });
    }
    bulle.setAttribute("aria-label", visite.titre);
    aller(depuis, reprise);
    boucle();
  }

  function arreter() {
    if (visite) etape().quitter?.();
    cancelAnimationFrame(image);
    clearTimeout(attente);
    halo?.remove(); bulle?.remove();
    halo = bulle = null;
    visite = null; indice = -1; zoneVue = null;
    ecrireEtat();
    document.removeEventListener("keydown", clavier);
    window.removeEventListener("resize", placer);
    window.removeEventListener("scroll", placer);
  }

  /**
   * Va à l'étape i. Si elle est sur un autre écran : l'ouvre (la visite y reprend), sauf à la reprise d'une visite
   * sur un écran où l'on est arrivé par soi-même, où la bulle propose d'y aller.
   */
  function aller(i, reprise = false) {
    const ancienne = indice >= 0 && visite ? etape() : null;
    if (ancienne?.quitter && i !== indice) ancienne.quitter();
    indice = Math.max(premiere(), Math.min(derniere(), i));
    ecrireEtat();
    clearTimeout(attente);
    attente = 0;
    zoneVue = null;
    const e = etape();
    if (!surPage(e)) {
      // Arrivé de soi-même sur un autre écran : la bulle propose d'y retourner. Simple changement de vue : on la change.
      if (!reprise || e.page === location.pathname) { ouvrir(e); return; }
      dessiner();
      return;
    }
    e.avant?.();
    dessiner();
  }

  /** Ouvre l'écran de l'étape : simple changement de vue sur la même page, sinon chargement de la page. */
  function ouvrir(e) {
    if (e.page === location.pathname && e.vue) { location.hash = e.vue; setTimeout(() => aller(indice, true), 50); return; }
    ecrireEtat();
    location.href = e.page + (e.vue || "");
  }

  /** Contenu de la bulle ; les textes lisent les chiffres affichés, attendus s'ils ne sont pas encore là. */
  function dessiner() {
    const e = etape();
    const p = premiere(), total = derniere() - p;
    const ailleurs = !surPage(e);
    let texte;
    if (ailleurs) texte = `La visite continue sur l'écran <b>${esc(ECRANS[e.page] || e.page)}</b>.`;
    else { try { texte = e.texte(); } catch (_) { texte = "Chargement…"; } }
    bulle.innerHTML = `
      <div class="compteur">${esc(visite.titre)} · ${e.fin ? "terminée" : `étape ${indice - p + 1} / ${total}`}</div>
      <h3>${esc(e.titre)}</h3>
      <p>${texte}</p>
      ${e.fait && !e.fin && !ailleurs ? `<div class="attente">À vous : faites le geste, la visite continue seule</div>` : ""}
      <div class="progression"><i style="width:${100 * (indice - p + 1) / (total + 1)}%"></i></div>
      <div class="boutons">
        ${e.fin
          ? `<button type="button" class="quitter" data-action="recommencer">Recommencer</button>
             <a href="/presentation.html" data-action="fermer">▶ Présenter</a>
             <a class="primaire" href="/import.html" data-action="fermer">Importer mes extractions</a>`
          : ailleurs
            ? `<button type="button" class="quitter" data-action="fermer">Quitter</button>
               <button type="button" class="primaire" data-action="ouvrir">Y aller ›</button>`
            : `<button type="button" class="quitter" data-action="fermer">Quitter</button>
               ${indice > p ? `<button type="button" data-action="precedent">‹ Précédent</button>` : ""}
               <button type="button" class="${e.fait ? "" : "primaire"}" data-action="suivant">${e.fait ? "Passer" : "Suivant ›"}</button>`}
      </div>`;
    placer();
    bulle.querySelector(".primaire, [data-action=suivant]")?.focus({ preventScroll: true });
  }

  function clicBulle(ev) {
    const b = ev.target.closest("[data-action]");
    if (!b) return;
    const action = b.dataset.action;
    if (action === "suivant") aller(indice + 1);
    else if (action === "precedent") aller(indice - 1);
    else if (action === "ouvrir") ouvrir(etape());
    else if (action === "recommencer") aller(0);
    else if (action === "fermer") arreter();
  }

  function clavier(ev) {
    if (!bulle) return;
    const champ = ev.target.closest?.("input, select, textarea");
    const e = etape();
    if (ev.key === "Escape" && !tiroirOuvert()) arreter();
    else if (ev.key === "ArrowRight" && !champ && !e.fin && surPage(e)) aller(indice + 1);
    else if (ev.key === "ArrowLeft" && !champ && indice > premiere()) aller(indice - 1);
  }

  /** Halo autour de la zone, bulle à côté : dessous, dessus, à gauche, sinon en bas de l'écran. */
  function placer() {
    if (!bulle) return;
    const el = zone(etape());
    const L = innerWidth, H = innerHeight, m = 12;
    const bw = bulle.offsetWidth, bh = bulle.offsetHeight;
    if (!el) {
      halo.classList.add("sans-cible");
      Object.assign(halo.style, { top: H / 2 + "px", left: L / 2 + "px", width: "0px", height: "0px" });
      Object.assign(bulle.style, { top: Math.max(m, (H - bh) / 2) + "px", left: Math.max(m, (L - bw) / 2) + "px" });
      return;
    }
    halo.classList.remove("sans-cible");
    const r = el.getBoundingClientRect();
    const p = 6;
    Object.assign(halo.style, { top: r.top - p + "px", left: r.left - p + "px", width: r.width + 2 * p + "px", height: r.height + 2 * p + "px" });
    const centreX = Math.min(Math.max(m, r.left + r.width / 2 - bw / 2), L - bw - m);
    let top, left;
    if (r.bottom + p + m + bh <= H) { top = r.bottom + p + m; left = centreX; }
    else if (r.top - p - m - bh >= 0) { top = r.top - p - m - bh; left = centreX; }
    else if (r.left - p - m - bw >= 0) { top = Math.min(Math.max(m, r.top), H - bh - m); left = r.left - p - m - bw; }
    else { top = H - bh - m; left = L - bw - m; }
    // Zone hors de l'écran (on a fait défiler la page) : la bulle reste visible.
    top = Math.min(Math.max(m, top), H - bh - m);
    Object.assign(bulle.style, { top: top + "px", left: left + "px" });
  }

  function amener(el) {
    if (el.closest(".tiroir")) return;
    defileA = performance.now();
    el.scrollIntoView({ block: el.offsetHeight > innerHeight * .6 ? "start" : "center", behavior: "smooth" });
  }

  /**
   * Amène la zone à l'écran quand elle apparaît, et encore pendant quelques secondes si la page, en finissant de se
   * remplir, l'a repoussée hors de l'écran ; ensuite on laisse la personne faire défiler. La bulle suit la zone.
   */
  function boucle() {
    cancelAnimationFrame(image);
    const tour = () => {
      if (!bulle) return;
      const e = etape();
      const el = zone(e);
      if (el && el !== zoneVue) {
        const premiereFois = zoneVue == null;
        zoneVue = el;
        if (premiereFois) {
          vueA = performance.now();
          amener(el);
          dessiner();   // textes qui attendaient les chiffres de la page
        }
      } else if (el && performance.now() - vueA < 4000 && performance.now() - defileA > 700) {
        const r = el.getBoundingClientRect();
        if (r.top > innerHeight || r.bottom < 0) amener(el);
      }
      if (e.fait && !attente && surPage(e) && e.fait()) {
        // Petit temps pour voir l'effet du geste avant de passer à la suite.
        attente = setTimeout(() => { attente = 0; if (etape() === e) aller(indice + 1); }, e.immediat ? 0 : 700);
      }
      placer();
      image = requestAnimationFrame(tour);
    };
    image = requestAnimationFrame(tour);
  }

  /* ---------- Points d'entrée ---------- */

  /** Bouton d'en-tête du tableau de bord, seulement si le bandeau « Par où commencer ? » (qui porte la visite) a été masqué. */
  function boutonEntete() {
    if (location.pathname !== "/") return;
    let masque = false;
    try { masque = localStorage.getItem("koob.guideMasque") === "1"; } catch (_) {}
    if (!masque) return;
    const header = document.querySelector("header");
    if (!header || header.querySelector(".bouton-visite")) return;
    const b = document.createElement("button");
    b.type = "button";
    b.className = "bouton-visite";
    b.textContent = "Visite guidée";
    b.title = "Démonstration pas à pas du tableau de bord (2 minutes)";
    b.onclick = () => lancer(COURTE);
    const presenter = document.getElementById("btnPresenter");
    if (presenter) presenter.before(b); else header.appendChild(b);
  }

  function demarrer() {
    style();
    boutonEntete();
    const params = new URLSearchParams(location.search);
    if (params.has("visite")) {
      const id = params.get("visite") || COURTE;
      params.delete("visite");
      const reste = params.toString();
      history.replaceState(null, "", location.pathname + (reste ? "?" + reste : "") + location.hash);
      lancer(VISITES[id] ? id : COURTE);
      return;
    }
    const enCours = lireEtat();
    if (enCours) lancer(enCours.id, enCours.i, true);
  }

  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", demarrer);
  else demarrer();

  window.koobVisite = { lancer, arreter, boutonEntete, VISITES };
})();
