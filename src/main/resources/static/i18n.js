// Version anglaise : traduit la page affichée, sans toucher au code des écrans. Le dictionnaire (i18n/en.json) associe
// chaque texte français, nombres remplacés par {#}, à sa traduction ; les nombres sont remis dans l'ordre, au format
// anglais (1,234.5). Les nouveaux contenus (recalculs, tiroirs, bulles) sont traduits au fil de l'eau. Les données
// (désignations, familles, fournisseurs) ne sont pas dans le dictionnaire : elles restent telles quelles.
// Langue : localStorage « koob.langue » (fr par défaut), choisie dans le menu des profils.
(() => {
  "use strict";
  const CLE = "koob.langue";
  const lire = () => { try { return localStorage.getItem(CLE); } catch (_) { return null; } };
  const langue = lire() === "en" ? "en" : "fr";
  const NOMBRE = /\d(?:[\d.,]|[   ](?=\d))*/g;
  const ATTRIBUTS = ["title", "placeholder", "aria-label", "alt"];
  const MOIS = { "janv.": "Jan", "févr.": "Feb", "mars": "Mar", "avr.": "Apr", "mai": "May", "juin": "Jun",
    "juil.": "Jul", "août": "Aug", "sept.": "Sep", "oct.": "Oct", "nov.": "Nov", "déc.": "Dec",
    "janvier": "January", "février": "February", "avril": "April", "juillet": "July", "septembre": "September",
    "octobre": "October", "novembre": "November", "décembre": "December" };
  const DATE = new RegExp(`\\b(\\d{1,2})(?:er)?[\\u202f\\u00a0 ](${Object.keys(MOIS).map(m => m.replace(".", "\\.")).join("|")})(?=[\\s\\u202f\\u00a0]|$)`, "g");
  const originaux = new WeakMap();   // nœud texte → texte français
  let dico = null;
  let modeles = [];   // clés à joker {*} (nom de fournisseur, de poste…) : [regex, traduction]

  const changer = l => { try { localStorage.setItem(CLE, l); } catch (_) {} location.reload(); };
  const cle = s => s.replace(/\s+/g, " ").trim().replace(NOMBRE, "{#}");
  /** « 2 065,5 » → « 2,065.5 » ; « 0.3.0 » reste tel quel. */
  const nombre = n => /^\d{1,3}(?:[   ]\d{3})*(?:,\d+)?$|^\d+,\d+$/.test(n)
    ? n.replace(",", ".").replace(/[   ]/g, ",") : n;
  const dates = s => s.replace(DATE, (_, j, m) => `${MOIS[m]} ${j}`);

  /** Traduction d'un texte français ; nul s'il n'est pas au dictionnaire. */
  function traduire(texte) {
    if (!dico) return null;
    const k = cle(texte);
    let modele = dico[k];
    if (modele == null) {
      for (const [re, tr] of modeles) {
        const m = k.match(re);
        if (!m) continue;
        let j = 1;
        modele = tr.replace(/\{\*\}/g, () => m[j++]);
        break;
      }
    }
    if (modele == null) {
      // Texte sans mots (nombres, unités) : seulement le format des nombres et des dates.
      if (/^[\s\d  .,%€kM+−\-–→·/()×:]*(?:[A-Z]{1,4}|m²|m|h|min|kg|l)?\s*$/.test(texte) && /\d/.test(texte)) return texte.replace(NOMBRE, nombre);
      const d = dates(texte);
      return d !== texte ? d.replace(NOMBRE, nombre) : null;
    }
    const nombres = texte.match(NOMBRE) || [];
    let i = 0;
    modele = modele.replace(/\{#\}/g, () => nombre(nombres[i++] ?? ""));
    const debut = texte.match(/^\s*/)[0], fin = texte.match(/\s*$/)[0];
    return debut + modele + fin;
  }

  const exclu = el => !el || el.closest("script, style, textarea, [data-sans-traduction], code, pre");

  function traduireTexte(n) {
    if (exclu(n.parentElement)) return;
    const courant = n.nodeValue;
    if (!/[A-Za-zÀ-ÿ\d]/.test(courant)) return;
    const original = originaux.get(n);
    if (original != null && courant === original.traduit) return;
    const t = traduire(courant);
    if (t != null && t !== courant) {
      originaux.set(n, { fr: courant, traduit: t });
      n.nodeValue = t;
    }
  }

  function traduireAttributs(el) {
    // Le contenu d'une zone de saisie reste tel quel, mais son aide (placeholder, aria-label, title) se traduit.
    if (exclu(el.tagName === "TEXTAREA" ? el.parentElement : el)) return;
    for (const a of ATTRIBUTS) {
      const v = el.getAttribute(a);
      if (!v || el.dataset["fr" + a.replace("-", "")] === v) continue;
      const t = traduire(v);
      if (t != null && t !== v) { el.setAttribute(a, t); el.dataset["fr" + a.replace("-", "")] = t; }
    }
    if (el.tagName === "INPUT" && /^(button|submit)$/.test(el.type) && el.value) {
      const t = traduire(el.value);
      if (t != null) el.value = t;
    }
  }

  function parcourir(racine) {
    if (racine.nodeType === 3) { traduireTexte(racine); return; }
    if (racine.nodeType !== 1 && racine.nodeType !== 9) return;
    const w = document.createTreeWalker(racine, NodeFilter.SHOW_TEXT | NodeFilter.SHOW_ELEMENT);
    if (racine.nodeType === 1) traduireAttributs(racine);
    for (let n; (n = w.nextNode());) {
      if (n.nodeType === 3) traduireTexte(n); else traduireAttributs(n);
    }
  }

  /** Texte français d'un élément traduit (les visites guidées repèrent les blocs par leur titre). */
  function original(el) {
    if (!el) return "";
    let s = "";
    const w = document.createTreeWalker(el, NodeFilter.SHOW_TEXT);
    for (let n; (n = w.nextNode());) s += originaux.get(n)?.fr ?? n.nodeValue;
    return s;
  }

  function installer() {
    parcourir(document.body);
    const titre = traduire(document.title);
    if (titre) document.title = titre;
    new MutationObserver(mutations => {
      for (const m of mutations) {
        if (m.type === "childList") m.addedNodes.forEach(parcourir);
        else if (m.type === "characterData") traduireTexte(m.target);
        else if (m.type === "attributes") traduireAttributs(m.target);
      }
    }).observe(document.body, { childList: true, subtree: true, characterData: true, attributes: true, attributeFilter: ATTRIBUTS });
    document.documentElement.style.visibility = "";
  }

  // pret : résolue quand t() connaît le dictionnaire (tout de suite en français), pour les pages qui traduisent avant d'écrire.
  let signalerPret = () => {};
  const pretPourT = langue === "en" ? new Promise(r => { signalerPret = r; }) : Promise.resolve();
  window.koobI18n = { langue, changer, t: s => (langue === "en" && traduire(s)) || s, original, pret: pretPourT };
  if (langue !== "en") return;

  document.documentElement.lang = "en";
  document.documentElement.style.visibility = "hidden";   // pas d'éclair de français avant la traduction
  // Boîtes de dialogue du navigateur : même dictionnaire.
  for (const nom of ["alert", "confirm", "prompt"]) {
    const natif = window[nom].bind(window);
    window[nom] = (message, ...reste) => natif(typeof message === "string" ? (traduire(message) ?? message) : message, ...reste);
  }
  const echapper = s => s.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
  const pret = fetch("/i18n/en.json").then(r => r.ok ? r.json() : {}).catch(() => ({})).then(d => {
    dico = d;
    modeles = Object.keys(d).filter(c => c.includes("{*}"))
      .map(c => [new RegExp("^" + c.split("{*}").map(echapper).join("(.+?)") + "$"), d[c]]);
  });
  const dom = new Promise(r => document.readyState === "loading" ? document.addEventListener("DOMContentLoaded", r) : r());
  Promise.all([pret, dom]).then(installer).finally(signalerPret);
  setTimeout(() => { document.documentElement.style.visibility = ""; }, 3000);   // filet : jamais de page invisible
})();
