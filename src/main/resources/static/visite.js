/*
 * Visite guidée du tableau de bord (2 minutes), pour une démonstration : chaque étape éclaire une zone de la page et
 * dit quoi regarder ou quoi faire, avec les chiffres de l'analyse affichée. Les étapes « à faire » attendent le geste
 * (clic dans la matrice, curseur bougé…) puis avancent seules ; « Passer » reste toujours possible.
 *
 * Lancement : bandeau « Par où commencer ? » (ou en-tête quand ce bandeau est masqué), bouton de la page d'accueil
 * vide (qui charge l'exemple), ou lien /?visite (à envoyer avant un rendez-vous). L'étape en cours est gardée pour l'onglet (sessionStorage) : un
 * rechargement reprend la visite où elle en était.
 *
 * Le tableau de bord se redessine entièrement à chaque recalcul : les cibles sont donc cherchées par sélecteur à
 * chaque image, jamais gardées.
 */
(() => {
  const CLE = "koob.visite";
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
  /** Analyse affichée par le tableau de bord (variable globale de index.html), ou null tant qu'elle n'est pas là. */
  const analyse = () => (typeof resultat !== "undefined" && resultat && resultat.synthese ? resultat : null);
  const tiroirOuvert = () => !!$("#tiroirArticle.ouvert");
  const fermerFiche = () => { if (typeof fermerTiroirs === "function" && tiroirOuvert()) fermerTiroirs(); };

  /** Ce qui a été vu pendant la visite, pour les étapes qui comparent avant / après. */
  const memo = {};

  /** Segment qui porte le plus de surstock : c'est la case à montrer en premier. */
  function segmentPrincipal() {
    const r = analyse();
    if (!r || !r.matrice?.length) return null;
    return r.matrice.reduce((m, c) => (c.surstockValeur > m.surstockValeur ? c : m));
  }

  /*
   * Une étape : cible (sélecteur de la zone éclairée), titre, texte (fonction : lu au moment de l'afficher),
   * et pour une étape « à faire » : fait() qui dit si le geste a eu lieu. avant() prépare la page en entrant dans
   * l'étape ; quitter() la range en sortant.
   */
  const ETAPES = [
    {
      cible: "#btnExemple",
      titre: "Charger l'exemple",
      texte: () => $("#btnExemple")
        ? "Une extraction SAP fournie avec koob : un an de mouvements de stock. <b>Cliquez « Charger l'exemple SAP »</b>."
        : "Chargement de l'analyse…",
      fait: () => !!analyse(),
      // Analyse déjà affichée : l'étape est franchie sans délai.
      immediat: true,
    },
    {
      cible: ".hero .principal",
      titre: "L'argent qui dort",
      texte: () => {
        const s = analyse().synthese;
        const part = s.valeurStockActuel ? s.surstockValeur / s.valeurStockActuel : 0;
        return `<b>${euros(s.surstockValeur)}</b> de stock au-delà du besoin, soit <b>${fmt0.format(part * 100)} %</b> du stock, `
          + `sur ${s.nbArticlesEnSurstock} références. Ce surstock coûte <b>${euros(s.economieSurstockAn)} par an</b> `
          + "(capital immobilisé, place, assurance, obsolescence).";
      },
    },
    {
      cible: ".kpis",
      titre: "Ce que l'on gagne à agir",
      texte: () => {
        const s = analyse().synthese;
        return `Avec les paramètres cibles : <b>${euros(s.tresorerieLiberee)}</b> de trésorerie libérée en une fois, `
          + `puis <b>${euros(s.gainAnnuel)} par an</b>. ${s.nbAModifier} références sur ${s.nbArticles} sont à reparamétrer dans l'ERP.`;
      },
    },
    {
      cible: "#matrice",
      titre: "Où est le surstock ?",
      avant: () => { memo.segment = segmentPrincipal(); },
      texte: () => {
        const c = memo.segment;
        const conseil = c ? `La case la plus foncée, <b>${esc(c.classeAbc + c.classeXyz)}</b>, en porte <b>${euros(c.surstockValeur)}</b>. ` : "";
        return "Chaque case croise la valeur consommée (A, B, C) et la régularité de la demande (X, Y, Z), "
          + `avec sa politique de stock. ${conseil}<b>Cliquez une case</b> pour filtrer les références.`;
      },
      fait: () => !!$("#matrice .cellule.choisie"),
    },
    {
      cible: "#corpsTop",
      zone: "section",
      titre: "Les références à traiter",
      texte: () => {
        const seg = $("#matrice .cellule.choisie")?.dataset.seg;
        return `${seg ? `Les références du segment <b>${esc(seg)}</b>` : "Les références"}, classées par surstock : `
          + "paramètres actuels de l'ERP → paramètres cibles. <b>Cliquez la première ligne</b> pour ouvrir sa fiche.";
      },
      fait: tiroirOuvert,
    },
    {
      cible: "#tiroirArticle",
      titre: "Une référence à la loupe",
      texte: () => "La courbe compare le <b>stock réel</b> (gris) au stock <b>simulé jour par jour</b> avec les paramètres "
        + "cibles (bleu), sur la vraie consommation. Plus bas : le détail de chaque formule, pour vérifier à la main.",
      avant: () => { if (!tiroirOuvert()) $("#corpsTop tr[data-i]")?.click(); },
      quitter: fermerFiche,
    },
    {
      cible: ".simulateur",
      titre: "Et si… ?",
      avant: () => { memo.resultatAvant = analyse(); memo.surstockAvant = memo.resultatAvant?.synthese.surstockValeur; },
      texte: () => "Les hypothèses se discutent en séance : coût du capital, coût d'une commande, taux de service visé. "
        + "<b>Bougez un curseur</b> : toute l'analyse est recalculée.",
      // Chaque recalcul remplace l'analyse affichée.
      fait: () => !!analyse() && analyse() !== memo.resultatAvant,
    },
    {
      cible: ".hero",
      titre: "Le chiffre a bougé",
      texte: () => {
        const avant = memo.surstockAvant, apres = analyse().synthese.surstockValeur;
        const ecart = avant == null ? 0 : apres - avant;
        const sens = Math.abs(ecart) < 1 ? "est inchangé" : `passe de <b>${euros(avant)}</b> à <b>${euros(apres)}</b>`;
        return `Le surstock ${sens}. Chaque réglage peut être enregistré comme <b>scénario</b>, pour comparer `
          + "plusieurs politiques côte à côte.";
      },
    },
    {
      cible: "#btnExport",
      titre: "Passer à l'action",
      texte: () => "L'export donne, référence par référence, les paramètres cibles à saisir dans l'ERP "
        + "(lot, stock de sécurité, point de commande), avec les grandeurs intermédiaires de chaque calcul.",
    },
    {
      titre: "C'est tout : 2 minutes",
      texte: () => "Vous avez vu le surstock, où il se trouve, une référence en détail, l'effet d'une hypothèse et "
        + "l'export vers l'ERP. Avec vos propres extractions, koob refait la même analyse en quelques minutes.",
      fin: true,
    },
  ];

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
.visite-bulle .boutons a { text-decoration: none; border-radius: 8px; padding: 7px 14px; border: 1px solid var(--trait, #e3e6eb); color: inherit; }
.visite-bulle .boutons a.primaire { background: var(--accent, #2f5bea); border-color: var(--accent, #2f5bea); color: #fff; font-weight: 600; }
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

  let halo, bulle, indice = -1, image = 0, attente = 0, zoneVue = null;

  const lireIndice = () => { try { const v = sessionStorage.getItem(CLE); return v == null ? -1 : +v; } catch (_) { return -1; } };
  const ecrireIndice = i => { try { i < 0 ? sessionStorage.removeItem(CLE) : sessionStorage.setItem(CLE, String(i)); } catch (_) {} };

  /** Zone éclairée de l'étape : l'élément visé, ou son conteneur (section) quand l'étape le demande. */
  function zone(etape) {
    if (!etape.cible) return null;
    const el = $(etape.cible);
    if (!el) return null;
    return etape.zone ? el.closest(etape.zone) || el : el;
  }

  function lancer(depuis = 0) {
    document.querySelector(".profils")?.remove();   // choix du profil : il attendra la fin de la visite
    if (!halo) {
      halo = document.createElement("div");
      halo.className = "visite-halo";
      bulle = document.createElement("div");
      bulle.className = "visite-bulle";
      bulle.setAttribute("role", "dialog");
      bulle.setAttribute("aria-live", "polite");
      bulle.setAttribute("aria-label", "Visite guidée");
      document.body.append(halo, bulle);
      bulle.addEventListener("click", clicBulle);
      document.addEventListener("keydown", clavier);
      window.addEventListener("resize", placer);
      window.addEventListener("scroll", placer, { passive: true });
    }
    aller(depuis);
    boucle();
  }

  function arreter() {
    const etape = ETAPES[indice];
    if (etape?.quitter) etape.quitter();
    cancelAnimationFrame(image);
    clearTimeout(attente);
    halo?.remove(); bulle?.remove();
    halo = bulle = null;
    indice = -1; zoneVue = null;
    ecrireIndice(-1);
    document.removeEventListener("keydown", clavier);
    window.removeEventListener("resize", placer);
    window.removeEventListener("scroll", placer);
  }

  /** Va à l'étape i (en sautant celles déjà acquises), sans dépasser la dernière. */
  function aller(i) {
    const ancienne = ETAPES[indice];
    if (ancienne?.quitter && i !== indice) ancienne.quitter();
    // Une fois l'exemple chargé, la première étape n'a plus lieu d'être : on n'y revient pas.
    indice = Math.max(premiere(), Math.min(ETAPES.length - 1, i));
    ecrireIndice(indice);
    clearTimeout(attente);
    attente = 0;
    zoneVue = null;
    ETAPES[indice].avant?.();
    dessiner();
  }
  const premiere = () => (analyse() ? 1 : 0);

  /** Contenu de la bulle ; les textes lisent l'analyse affichée, attendue si elle n'est pas encore là. */
  function dessiner() {
    const etape = ETAPES[indice];
    let texte;
    try { texte = etape.texte(); } catch (_) { texte = "Chargement de l'analyse…"; }
    const p = premiere(), total = ETAPES.length - p;
    bulle.innerHTML = `
      <div class="compteur">${etape.fin ? "Visite terminée" : `Étape ${indice - p + 1} / ${total - 1}`}</div>
      <h3>${esc(etape.titre)}</h3>
      <p>${texte}</p>
      ${etape.fait && !etape.fin ? `<div class="attente">À vous : faites le geste, la visite continue seule</div>` : ""}
      <div class="progression"><i style="width:${100 * (indice - p + 1) / total}%"></i></div>
      <div class="boutons">
        ${etape.fin
          ? `<button type="button" class="quitter" data-action="recommencer">Recommencer</button>
             <a href="/presentation.html" data-action="fermer">▶ Présenter</a>
             <a class="primaire" href="/import.html" data-action="fermer">Importer mes extractions</a>`
          : `<button type="button" class="quitter" data-action="fermer">Quitter</button>
             ${indice > p ? `<button type="button" data-action="precedent">‹ Précédent</button>` : ""}
             <button type="button" class="${etape.fait ? "" : "primaire"}" data-action="suivant">${etape.fait ? "Passer" : "Suivant ›"}</button>`}
      </div>`;
    placer();
    bulle.querySelector(".primaire, [data-action=suivant]")?.focus({ preventScroll: true });
  }

  function clicBulle(e) {
    const b = e.target.closest("[data-action]");
    if (!b) return;
    const action = b.dataset.action;
    if (action === "suivant") aller(indice + 1);
    else if (action === "precedent") aller(indice - 1);
    else if (action === "recommencer") aller(0);
    else if (action === "fermer") arreter();
  }

  function clavier(e) {
    if (!bulle) return;
    const champ = e.target.closest?.("input, select, textarea");
    if (e.key === "Escape" && !tiroirOuvert()) arreter();
    else if (e.key === "ArrowRight" && !champ && !ETAPES[indice].fin) aller(indice + 1);
    else if (e.key === "ArrowLeft" && !champ && indice > premiere()) aller(indice - 1);
  }

  /** Halo autour de la zone, bulle à côté : dessous, dessus, à gauche, sinon en bas de l'écran. */
  function placer() {
    if (!bulle) return;
    const el = zone(ETAPES[indice]);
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
    Object.assign(bulle.style, { top: top + "px", left: left + "px" });
  }

  /** Amène la zone à l'écran une fois par étape (quand elle apparaît), puis suit ses déplacements. */
  function boucle() {
    cancelAnimationFrame(image);
    const tour = () => {
      if (!bulle) return;
      const etape = ETAPES[indice];
      const el = zone(etape);
      if (el && el !== zoneVue) {
        const premiere = zoneVue == null;
        zoneVue = el;
        if (premiere) {
          if (!el.closest(".tiroir")) el.scrollIntoView({ block: el.offsetHeight > innerHeight * .6 ? "start" : "center", behavior: "smooth" });
          dessiner();   // textes qui attendaient l'analyse
        }
      }
      if (etape.fait && !attente && etape.fait()) {
        // Petit temps pour voir l'effet du geste avant de passer à la suite.
        attente = setTimeout(() => { attente = 0; if (ETAPES[indice] === etape) aller(indice + 1); }, etape.immediat ? 0 : 700);
      }
      placer();
      image = requestAnimationFrame(tour);
    };
    image = requestAnimationFrame(tour);
  }

  /* ---------- Points d'entrée ---------- */

  /** Bouton d'en-tête, seulement si le bandeau « Par où commencer ? » (qui porte la visite) a été masqué. */
  function boutonEntete() {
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
    b.onclick = () => lancer(0);
    const presenter = document.getElementById("btnPresenter");
    if (presenter) presenter.before(b); else header.appendChild(b);
  }

  function demarrer() {
    style();
    boutonEntete();
    const demande = new URLSearchParams(location.search).has("visite");
    if (demande) history.replaceState(null, "", location.pathname + location.hash);
    const enCours = lireIndice();
    if (demande) lancer(0);
    else if (enCours >= 0) lancer(enCours);
  }

  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", demarrer);
  else demarrer();

  window.koobVisite = { lancer, arreter, boutonEntete, ETAPES };
})();
