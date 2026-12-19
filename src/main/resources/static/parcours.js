/*
 * Menus et parcours par profil. Chaque profil (direction, approvisionneur, logisticien…) a son menu, dans ses
 * mots, et un parcours pas à pas affiché sous l'en-tête. Le choix est gardé dans ce navigateur ; « Tous les
 * écrans » rend le menu complet. Aucun écran n'est caché : seul le chemin proposé change.
 */
(() => {
  const CLE_PROFIL = "koob.profil";
  const CLE_REPLIE = "koob.parcoursReplie";
  const TOUT = "tout";

  const PROFILS = [
    {
      id: "direction", titre: "Direction", detail: "DG, DAF, contrôle de gestion",
      question: "Combien d'argent dort dans les stocks, et que gagne-t-on à agir ?", pilotage: "direction",
      menu: [["Synthèse", "/"], ["Coût par famille", "/pilotage.html#direction"], ["Décisions", "/decisions.html"],
        ["Revue mensuelle", "/revue.html"], ["Plan d'actions", "/actions.html"], ["Maturité", "/maturite.html"], ["Présenter", "/presentation.html"],
        ["Méthode", "/methode.html"]],
      etapes: [
        ["Mesurer l'argent immobilisé", "/", "Stock, surstock et gain de trésorerie possible, en tête du tableau de bord."],
        ["Voir ce que coûte le stock", "/pilotage.html#direction", "Coût de possession famille par famille, lecture pour le comité de direction."],
        ["Arbitrer", "/decisions.html", "Les décisions proposées, leurs gains estimés, puis mesurés."],
        ["Préparer la revue mensuelle", "/revue.html", "Trois pages à imprimer : indicateurs, changements depuis l'import précédent, actions du mois."],
        ["Présenter au comité", "/presentation.html", "Une présentation prête à projeter, construite sur vos chiffres."],
        ["Situer l'entreprise", "/maturite.html", "Vingt affirmations, cinq minutes : la maturité par axe et les priorités, à refaire tous les six mois."],
      ],
    },
    {
      id: "supply", titre: "Responsable supply chain", detail: "politique de stock, manager appro",
      question: "Où est le surstock, quelle politique appliquer, et qui doit agir ?", pilotage: "manager",
      menu: [["Tableau de bord", "/"], ["Portefeuilles", "/pilotage.html#manager"], ["Échelonnement", "/echelonnement.html"], ["Décisions", "/decisions.html"],
        ["Rituels", "/rituels.html#quotidien"], ["Plan d'actions", "/actions.html"], ["Gemba", "/gemba.html"], ["Audit 5S", "/audit-5s.html"], ["Résolution A3", "/a3.html"], ["Revue mensuelle", "/revue.html"], ["Réseau", "/reseau.html"], ["Méthode", "/methode.html"]],
      etapes: [
        ["Repérer le surstock", "/#matrice", "Matrice ABC/XYZ : cliquez un segment pour filtrer les références."],
        ["Simuler une politique", "/#sTaux", "« Et si… ? » : taux de service, délais, coût de possession."],
        ["Comparer les portefeuilles", "/pilotage.html#manager", "Surstock, dormants et service, approvisionneur par approvisionneur."],
        ["Décider et suivre", "/decisions.html", "Consigner la décision, puis mesurer son effet au prochain import."],
        ["Appliquer dans l'ERP", "/#sectionTout", "Exporter vers Excel les paramètres cibles à saisir dans l'ERP."],
        ["Animer le point quotidien", "/rituels.html#quotidien", "Quinze minutes devant le tableau : ruptures, réceptions à relancer, actions dues."],
        ["Tenir la revue hebdomadaire", "/rituels.html#hebdomadaire", "Indicateurs, commandes, rééchelonnement et plan d'actions de la semaine."],
        ["Suivre le plan d'actions", "/actions.html", "Quoi, qui, pour quand : les actions décidées en réunion, jusqu'à leur clôture."],
        ["Résoudre un problème qui revient", "/a3.html", "Une feuille A3 : situation chiffrée, objectif, 5 pourquoi, contre-mesures suivies au plan d'actions, roue PDCA."],
        ["Tenir la revue mensuelle", "/revue.html", "La synthèse imprimable du mois, à commenter en réunion."],
      ],
    },
    {
      id: "appro", titre: "Approvisionneur", detail: "commandes du jour, fournisseurs",
      question: "Que dois-je commander, décaler ou ne plus commander aujourd'hui ?", pilotage: "appro",
      menu: [["Mes commandes", "/pilotage.html#appro"], ["Proposition", "/commandes.html"], ["Prévision", "/prevision.html"], ["Échelonnement", "/echelonnement.html"], ["Mes références", "/#sectionTout"],
        ["Fournisseurs", "/fournisseurs.html"], ["Point quotidien", "/rituels.html#quotidien"], ["Décisions", "/decisions.html"]],
      etapes: [
        ["Passer les commandes du jour", "/pilotage.html#appro", "Urgences, commandes groupées par fournisseur, réceptions à décaler."],
        ["Préparer le fichier pour l'ERP", "/commandes.html", "Quantités au minimum, au multiple et à la palette, commandes en cours déduites."],
        ["Rééchelonner les commandes en cours", "/echelonnement.html", "Échéances à décaler, réduire ou annuler sur les références en surstock."],
        ["Comprendre une référence", "/#corpsTop", "Ouvrez une référence : sa courbe de stock et le détail du calcul."],
        ["Recadrer les fournisseurs", "/fournisseurs.html", "Retards et délais réels mesurés sur les réceptions."],
        ["Mettre à jour l'ERP", "/#sectionTout", "Filtrer ses références et exporter les paramètres cibles."],
      ],
    },
    {
      id: "logistique", titre: "Logistique & atelier", detail: "magasin, bord de ligne, tournées",
      question: "Que mettre en bord de ligne, comment alimenter les postes, quelle place faut-il ?", pilotage: "atelier",
      menu: [["Implantation", "/#implantation"], ["Bord de ligne", "/pilotage.html#atelier"], ["Tournées", "/pilotage.html#cariste"],
        ["Cartes kanban", "/pilotage.html#operateur"], ["Surfaces", "/reseau.html#emplacements"]],
      etapes: [
        ["Choisir l'implantation", "/#implantation", "Magasin ou bord de ligne, référence par référence."],
        ["Régler les postes", "/pilotage.html#atelier", "Double bac, goulot, articles en bord de ligne par poste."],
        ["Organiser les tournées", "/pilotage.html#cariste", "Contenants à livrer à chaque tournée du cariste."],
        ["Imprimer les cartes kanban", "/pilotage.html#operateur", "Les cartes du poste, pour l'opérateur."],
        ["Dimensionner les surfaces", "/reseau.html#emplacements", "Positions palettes et m² au sol, par site."],
      ],
    },
    {
      id: "reseau", titre: "Schéma directeur", detail: "sites, mutualisation, scénarios",
      question: "Quel réseau de sites et de stocks pour demain ?",
      menu: [["Sites", "/reseau.html#sites"], ["Mutualisation", "/reseau.html#mutualisation"],
        ["Surfaces", "/reseau.html#emplacements"], ["Scénarios", "/reseau.html#scenarios"], ["Décisions", "/decisions.html"]],
      etapes: [
        ["Comparer les sites", "/reseau.html#sites", "Couverture, stock et transferts, site par site."],
        ["Mesurer la mutualisation", "/reseau.html#mutualisation", "Stock gagné si les références multi-sites partageaient un stock."],
        ["Chiffrer les surfaces", "/reseau.html#emplacements", "Positions palettes et m² nécessaires."],
        ["Bâtir des scénarios", "/reseau.html#scenarios", "Regroupements de sites, volumes projetés, investissements."],
        ["Décider", "/decisions.html", "Retenir un scénario et suivre sa mise en œuvre."],
      ],
    },
    {
      id: "donnees", titre: "Référent données", detail: "extractions ERP, mappings, contrôles",
      question: "Comment alimenter koob avec les données de l'ERP, et les vérifier ?",
      menu: [["Importer", "/import.html"], ["Qualité", "/qualite.html"], ["Réceptions", "/donnees.html#receptions"], ["Commandes ouvertes", "/donnees.html#commandes"], ["Organisation", "/donnees.html#organisation"],
        ["Mappings", "/donnees.html#mappings"], ["Cube", "/donnees.html#cube"], ["Méthode", "/methode.html"]],
      etapes: [
        ["Importer articles et mouvements", "/import.html", "Déposez les extractions, associez les colonnes, importez."],
        ["Lire la note de qualité", "/qualite.html", "Prix, stocks, délais, cohérence des mouvements : ce qu'il faut corriger dans l'ERP."],
        ["Ajouter les réceptions d'achat", "/donnees.html#receptions", "Pour mesurer les délais réels des fournisseurs."],
        ["Ajouter les commandes ouvertes", "/donnees.html#commandes", "Pour rééchelonner les commandes en cours."],
        ["Charger l'organisation", "/donnees.html#organisation", "Portefeuilles des approvisionneurs et postes de travail."],
        ["Contrôler dans le cube", "/donnees.html#cube", "Totaux par article, site, type et mois, à rapprocher de l'ERP."],
        ["Vérifier le résultat", "/", "Le tableau de bord sur vos données."],
      ],
    },
    {
      id: "consultant", titre: "Consultant", detail: "diagnostic des stocks d'un client",
      question: "Comment établir le diagnostic d'un client, du fichier ERP à la restitution ?", pilotage: "manager",
      menu: [["Importer", "/import.html"], ["Qualité", "/qualite.html"], ["Diagnostic", "/"], ["Fournisseurs", "/#fournisseurs"],
        ["Prospects", "/prospects.html"], ["Estimation", "/estimation.html"], ["Maturité", "/maturite.html"], ["Pré-diagnostic", "/prediagnostic.html"], ["Compte rendu de démo", "/demo.html"], ["Proposition", "/proposition.html"], ["Lettre de mission", "/lettre-mission.html"], ["Réseau", "/reseau.html"], ["Décisions", "/decisions.html"], ["Rituels", "/rituels.html#quotidien"], ["Gemba", "/gemba.html"], ["Résolution A3", "/a3.html"], ["Suivi", "/suivi.html"], ["Portefeuille", "/portefeuille.html"], ["Restitution", "/presentation.html"],
        ["Méthode", "/methode.html"]],
      etapes: [
        ["Suivre les prospects", "/prospects.html", "De la prise de contact à la signature : étape de chaque entreprise, relances à faire, montant en jeu et taux de transformation."],
        ["Estimer le potentiel", "/estimation.html", "Cinq chiffres connus du dirigeant, sans extraction : un ordre de grandeur de la trésorerie à récupérer et un texte d'accroche."],
        ["Faire remplir l'auto-évaluation", "/maturite.html", "Vingt affirmations notées par le dirigeant, sur place ou à distance (questionnaire envoyé par e-mail) : maturité par axe et priorités déclarées."],
        ["Charger les extractions du client", "/import.html", "Articles et mouvements de l'ERP ; le mapping s'enregistre pour les imports suivants."],
        ["Noter la qualité des données", "/qualite.html", "Anomalies qui faussent les chiffres, et liste à corriger dans l'ERP du client."],
        ["Contrôler les données", "/donnees.html#cube", "Totaux par site, type et mois, à rapprocher de l'ERP avec le client."],
        ["Poser le diagnostic", "/#matrice", "Surstock, dormants et ruptures, segment par segment (matrice ABC/XYZ)."],
        ["Mesurer les fournisseurs", "/#fournisseurs", "Retards et délais réels : souvent la vraie cause du surstock."],
        ["Chiffrer les leviers", "/#sTaux", "« Et si… ? » et scénarios : trésorerie libérée et gain annuel par politique."],
        ["Remettre le pré-diagnostic", "/prediagnostic.html", "Une page à laisser au dirigeant : chiffres clés, constats, maturité et ordre du jour de la démonstration."],
        ["Bâtir le plan d'actions", "/decisions.html", "Décisions proposées, gains estimés, puis mesurés au prochain import."],
        ["Envoyer le compte rendu de démonstration", "/demo.html", "Le jour même : chiffres vus sur ses données, réactions, priorités et suite convenue, en un e-mail prêt à envoyer ; le prospect avance d'une étape."],
        ["Restituer au comité", "/presentation.html", "La présentation construite sur les chiffres du client."],
        ["Proposer l'accompagnement", "/proposition.html", "Deux pages à remettre : prestations choisies d'après les priorités, investissement et retour sur investissement."],
        ["Faire signer la lettre de mission", "/lettre-mission.html", "La proposition acceptée devient le document à signer : parties, prestations, durée, honoraires et échéancier, clauses sur les données et la résiliation."],
        ["Remettre le rapport", "/rapport.html", "Le diagnostic en PDF, à laisser au client : synthèse, priorités, plan d'actions."],
        ["Installer les rituels", "/rituels.html#quotidien", "Point quotidien et revue hebdomadaire nourris par les données, plan d'actions partagé."],
        ["Mener le gemba walk", "/gemba.html", "Une tournée terrain préparée par les données : compter le stock des articles signalés, observer, et faire de chaque constat une action du plan."],
        ["Mener l'audit 5S du bord de ligne", "/audit-5s.html", "Pendant le gemba walk : vingt critères notés par zone, constat et photo ; l'audit suivant montre l'avant/après, les critères faibles vont au plan d'actions."],
        ["Coacher la résolution de problèmes", "/a3.html", "Une feuille A3 par problème qui revient : 5 pourquoi jusqu'à la cause racine, contre-mesures au plan d'actions, vérification puis standard."],
        ["Suivre l'accompagnement chaque mois", "/suivi.html", "Objectifs fixés au départ, trajectoire mesurée à chaque import du client, compte rendu de la revue à remettre au dirigeant."],
        ["Tenir le portefeuille clients", "/portefeuille.html", "Tous les accompagnements en un tableau : revues à tenir, renouvellements à préparer, données à redemander, revenu mensuel récurrent."],
        ["Montrer un cas client anonymisé", "/cas-client.html", "Le résultat d'un accompagnement sur une page, sans le nom du client : secteur, taille, chiffres arrondis, à montrer au prochain prospect."],
      ],
    },
  ];

  const MENU_COMPLET = [["Tableau de bord", "/"], ["Pilotage", "/pilotage.html"], ["Décisions", "/decisions.html"],
    ["Plan d'actions", "/actions.html"], ["Gemba walk", "/gemba.html"], ["Résolution A3", "/a3.html"], ["Suivi d'accompagnement", "/suivi.html"], ["Maturité", "/maturite.html"],
    ["Réseau & SDLI", "/reseau.html"], ["Importer", "/import.html"], ["Qualité", "/qualite.html"],
    ["Données & mappings", "/donnees.html"],
    ["Méthode", "/methode.html"]];

  const lire = cle => { try { return localStorage.getItem(cle); } catch (_) { return null; } };
  const ecrire = (cle, v) => { try { v == null ? localStorage.removeItem(cle) : localStorage.setItem(cle, v); } catch (_) {} };
  const esc = s => String(s ?? "").replace(/[&<>"]/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c]));

  /** Secteur de l'exemple de démonstration : vocabulaire des articles, fournisseurs, postes et entreprise. */
  const CLE_SECTEUR = "koob.secteurExemple";
  const SECTEURS = [["mecanique", "Mécanique de précision"], ["agroalimentaire", "Agroalimentaire, plats cuisinés"],
    ["negoce", "Négoce de matériel électrique et de chauffage"], ["btp", "Bâtiment, gros et second œuvre"]];
  const secteurDemo = () => { const s = lire(CLE_SECTEUR); return SECTEURS.some(x => x[0] === s) ? s : "mecanique"; };
  const choixSecteur = () => `<select data-secteur aria-label="Secteur de l'exemple" title="Vocabulaire de l'exemple : articles, fournisseurs, postes. Les chiffres restent les mêmes.">${
    SECTEURS.map(([id, libelle]) => `<option value="${id}"${id === secteurDemo() ? " selected" : ""}>${esc(libelle)}</option>`).join("")}</select>`;
  // Tout menu déroulant « data-secteur » de la page retient le secteur choisi.
  document.addEventListener("change", e => {
    if (!e.target.matches?.("select[data-secteur]")) return;
    ecrire(CLE_SECTEUR, e.target.value);
    document.querySelectorAll("select[data-secteur]").forEach(s => { s.value = e.target.value; });
  });
  const profil = () => PROFILS.find(p => p.id === lire(CLE_PROFIL)) || null;
  const choisi = () => lire(CLE_PROFIL) != null;

  // Pilotage sans vue précisée : celle du profil (lu par la page après ce script).
  const p0 = profil();
  if (p0?.pilotage && location.pathname === "/pilotage.html" && !location.hash) {
    history.replaceState(null, "", "#" + p0.pilotage);
  }

  /** Lien correspondant à l'adresse courante : même page, et même ancre s'il y en a une. */
  function rang(href) {
    const u = new URL(href, location.origin);
    if (u.pathname !== location.pathname) return 0;
    if (!u.hash) return 1;
    return u.hash === location.hash ? 2 : 0;
  }
  function courant(liens) {
    let meilleur = -1, score = 0;
    liens.forEach(([, href], i) => { const r = rang(href); if (r > score) { score = r; meilleur = i; } });
    return meilleur;
  }

  function style() {
    const s = document.createElement("style");
    s.textContent = `
.profil-bouton { border: 1px solid var(--trait, #e3e6eb); background: var(--carte, #fff); color: var(--texte, #16181d); border-radius: 8px; padding: 6px 10px; font: inherit; font-size: 13px; cursor: pointer; white-space: nowrap; }
.profil-bouton b { font-weight: 600; }
.entete-parcours nav a { text-decoration: none; color: var(--doux, #5d6470); padding: 6px 12px; border-radius: 8px; }
.entete-parcours nav a.actif { background: var(--accent-doux, #e8eeff); color: var(--accent, #2f5bea); font-weight: 600; }
.parcours { display: flex; flex-wrap: wrap; align-items: center; gap: 6px 10px; padding: 8px 32px; background: var(--fond, #f4f5f7); border-bottom: 1px solid var(--trait, #e3e6eb); font-size: 13px; }
.parcours .titre { font-weight: 600; margin-right: 4px; }
.parcours a.etape { color: var(--texte, #16181d); text-decoration: none; padding: 3px 8px; border-radius: 6px; }
.parcours a.etape:hover { background: var(--accent-doux, #e8eeff); }
.parcours a.etape.fait { color: var(--doux, #5d6470); }
.parcours a.etape.actif { background: var(--accent, #2f5bea); color: var(--carte, #fff); }
.parcours .aide { flex-basis: 100%; color: var(--doux, #5d6470); }
.parcours .suivant { margin-left: auto; color: var(--accent, #2f5bea); font-weight: 600; text-decoration: none; white-space: nowrap; }
.parcours button { border: 0; background: transparent; color: var(--doux, #5d6470); font-size: 16px; cursor: pointer; padding: 0 4px; }
.parcours button.visite { font-size: 13px; font-weight: 600; color: var(--carte, #fff); background: var(--accent, #2f5bea); border-radius: 6px; padding: 3px 10px; }
.profils { padding: 18px 32px; background: var(--fond, #f4f5f7); border-bottom: 1px solid var(--trait, #e3e6eb); }
.profils h2 { margin: 0 0 4px; font-size: 17px; }
.profils p { margin: 0 0 12px; color: var(--doux, #5d6470); font-size: 13px; }
.profils .grille { display: grid; grid-template-columns: repeat(auto-fill, minmax(220px, 1fr)); gap: 10px; }
.profils .grille button { text-align: left; border: 1px solid var(--trait, #e3e6eb); background: var(--carte, #fff); color: var(--texte, #16181d); border-radius: 10px; padding: 10px 12px; font: inherit; cursor: pointer; }
.profils .grille button:hover, .profils .grille button.actif { border-color: var(--accent, #2f5bea); box-shadow: 0 0 0 2px var(--accent-doux, #e8eeff); }
.profils .grille b { display: block; font-size: 14px; }
.profils .grille span { display: block; color: var(--doux, #5d6470); font-size: 12px; margin-top: 2px; }
.profils .grille i { display: block; color: var(--accent, #2f5bea); font-size: 12px; font-style: normal; margin-top: 6px; }
.profils .bas { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 14px; margin-top: 10px; font-size: 13px; }
.profils .bas a { color: var(--accent, #2f5bea); cursor: pointer; }
.profils .bas select { font: inherit; font-size: 13px; padding: 2px 4px; border: 1px solid var(--trait, #e3e6eb); border-radius: 6px; background: var(--carte, #fff); color: inherit; max-width: 100%; }
section, .carte, details, [id] { scroll-margin-top: var(--marge-parcours, 12px); }
.cible-parcours { outline: 3px solid var(--accent, #2f5bea); outline-offset: 4px; border-radius: 6px; transition: outline-color 1.5s; }
@media print { .parcours, .profils, .profil-bouton { display: none !important; } }`;
    document.head.appendChild(s);
  }

  function menu(header) {
    const nav = header.querySelector("nav");
    if (!nav) return;
    const p = profil();
    const liens = p ? p.menu : MENU_COMPLET;
    const actif = courant(liens);
    nav.innerHTML = liens.map(([libelle, href], i) =>
      `<a href="${href}"${i === actif ? ' class="actif"' : ""}>${esc(libelle)}</a>`).join("");
  }

  function bouton(header) {
    const b = document.createElement("button");
    b.className = "profil-bouton";
    b.type = "button";
    const p = profil();
    b.innerHTML = p ? `Profil : <b>${esc(p.titre)}</b> ▾` : "Choisir mon profil ▾";
    b.title = "Changer de profil : menu et parcours adaptés à votre métier";
    b.onclick = () => basculerChoix(header);
    const nav = header.querySelector("nav");
    if (nav) nav.after(b); else header.appendChild(b);
  }

  function basculerChoix(header) {
    const ouvert = document.querySelector(".profils");
    if (ouvert) { ouvert.remove(); return; }
    const actuel = lire(CLE_PROFIL);
    const bloc = document.createElement("section");
    bloc.className = "profils";
    bloc.innerHTML = `<h2>Qui êtes-vous ?</h2>
      <p>koob adapte son menu et vous propose un parcours pas à pas. Vous pourrez changer à tout moment.</p>
      <div class="grille">${PROFILS.map(p => `<button type="button" data-profil="${p.id}" class="${p.id === actuel ? "actif" : ""}">
        <b>${esc(p.titre)}</b><span>${esc(p.detail)}</span><i>${esc(p.question)}</i></button>`).join("")}</div>
      <div class="bas"><a data-profil="${TOUT}">Voir tous les écrans, sans parcours</a>
        ${choisi() ? "" : `<a data-fermer>Plus tard</a>`}
        <a data-reinitialiser title="Recharger l'exemple et effacer scénarios, décisions et réglages">↺ Remettre la démo à zéro</a>
        <a data-langue title="${window.koobI18n?.langue === "en" ? "Afficher koob en français" : "Show koob in English"}">${window.koobI18n?.langue === "en" ? "🌐 Français" : "🌐 English"}</a>
        <a href="${esc(window.koobVersion?.codeSource?.() ?? "https://github.com/freaka2/koob")}" data-code-source target="_blank" rel="noopener" title="koob est un logiciel libre (licence AGPL-3.0) : code source, signalement de problèmes, contributions">Code source (AGPL)</a>
        ${window.koobVersion?.reglage() ?? ""}
        <span class="secteur-demo"><span>Exemple :</span> ${choixSecteur()}</span></div>`;
    bloc.onclick = e => {
      if (e.target.closest("[data-reinitialiser]")) { reinitialiserDemo(); return; }
      if (e.target.closest("[data-langue]")) { window.koobI18n?.changer(window.koobI18n.langue === "en" ? "fr" : "en"); return; }
      const cible = e.target.closest("[data-profil],[data-fermer]");
      if (!cible) return;
      if (cible.hasAttribute("data-fermer")) { ecrire(CLE_PROFIL, TOUT); bloc.remove(); installer(); return; }
      const id = cible.dataset.profil;
      ecrire(CLE_PROFIL, id);
      ecrire(CLE_REPLIE, null);
      const p = PROFILS.find(x => x.id === id);
      // Le parcours commence à sa première étape, sauf si la page courante en fait déjà partie.
      if (p && courant(p.etapes) < 0) location.href = p.etapes[0][1];
      else location.reload();
    };
    (document.querySelector(".parcours") || header).after(bloc);
  }

  /**
   * Clés du navigateur gardées à la remise à zéro : l'accès à l'espace (version hébergée) et à l'administration, le
   * choix d'être prévenu des nouvelles versions, et ce qui appartient au consultant plutôt qu'à la démonstration
   * (prospects, portefeuille, identité, cas clients, comptes rendus de démonstration, lettre de mission) : ces données
   * n'existent que dans ce navigateur.
   */
  const CLES_GARDEES = ["koob.secteurExemple", "koob.acces", "koob.pseudo", "koob.admin", "koob.langue", "koob.versionAuto", "koob.versionVue", "koob.versionIgnoree",
    "koob.prospects", "koob.portefeuille", "koob.consultant", "koob.casClient", "koob.demo", "koob.lettreMission"];

  /**
   * Remet la démonstration à zéro, entre deux rendez-vous : le serveur supprime scénarios et décisions et recharge
   * l'exemple ; le navigateur oublie les réglages, le profil et la visite en cours. Retour au tableau de bord.
   */
  async function reinitialiserDemo() {
    const francais = SECTEURS.find(x => x[0] === secteurDemo())[1];
    const libelle = window.koobI18n?.t(francais) ?? francais;
    if (!confirm("Remettre la démo à zéro ?\n\nL'exemple « " + libelle + " » est rechargé (articles, mouvements, réceptions, commandes, "
      + "organisation) ; les scénarios, les décisions, les notes, les fiches A3 et le suivi d'accompagnement sont supprimés, le plan "
      + "d'actions et les auto-évaluations reviennent à ceux de l'exemple ; les réglages, le profil et les choix faits dans ce navigateur "
      + "sont oubliés. Les mappings, les prospects et le portefeuille sont gardés.")) return false;
    const r = await fetch(urlExemple("/api/imports/exemple/reinitialiser"), { method: "POST" });
    if (!r.ok) {
      let msg = r.status + " " + r.statusText;
      try { const j = await r.json(); msg = j.detail || msg; } catch (_) {}
      alert("Remise à zéro impossible : " + msg);
      return false;
    }
    try {
      Object.keys(localStorage).filter(k => k.startsWith("koob.") && !CLES_GARDEES.includes(k))
        .forEach(k => localStorage.removeItem(k));
      Object.keys(sessionStorage).filter(k => k.startsWith("koob.")).forEach(k => sessionStorage.removeItem(k));
    } catch (_) {}
    location.href = "/";
    return true;
  }
  /** Adresse de chargement de l'exemple, dans le secteur choisi. */
  function urlExemple(base = "/api/imports/exemple") { return base + "?secteur=" + encodeURIComponent(secteurDemo()); }
  window.koobDemo = { reinitialiser: reinitialiserDemo, urlExemple, choixSecteur };

  function bandeau(header) {
    const p = profil();
    if (!p) return;
    const i = courant(p.etapes);
    const bloc = document.createElement("nav");
    bloc.className = "parcours";
    bloc.setAttribute("aria-label", "Parcours " + p.titre);
    if (lire(CLE_REPLIE) === p.id && i < 0) {
      bloc.innerHTML = `<span class="titre">Parcours ${esc(p.titre)}</span>
        <a class="etape" href="${p.etapes[0][1]}">Reprendre</a>`;
    } else {
      const suivante = p.etapes[i + 1];
      bloc.innerHTML = `<span class="titre">Parcours ${esc(p.titre)}</span>
        ${p.etapes.map(([titre, href], k) => `<a class="etape${k === i ? " actif" : k < i ? " fait" : ""}" href="${href}"><span>${"①②③④⑤⑥⑦⑧⑨⑩⑪⑫⑬⑭⑮"[k]}</span> <span>${esc(titre)}</span></a>`).join("")}
        ${suivante ? `<a class="suivant" href="${suivante[1]}">Étape suivante : ${esc(suivante[0])} →</a>`
          : i >= 0 ? `<span class="suivant">Parcours terminé ✓</span>` : ""}
        <button type="button" class="visite" title="Démonstration pas à pas des écrans de ce parcours">▶ Visite guidée</button>
        <button type="button" class="replier" title="Replier le parcours">×</button>
        ${i >= 0 ? `<div class="aide">${esc(p.etapes[i][2])}</div>` : ""}`;
      bloc.querySelector(".replier").onclick = () => { ecrire(CLE_REPLIE, p.id); bloc.remove(); };
      bloc.querySelector(".visite").onclick = () => window.koobVisite?.lancer(p.id);
    }
    header.after(bloc);
  }

  /** Ancre d'une étape : l'élément peut n'apparaître qu'une fois la page calculée. */
  function viser() {
    const id = decodeURIComponent(location.hash.slice(1));
    if (!id || location.pathname === "/pilotage.html") return;
    let essais = 0;
    const chercher = () => {
      const el = document.getElementById(id);
      if (!el) { if (++essais < 60) setTimeout(chercher, 250); return; }
      const zone = el.closest("section, .carte, details") || el;
      if (zone.tagName === "DETAILS") zone.open = true;
      // La page finit parfois de se dessiner au-dessus de la cible : on recale une fois.
      const aller = () => zone.scrollIntoView({ block: "start" });
      aller();
      setTimeout(aller, 600);
      zone.classList.add("cible-parcours");
      setTimeout(() => zone.classList.remove("cible-parcours"), 2500);
    };
    chercher();
  }

  /** Page sans en-tête (Données) : un en-tête minimal pour porter le menu et le parcours. */
  function entete() {
    let header = document.querySelector("header");
    if (header) return header;
    header = document.createElement("header");
    header.className = "entete-parcours";
    header.style.cssText = "display:flex;align-items:center;gap:24px;padding:14px 32px;border-bottom:1px solid var(--trait, #e3e6eb);background:var(--carte, #fff)";
    header.innerHTML = `<a href="/" style="font-weight:800;font-size:20px;color:inherit;text-decoration:none">koob<span style="color:var(--accent, #2f5bea)">.</span></a><nav style="display:flex;gap:4px;flex-wrap:wrap"></nav>`;
    document.body.prepend(header);
    return header;
  }

  /** L'en-tête reste collé en haut de l'écran : les ancres s'arrêtent juste en dessous. */
  function marge(header) {
    const haut = getComputedStyle(header).position === "sticky" ? header.offsetHeight : 0;
    document.documentElement.style.setProperty("--marge-parcours", haut + 12 + "px");
  }

  function installer() {
    document.querySelectorAll(".parcours, .profils, .profil-bouton").forEach(e => e.remove());
    const header = entete();
    marge(header);
    if (!header.querySelector("nav")) return;
    menu(header);
    bouton(header);
    bandeau(header);
    // Première visite du tableau de bord : on demande le profil.
    if (!choisi() && location.pathname === "/") basculerChoix(header);
  }

  /** Visites guidées par profil : visite.js doit être là sur chaque écran qu'elles traversent. */
  function chargerVisite() {
    if (window.koobVisite || document.querySelector('script[src="/visite.js"]')) return;
    const s = document.createElement("script");
    s.src = "/visite.js";
    document.head.appendChild(s);
  }

  /** Nouvelle version disponible (application de bureau) : version.js, sur chaque écran du parcours. */
  function chargerVersion() {
    if (window.koobVersion || document.querySelector('script[src="/version.js"]')) return;
    const s = document.createElement("script");
    s.src = "/version.js";
    document.head.appendChild(s);
  }

  function demarrer() {
    if (document.body.dataset.sansParcours != null) return;
    chargerVisite();
    chargerVersion();
    style();
    installer();
    viser();
    window.addEventListener("hashchange", () => { installer(); viser(); });
    // La hauteur de l'en-tête change quand la page se remplit (période, boutons) ou que la fenêtre change.
    const h = document.querySelector("header");
    if (h && window.ResizeObserver) new ResizeObserver(() => marge(h)).observe(h);
  }

  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", demarrer);
  else demarrer();

  window.koobParcours = { PROFILS, profil };
})();
