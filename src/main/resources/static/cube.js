/* Exploration du cube des mouvements (section #cube de donnees.html).
   S'appuie sur $, esc, appel et modele, définis par la page. */

const AXES = {
  FAMILLE: ["Famille", "Famille d'articles de l'ERP"],
  ARTICLE: ["Article", "Chaque référence, avec sa désignation"],
  SITE: ["Site", "Usine, dépôt ou division"],
  MAGASIN: ["Magasin", "Magasin ou emplacement de stockage"],
  TYPE_MOUVEMENT: ["Type de mouvement", "Réception, consommation, vente…"],
  ANNEE: ["Année", "Année du mouvement"],
  MOIS: ["Mois", "Mois du mouvement"],
  CLASSE_ABC: ["Classe ABC", "Classe de l'article selon l'analyse du tableau de bord", true],
  CLASSE_XYZ: ["Classe XYZ", "Second axe de la matrice du tableau de bord", true],
  SEGMENT: ["Segment", "Case de la matrice : classe ABC puis XYZ", true],
  ETAT_STOCK: ["Situation du stock", "En fin de période : rupture, surstock, dormant ou normal", true],
};
const TYPES = {
  RECEPTION: ["Réceptions", "Entrées : fournisseurs, retours de production"],
  CONSOMMATION: ["Consommations", "Sorties pour la production ou un centre de coût"],
  VENTE: ["Ventes", "Sorties livrées aux clients"],
  TRANSFERT: ["Transferts", "Entre magasins ou entre sites"],
  AJUSTEMENT: ["Ajustements", "Écarts d'inventaire, rebuts, régularisations"],
  AUTRE: ["Autres", "Mouvements sans type reconnu"],
};
const ETATS = { RUPTURE: "En rupture", SURSTOCK: "En surstock", DORMANT: "Dormant", NORMAL: "Normal" };
const QUESTIONS = [
  { libelle: "Consommation par mois", etat: { axes: ["MOIS"], types: ["CONSOMMATION"], sousTotaux: true, graphique: true } },
  { libelle: "Familles qui consomment le plus", etat: { axes: ["FAMILLE"], types: ["CONSOMMATION"], tri: ["valeur", -1] } },
  { libelle: "Entrées et sorties par mois", etat: { axes: ["MOIS", "TYPE_MOUVEMENT"], types: [], sousTotaux: true } },
  { libelle: "Consommation par famille et par mois", etat: { axes: ["FAMILLE", "MOIS"], types: ["CONSOMMATION"], colonnes: "MOIS" } },
  { libelle: "Consommation par site et magasin", etat: { axes: ["SITE", "MAGASIN"], types: ["CONSOMMATION"], sousTotaux: true } },
  { libelle: "Consommation par segment de la matrice", etat: { axes: ["SEGMENT"], types: ["CONSOMMATION"], tri: ["valeur", -1] } },
  { libelle: "Articles en surstock qui bougent encore", etat: { axes: ["ARTICLE"], types: ["CONSOMMATION", "VENTE"], filtres: { ETAT_STOCK: ["SURSTOCK"] }, tri: ["nbMouvements", -1] } },
  { libelle: "Articles les plus mouvementés", etat: { axes: ["ARTICLE"], types: [], tri: ["nbMouvements", -1] } },
  { libelle: "Ajustements d'inventaire par article", etat: { axes: ["ARTICLE"], types: ["AJUSTEMENT"], tri: ["valeur", 1] } },
  { libelle: "Ce trimestre contre le précédent", etat: { axes: ["FAMILLE"], types: ["CONSOMMATION"], periode: 3, comparer: "precedente" } },
];
const MESURES = ["valeur", "quantite", "nbMouvements"];
const CLE_QUESTIONS = "koob.cube.questions";
const PAGE_CUBE = 200, PAGE_DETAIL = 100, COLONNES_MAX = 24, SERIES_MAX = 6;
const SORTIES = ["CONSOMMATION", "VENTE"];
const COULEURS = ["#2a6f97", "#e07a1f", "#3d9970", "#b5446e", "#7b6cc2", "#8a8a2e", "#9aa5b1"];

/** Réglages de l'exploration : tout ce qui est enregistré, partagé par lien ou rejoué par une question. */
const ETAT_VIDE = { axes: [], types: [], du: "", au: "", sousTotaux: false, filtres: {}, exclusions: {}, colonnes: null,
  mesure: "valeur", graphique: false, comparer: null, tri: null };
const cube = { ...structuredClone(ETAT_VIDE), axes: ["FAMILLE"], types: ["CONSOMMATION"],
  resultat: null, resultatB: null, periodes: null, affichees: PAGE_CUBE, etat: null, lignes: [] };
const moisFr = new Intl.DateTimeFormat("fr-FR", { month: "short", year: "numeric" });
const dateFr = new Intl.DateTimeFormat("fr-FR", { day: "2-digit", month: "2-digit", year: "numeric" });
const nf0 = new Intl.NumberFormat("fr-FR", { maximumFractionDigits: 0 });
const pct = new Intl.NumberFormat("fr-FR", { style: "percent", maximumFractionDigits: 0, signDisplay: "exceptZero" });

/* ---------- Valeurs et libellés ---------- */
function libelleValeur(dim, v, r) {
  if (v == null) return "";
  if (dim === "MOIS") return moisFr.format(new Date(v + "-01T12:00:00"));
  if (dim === "TYPE_MOUVEMENT") return (TYPES[v] || [v])[0];
  if (dim === "ETAT_STOCK") return ETATS[v] || v;
  if (dim === "ARTICLE" && r?.libellesArticles?.[v]) return `${v} · ${r.libellesArticles[v]}`;
  return v;
}
/** Valeur d'axe en HTML : les données (codes, désignations, familles…) ne sont pas traduites. */
function valeurHtml(dim, v, r) {
  const t = esc(libelleValeur(dim, v, r));
  const traduit = ["MOIS", "TYPE_MOUVEMENT", "ETAT_STOCK"].includes(dim) || String(v).startsWith("(");
  return traduit ? `<span>${t}</span>` : `<span data-sans-traduction>${t}</span>`;
}
const signeCube = () => cube.types.length && cube.types.every(t => SORTIES.includes(t)) ? -1 : 1;
/** Mesure d'une cellule, dans le sens de lecture (sorties en positif si l'on ne regarde que des sorties). */
const mesure = (c, cle = cube.mesure) => c == null ? 0 : cle === "nbMouvements" ? Number(c.nbMouvements) : signeCube() * Number(c[cle]);
function libelleMesure(cle = cube.mesure) {
  const s = signeCube() < 0;
  return { valeur: s ? "Valeur sortie (€)" : "Valeur (€)", quantite: s ? "Quantité sortie" : "Quantité nette", nbMouvements: "Mouvements" }[cle];
}
const utiliseAnalyse = () => [...cube.axes, ...Object.keys(cube.filtres), ...Object.keys(cube.exclusions)].some(d => AXES[d]?.[2]);
function parametresAnalyse() {
  try { const s = localStorage.getItem("koob.parametres"); return s ? JSON.parse(s) : null; } catch (_) { return null; }
}
const cleCoord = (c, axes) => axes.map(d => c.coordonnees[d] ?? "\u0000").join("\u0001");

/* ---------- Réglages ---------- */
function dessinerReglages() {
  const perso = questionsEnregistrees();
  $("questions").innerHTML = perso.map((q, i) => `<span class="perso"><button type="button" data-perso="${i}"><span data-sans-traduction>${esc(q.libelle)}</span></button>`
      + `<button type="button" class="suppr" data-supprimer="${i}" title="Oublier cette question" aria-label="Oublier cette question">✕</button></span>`).join("")
    + QUESTIONS.map((q, i) => `<button type="button" data-question="${i}">${esc(q.libelle)}</button>`).join("");
  const puce = ([k, [l, d]]) => {
    const rang = cube.axes.indexOf(k);
    return `<button type="button" data-axe="${k}" title="${esc(d)}" aria-pressed="${rang >= 0}">${rang >= 0 ? `<span class="rang">${rang + 1}</span>` : ""}${esc(l)}</button>`;
  };
  $("axes").innerHTML = Object.entries(AXES).filter(([, a]) => !a[2]).map(puce).join("");
  $("axesAnalyse").innerHTML = Object.entries(AXES).filter(([, a]) => a[2]).map(puce).join("");
  $("ordreAxes").innerHTML = cube.axes.length
    ? "<span>Lignes :</span> " + cube.axes.map(a => `<b>${esc(AXES[a][0])}</b>`).join(" › ")
    : "Aucun axe : un seul total pour tous les mouvements.";
  $("types").innerHTML = Object.entries(TYPES).filter(([k]) => !modele || modele.typesMouvement.includes(k)).map(([k, [l, d]]) =>
    `<button type="button" data-type="${k}" title="${esc(d)}" aria-pressed="${cube.types.includes(k)}">${esc(l)}</button>`).join("");
  $("du").value = cube.du || ""; $("au").value = cube.au || "";
  $("sousTotaux").checked = cube.sousTotaux;
  // Filtres posés depuis le tableau : une pastille par axe, retirée d'un clic.
  const pastilles = [["filtres", "="], ["exclusions", "≠"]].flatMap(([sorte, signe]) => Object.entries(cube[sorte]).map(([d, vals]) =>
    `<button type="button" data-retirer="${sorte}:${d}" title="Retirer ce filtre"><span>${esc(AXES[d]?.[0] || d)}</span> ${signe} `
    + vals.map(v => valeurHtml(d, v, cube.resultat)).join(", ") + ' <span aria-hidden="true">✕</span></button>'));
  $("filtres").innerHTML = pastilles.length ? "<span>Filtres :</span> " + pastilles.join("") : "";
  $("colonnes").innerHTML = `<option value="">Aucun (lignes imbriquées)</option>`
    + cube.axes.slice(1).map(d => `<option value="${d}" ${cube.colonnes === d ? "selected" : ""}>${esc(AXES[d][0])}</option>`).join("");
  $("colonnes").disabled = cube.axes.length < 2 || !!cube.comparer;
  $("mesure").innerHTML = MESURES.map(m => `<option value="${m}" ${cube.mesure === m ? "selected" : ""}>${esc(libelleMesure(m))}</option>`).join("");
  $("comparer").value = cube.comparer || "";
  $("graphique").checked = cube.graphique;
  $("questions").querySelectorAll("button").forEach(x => x.classList.remove("actif"));
}

function questionsEnregistrees() {
  try { return JSON.parse(localStorage.getItem(CLE_QUESTIONS)) || []; } catch (_) { return []; }
}
function enregistrerQuestions(liste) {
  try { localStorage.setItem(CLE_QUESTIONS, JSON.stringify(liste)); } catch (_) {}
}
const etatCourant = () => Object.fromEntries(Object.keys(ETAT_VIDE).map(k => [k, structuredClone(cube[k])]));

/** Applique un état (question toute prête, enregistrée, ou lien partagé). */
function appliquer(etat) {
  Object.assign(cube, structuredClone(ETAT_VIDE), structuredClone(etat));
  if (etat.periode && cube.etat?.derniereDate) Object.assign(cube, periodeRecente(etat.periode));
  if (cube.colonnes && !cube.axes.slice(1).includes(cube.colonnes)) cube.colonnes = null;
  dessinerReglages();
  interroger();
}
function periodeRecente(mois) {
  const fin = cube.etat.derniereDate;
  const d = new Date(fin + "T12:00:00"); d.setMonth(d.getMonth() - mois); d.setDate(d.getDate() + 1);
  return { du: iso(d), au: fin };
}
const iso = d => d.toISOString().slice(0, 10);

/* ---------- Lien partageable ---------- */
function lienCube() {
  return location.origin + location.pathname + location.search + "#cube=" + encodeURIComponent(JSON.stringify(etatCourant()));
}
function lireLien() {
  const m = location.hash.match(/^#cube=(.+)$/);
  if (!m) return null;
  try { return JSON.parse(decodeURIComponent(m[1])); } catch (_) { return null; }
}

/* ---------- Interrogation ---------- */
function corps({ axes = cube.axes, du = cube.du, au = cube.au, sousTotaux, filtres = cube.filtres } = {}) {
  const b = { dimensions: axes, types: cube.types, du: du || null, au: au || null,
    sousTotaux: sousTotaux ?? (cube.sousTotaux && axes.length > 0 && !cube.colonnes && !cube.comparer),
    filtres, exclusions: cube.exclusions };
  if (utiliseAnalyse()) b.parametres = parametresAnalyse();
  return b;
}
const poster = (url, b) => appel(url, { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(b) });

/** Période A (réglée) et B (à comparer) ; sans dates, toute la période des données. */
function periodesComparees() {
  const du = cube.du || cube.etat?.premiereDate, au = cube.au || cube.etat?.derniereDate;
  if (!du || !au) return null;
  const a0 = new Date(du + "T12:00:00"), a1 = new Date(au + "T12:00:00");
  let b0, b1;
  if (cube.comparer === "annee") {
    b0 = new Date(a0); b0.setFullYear(b0.getFullYear() - 1);
    b1 = new Date(a1); b1.setFullYear(b1.getFullYear() - 1);
  } else {
    const jours = Math.round((a1 - a0) / 864e5) + 1;
    b1 = new Date(a0); b1.setDate(b1.getDate() - 1);
    b0 = new Date(b1); b0.setDate(b0.getDate() - jours + 1);
  }
  return { a: [du, au], b: [iso(b0), iso(b1)] };
}

let attenteCube, numeroCube = 0;
function interroger() {
  clearTimeout(attenteCube);
  attenteCube = setTimeout(async () => {
    const numero = ++numeroCube;   // une réponse plus lente ne doit pas écraser la plus récente
    try {
      const periodes = cube.comparer ? periodesComparees() : null;
      const [a, b] = await Promise.all(periodes
        ? [poster("/api/cube", corps({ du: periodes.a[0], au: periodes.a[1] })), poster("/api/cube", corps({ du: periodes.b[0], au: periodes.b[1] }))]
        : [poster("/api/cube", corps()), null]);
      if (numero !== numeroCube) return;
      Object.assign(cube, { resultat: a, resultatB: b, periodes, affichees: PAGE_CUBE });
      afficherCube();
    } catch (e) {
      if (numero !== numeroCube) return;
      $("resultat").innerHTML = `<tr><td class="erreur">${esc(e.message)}</td></tr>`;
      $("resume").textContent = ""; $("graphe").innerHTML = "";
    }
  }, 150);
}
function modifie() {
  dessinerReglages();
  if (location.hash.startsWith("#cube")) history.replaceState(null, "", "#cube=" + encodeURIComponent(JSON.stringify(etatCourant())));
  interroger();
}

/* ---------- Affichage ---------- */
/** Cellule d'axe d'une ligne de détail : la valeur, et deux boutons pour filtrer dessus. */
function celluleAxe(d, v, r, classe = "") {
  const actions = v == null ? "" : `<span class="actions"><button type="button" data-garder="${esc(d)}" data-valeur="${esc(v)}" title="Ne garder que cette valeur">=</button>`
    + `<button type="button" data-exclure="${esc(d)}" data-valeur="${esc(v)}" title="Exclure cette valeur">≠</button>`
    + (d === "ARTICLE" ? lienFiche(v, cube.filtres.SITE?.length === 1 ? cube.filtres.SITE[0] : null) : "") + "</span>";
  const note = d === "ARTICLE" && v != null ? marqueNote(v, cube.filtres.SITE?.length === 1 ? cube.filtres.SITE[0] : null) : "";
  return `<td class="${classe}">${valeurHtml(d, v, r)}${note}${actions}</td>`;
}
/** Lien vers la fiche de l'article sur le tableau de bord (site facultatif : le premier trouvé). */
const lienFiche = (code, site) => `<a class="fiche" href="/#article=${encodeURIComponent(site ? code + "@" + site : code)}" title="Ouvrir la fiche de l'article">fiche</a>`;
/** Notes sur les articles (décision prise et sa raison), chargées une fois avec la page. */
let notesArticles = [];
/** Repère des notes d'un article, leur texte en infobulle ; site inconnu : toutes les notes du code. */
function marqueNote(code, site) {
  const notes = notesArticles.filter(n => n.code === code && (!site || !n.site || n.site === site));
  if (!notes.length) return "";
  const texte = notes.map(n => (n.site ? n.site + " : " : "") + n.texte).join("\n");
  return ` <span class="note-article" data-sans-traduction title="${esc(texte)}">✎${notes.length > 1 ? notes.length : ""}</span>`;
}
const num = (v, classe = "") => `<td class="n ${classe} ${v < 0 ? "neg" : ""}" data-v="${v}">${nf0.format(v)}</td>`;

function afficherCube() {
  cube.lignes = [];
  if (cube.comparer && cube.resultatB) afficherComparaison();
  else if (cube.colonnes && cube.axes.length > 1) afficherCroise();
  else afficherListe();
  dessinerGraphique();
}

/** Lignes du mode liste : triées si demandé (sans sous-totaux), le total général toujours en dernier. */
function lignesCube(r) {
  const estTotal = c => r.dimensions.length > 0 && Object.values(c.coordonnees).some(v => v == null);
  const general = r.cellules.filter(c => r.dimensions.length > 0 && r.dimensions.every(d => c.coordonnees[d] == null));
  let lignes = r.cellules.filter(c => !general.includes(c));
  if (cube.tri && MESURES.includes(cube.tri[0]) && !lignes.some(estTotal)) {
    const [cle, sens] = cube.tri;
    lignes = [...lignes].sort((a, b) => sens * (mesure(a, cle) - mesure(b, cle)));
  }
  return { lignes, general, estTotal };
}
const fleche = cle => cube.tri && cube.tri[0] === cle ? (cube.tri[1] < 0 ? " ▼" : " ▲") : "";
const thTri = (cle, texte, titre, triable = true) =>
  `<th class="n" ${triable ? `data-tri="${cle}"` : ""} title="${esc(titre)}"><span>${esc(texte)}</span>${triable ? fleche(cle) : ""}</th>`;

function afficherListe() {
  const r = cube.resultat;
  const { lignes, general, estTotal } = lignesCube(r);
  const detail = lignes.filter(c => !estTotal(c));
  const max = Math.max(1, ...detail.map(c => Math.abs(mesure(c, "valeur"))));
  const triable = r.dimensions.length > 0 && !lignes.some(estTotal);
  const entete = (r.dimensions.length ? r.dimensions.map(d => `<th>${esc(AXES[d]?.[0] || d)}</th>`).join("") : "<th></th>")
    + thTri("quantite", libelleMesure("quantite"), signeCube() < 0 ? "Quantité consommée ou vendue" : "Entrées comptées en +, sorties en −", triable)
    + thTri("valeur", libelleMesure("valeur"), signeCube() < 0 ? "Quantité × prix unitaire de l'article" : "Quantité × prix unitaire de l'article ; sorties en −", triable)
    + thTri("nbMouvements", "Mouvements", "Nombre de lignes de mouvement additionnées", triable);
  const precedente = {};
  const ligne = (c, estGeneral) => {
    const total = estGeneral || estTotal(c);
    let cellules = r.dimensions.length ? "" : "<td>Total</td>";
    r.dimensions.forEach((d, i) => {
      const v = c.coordonnees[d];
      if (estGeneral) { cellules += i === 0 ? `<td>Total général</td>` : "<td></td>"; return; }
      if (total) {
        // Sous-total : « Total <groupe> » sous la colonne du groupe, rien ailleurs.
        const groupe = r.dimensions.findIndex(x => c.coordonnees[x] == null) - 1;
        cellules += i === groupe ? `<td><span>Total</span> ${valeurHtml(d, v, r)}</td>` : "<td></td>";
        return;
      }
      // Valeur répétée du groupe parent : estompée pour faire ressortir les groupes.
      const groupe = r.dimensions.slice(0, i + 1).map(x => c.coordonnees[x]).join("\u0001");
      const repete = i < r.dimensions.length - 1 && precedente[i] === groupe;
      precedente[i] = groupe;
      cellules += celluleAxe(d, v, r, repete ? "vide" : "");
    });
    const val = mesure(c, "valeur");
    const barre = total ? "" : `<span class="barre" style="width:${Math.round(60 * Math.abs(val) / max)}px"></span>`;
    const i = cube.lignes.push({ coordonnees: c.coordonnees }) - 1;
    return `<tr class="${total ? "total" : ""} ${estGeneral ? "general" : ""}" data-ligne="${i}" title="Voir les mouvements">${cellules}`
      + num(mesure(c, "quantite")) + `<td class="n" data-v="${val}">${barre}${nf0.format(val)}</td>` + num(c.nbMouvements) + "</tr>";
  };
  const visibles = r.dimensions.length ? lignes.slice(0, cube.affichees) : [];
  const fin = r.dimensions.length ? general : r.cellules;
  $("resultat").innerHTML = `<thead><tr>${entete}</tr></thead><tbody>${visibles.map(c => ligne(c, false)).join("")}`
    + fin.map(c => ligne(c, true)).join("") + "</tbody>";
  paginer(r.dimensions.length ? lignes.length - visibles.length : 0);
  const somme = cle => (r.dimensions.length ? detail : r.cellules).reduce((t, c) => t + mesure(c, cle), 0);
  $("resume").innerHTML = `<span>${nf0.format(r.dimensions.length ? detail.length : 1)} ligne(s)</span> · <span>${nf0.format(somme("nbMouvements"))} mouvements</span> · `
    + `${nf0.format(somme("valeur"))} € <span>${signeCube() < 0 ? "sortis" : "(entrées − sorties)"}</span>`
    + " · <span>cliquez une ligne pour voir ses mouvements</span>";
}

function paginer(reste) {
  $("suiteCube").innerHTML = reste > 0 ? `<button type="button" class="secondaire" id="plusCube">Afficher ${nf0.format(Math.min(reste, PAGE_CUBE))} lignes de plus (${nf0.format(reste)} restantes)</button>` : "";
  if (reste > 0) $("plusCube").onclick = () => { cube.affichees += PAGE_CUBE; afficherCube(); };
}

/** Valeurs d'un axe classées par poids décroissant de la mesure ; au-delà de max, regroupées en « Autres ». */
function principales(cellules, d, max) {
  const poids = new Map();
  cellules.forEach(c => poids.set(c.coordonnees[d], (poids.get(c.coordonnees[d]) || 0) + Math.abs(mesure(c))));
  const toutes = [...poids.keys()];
  if (toutes.length <= max) return { garder: toutes, autres: false };
  return { garder: [...poids.entries()].sort((a, b) => b[1] - a[1]).slice(0, max - 1).map(e => e[0]), autres: true };
}
const ordonne = (vals, d) => ["MOIS", "ANNEE"].includes(d) ? [...vals].sort() : vals;

/** Tableau croisé : un axe en colonnes, les autres en lignes, la mesure choisie dans les cases. */
function afficherCroise() {
  const r = cube.resultat, col = cube.colonnes;
  const lignesAxes = r.dimensions.filter(d => d !== col);
  const cellules = r.cellules.filter(c => r.dimensions.every(d => c.coordonnees[d] != null));
  const { garder, autres } = principales(cellules, col, COLONNES_MAX);
  const colonnes = ordonne(garder, col);
  const rangs = new Map();
  cellules.forEach(c => {
    const k = cleCoord(c, lignesAxes);
    if (!rangs.has(k)) rangs.set(k, { coordonnees: Object.fromEntries(lignesAxes.map(d => [d, c.coordonnees[d]])), cases: {}, total: 0 });
    const ligne = rangs.get(k), v = colonnes.includes(c.coordonnees[col]) ? c.coordonnees[col] : "\u0000autres";
    ligne.cases[v] = (ligne.cases[v] || 0) + mesure(c); ligne.total += mesure(c);
  });
  let lignes = [...rangs.values()];
  if (cube.tri?.[0] === "total") lignes.sort((a, b) => cube.tri[1] * (a.total - b.total));
  const toutes = autres ? [...colonnes, "\u0000autres"] : colonnes;
  const entete = lignesAxes.map(d => `<th>${esc(AXES[d][0])}</th>`).join("")
    + toutes.map(v => v === "\u0000autres" ? `<th class="n"><span>Autres</span></th>` : `<th class="n">${valeurHtml(col, v, r)}</th>`).join("")
    + thTri("total", "Total", "Total de la ligne");
  const totaux = {};
  const visibles = lignes.slice(0, cube.affichees);
  const corpsHtml = visibles.map(l => {
    const i = cube.lignes.push({ coordonnees: l.coordonnees }) - 1;
    return `<tr data-ligne="${i}" title="Voir les mouvements">` + lignesAxes.map(d => celluleAxe(d, l.coordonnees[d], r)).join("")
      + toutes.map(v => { totaux[v] = (totaux[v] || 0) + (l.cases[v] || 0); return l.cases[v] == null ? `<td class="n" data-v="" data-colonne="${esc(v)}"></td>` : num(l.cases[v]).replace("<td ", `<td data-colonne="${esc(v)}" `); }).join("")
      + num(l.total, "fort") + "</tr>";
  }).join("");
  lignes.slice(cube.affichees).forEach(l => toutes.forEach(v => { totaux[v] = (totaux[v] || 0) + (l.cases[v] || 0); }));
  const general = lignes.reduce((t, l) => t + l.total, 0);
  const iGeneral = cube.lignes.push({ coordonnees: {} }) - 1;
  $("resultat").innerHTML = `<thead><tr>${entete}</tr></thead><tbody>${corpsHtml}`
    + `<tr class="total general" data-ligne="${iGeneral}"><td colspan="${lignesAxes.length}">Total général</td>`
    + toutes.map(v => num(totaux[v] || 0)).join("") + num(general) + "</tr></tbody>";
  paginer(lignes.length - visibles.length);
  $("resume").innerHTML = `<span>${nf0.format(lignes.length)} ligne(s)</span> · <span>${nf0.format(toutes.length)} colonne(s)</span> · `
    + `<span>${esc(libelleMesure())}</span> : ${nf0.format(general)} · <span>cliquez une case pour voir ses mouvements</span>`;
}

/** Comparaison de deux périodes, case à case. */
function afficherComparaison() {
  const a = cube.resultat, b = cube.resultatB, axes = a.dimensions, p = cube.periodes;
  const detail = r => r.cellules.filter(c => axes.every(d => c.coordonnees[d] != null));
  const lignes = new Map();
  for (const [r, cote] of [[a, "a"], [b, "b"]]) detail(r).forEach(c => {
    const k = cleCoord(c, axes);
    if (!lignes.has(k)) lignes.set(k, { coordonnees: c.coordonnees, a: 0, b: 0 });
    lignes.get(k)[cote] += mesure(c);
  });
  const libellesArticles = { ...b.libellesArticles, ...a.libellesArticles };
  let liste = [...lignes.values()].map(l => ({ ...l, ecart: l.a - l.b, evol: l.b ? (l.a - l.b) / Math.abs(l.b) : null }));
  const [cle, sens] = cube.tri && ["a", "b", "ecart", "evol"].includes(cube.tri[0]) ? cube.tri : ["ecart", -1];
  liste.sort((x, y) => sens * ((x[cle] ?? -Infinity) - (y[cle] ?? -Infinity)));
  const periode = ([du, au]) => `${dateFr.format(new Date(du + "T12:00:00"))} – ${dateFr.format(new Date(au + "T12:00:00"))}`;
  const tri = (k, t, titre) => `<th class="n" data-tri="${k}" title="${esc(titre)}"><span>${esc(t)}</span>${cube.tri ? fleche(k) : k === "ecart" ? " ▼" : ""}</th>`;
  const entete = (axes.length ? axes.map(d => `<th>${esc(AXES[d][0])}</th>`).join("") : "<th></th>")
    + tri("a", "Période", periode(p.a)) + tri("b", "Comparée", periode(p.b)) + tri("ecart", "Écart", "Période − période comparée")
    + tri("evol", "Évolution", "Écart / période comparée");
  const r = { libellesArticles };
  const visibles = axes.length ? liste.slice(0, cube.affichees) : [];
  const total = liste.reduce((t, l) => ({ a: t.a + l.a, b: t.b + l.b }), { a: 0, b: 0 });
  const ligne = (l, general) => {
    const i = cube.lignes.push({ coordonnees: general ? {} : l.coordonnees }) - 1;
    const evol = l.b ? (l.a - l.b) / Math.abs(l.b) : null;
    return `<tr class="${general ? "total general" : ""}" data-ligne="${i}" title="Voir les mouvements de la période">`
      + (general ? `<td colspan="${Math.max(1, axes.length)}">Total général</td>` : axes.map(d => celluleAxe(d, l.coordonnees[d], r)).join(""))
      + num(l.a) + num(l.b) + num(l.a - l.b, "fort")
      + `<td class="n" data-v="${evol ?? ""}">${evol == null ? "—" : pct.format(evol)}</td></tr>`;
  };
  $("resultat").innerHTML = `<thead><tr>${entete}</tr></thead><tbody>${visibles.map(l => ligne(l, false)).join("")}${ligne(total, true)}</tbody>`;
  paginer(axes.length ? liste.length - visibles.length : 0);
  $("resume").innerHTML = `<span>${esc(libelleMesure())}</span> · <span>Période</span> ${periode(p.a)} · <span>comparée à</span> ${periode(p.b)} · `
    + `<span>écart</span> ${nf0.format(total.a - total.b)}${total.b ? ` (${pct.format((total.a - total.b) / Math.abs(total.b))})` : ""}`;
}

/* ---------- Graphique ---------- */
/** Courbes si le premier axe est le temps (une par valeur du second axe), barres sinon. */
function dessinerGraphique() {
  const zone = $("graphe");
  const r = cube.resultat;
  if (!cube.graphique || !r || !r.dimensions.length || cube.comparer) { zone.innerHTML = ""; zone.hidden = true; return; }
  zone.hidden = false;
  const [x, serie] = r.dimensions;
  const cellules = r.cellules.filter(c => r.dimensions.every(d => c.coordonnees[d] != null));
  const L = 760, H = 260, g = 64, d = 40, h = 14, bas = 34;
  if (["MOIS", "ANNEE"].includes(x)) {
    const abscisses = [...new Set(cellules.map(c => c.coordonnees[x]))].sort();
    const { garder, autres } = serie ? principales(cellules, serie, SERIES_MAX) : { garder: [null], autres: false };
    const series = new Map([...garder, ...(autres ? ["\u0000autres"] : [])].map(s => [s, new Array(abscisses.length).fill(0)]));
    cellules.forEach(c => {
      const s = !serie ? null : garder.includes(c.coordonnees[serie]) ? c.coordonnees[serie] : "\u0000autres";
      series.get(s)[abscisses.indexOf(c.coordonnees[x])] += mesure(c);
    });
    const vals = [...series.values()].flat();
    const min = Math.min(0, ...vals), max = Math.max(0, ...vals), etendue = max - min || 1;
    const px = i => g + (abscisses.length < 2 ? (L - g - d) / 2 : i * (L - g - d) / (abscisses.length - 1));
    const py = v => h + (max - v) * (H - h - bas) / etendue;
    const graduations = [0, .25, .5, .75, 1].map(t => min + t * etendue);
    const pas = Math.ceil(abscisses.length / 12);
    let svg = graduations.map(v => `<line x1="${g}" x2="${L - d}" y1="${py(v)}" y2="${py(v)}" class="grille"/><text x="${g - 6}" y="${py(v) + 4}" class="axe" text-anchor="end">${nf0.format(v)}</text>`).join("")
      + abscisses.map((a, i) => i % pas ? "" : `<text x="${px(i)}" y="${H - 12}" class="axe" text-anchor="middle">${esc(libelleValeur(x, a))}</text>`).join("");
    let k = 0, legende = "";
    for (const [s, ys] of series) {
      const couleur = COULEURS[s === "\u0000autres" ? COULEURS.length - 1 : k++ % (COULEURS.length - 1)];
      svg += `<polyline fill="none" stroke="${couleur}" stroke-width="2" points="${ys.map((v, i) => `${px(i)},${py(v)}`).join(" ")}"/>`
        + ys.map((v, i) => `<circle cx="${px(i)}" cy="${py(v)}" r="3" fill="${couleur}"><title data-sans-traduction>${esc(libelleValeur(x, abscisses[i]))}${s && s !== "\u0000autres" ? " · " + esc(libelleValeur(serie, s, r)) : ""} : ${nf0.format(v)}</title></circle>`).join("");
      if (serie) legende += `<span><i style="background:${couleur}"></i>${s === "\u0000autres" ? "<span>Autres</span>" : valeurHtml(serie, s, r)}</span>`;
    }
    zone.innerHTML = `<p class="aide"><span>${esc(libelleMesure())}</span></p><svg viewBox="0 0 ${L} ${H}" role="img" aria-label="${esc(libelleMesure())}">${svg}</svg>`
      + (legende ? `<div class="legende">${legende}</div>` : "");
  } else {
    const totaux = new Map();
    cellules.forEach(c => totaux.set(c.coordonnees[x], (totaux.get(c.coordonnees[x]) || 0) + mesure(c)));
    const barres = [...totaux.entries()].sort((a, b) => Math.abs(b[1]) - Math.abs(a[1])).slice(0, 15);
    const max = Math.max(1, ...barres.map(b => Math.abs(b[1])));
    const lh = 22, gauche = 260, HH = barres.length * lh + 8;
    const svg = barres.map(([v, t], i) => `<text x="${gauche - 8}" y="${i * lh + 15}" class="axe" text-anchor="end" ${["TYPE_MOUVEMENT", "ETAT_STOCK", "MOIS"].includes(x) ? "" : "data-sans-traduction"}>${esc(libelleValeur(x, v, r).slice(0, 38))}</text>`
      + `<rect x="${gauche}" y="${i * lh + 4}" height="${lh - 8}" width="${Math.max(1, (L - gauche - 90) * Math.abs(t) / max)}" fill="${t < 0 ? COULEURS[6] : COULEURS[0]}" rx="2"><title data-sans-traduction>${esc(libelleValeur(x, v, r))} : ${nf0.format(t)}</title></rect>`
      + `<text x="${gauche + 6 + (L - gauche - 90) * Math.abs(t) / max}" y="${i * lh + 15}" class="axe">${nf0.format(t)}</text>`).join("");
    zone.innerHTML = `<p class="aide"><span>${esc(libelleMesure())}</span> · <span>les ${barres.length} plus grands</span></p>`
      + `<svg viewBox="0 0 ${L} ${HH}" role="img" aria-label="${esc(libelleMesure())}">${svg}</svg>`;
  }
}

/* ---------- Détail des mouvements ---------- */
const detail = { corps: null, debut: 0, lignes: [] };
async function ouvrirDetail(coordonnees, colonne) {
  const filtres = structuredClone(cube.filtres);
  const titre = [];
  for (const [d, v] of Object.entries(coordonnees)) {
    if (v == null) continue;
    filtres[d] = [v];
    titre.push(`<span>${esc(AXES[d]?.[0] || d)}</span> ${valeurHtml(d, v, cube.resultat)}`);
  }
  if (colonne && colonne !== "\u0000autres") {
    filtres[cube.colonnes] = [colonne];
    titre.push(`<span>${esc(AXES[cube.colonnes][0])}</span> ${valeurHtml(cube.colonnes, colonne, cube.resultat)}`);
  }
  const p = cube.comparer ? cube.periodes : null;
  detail.corps = corps({ axes: [], sousTotaux: false, filtres, ...(p ? { du: p.a[0], au: p.a[1] } : {}) });
  detail.debut = 0; detail.lignes = [];
  $("detailTitre").innerHTML = titre.length ? titre.join(" · ") : "<span>Tous les mouvements retenus</span>";
  $("detailCorps").innerHTML = ""; $("detailMeta").textContent = "…";
  $("tiroirDetail").classList.add("ouvert"); $("voileCube").classList.add("ouvert");
  $("tiroirDetail").focus();
  await pageDetail();
}
async function pageDetail() {
  try {
    const page = await poster(`/api/cube/mouvements?debut=${detail.debut}&limite=${PAGE_DETAIL}`, detail.corps);
    detail.lignes.push(...page.lignes); detail.debut += page.lignes.length;
    $("detailMeta").innerHTML = `<span>${nf0.format(page.total)} mouvement(s)</span>, <span>du plus récent au plus ancien</span>`;
    $("detailCorps").innerHTML = `<thead><tr><th>Date</th><th>Article</th><th>Site</th><th>Magasin</th><th>Type</th><th>Code ERP</th><th class="n">Quantité</th><th class="n">Valeur (€)</th></tr></thead><tbody>`
      + detail.lignes.map(l => `<tr><td>${dateFr.format(new Date(l.date + "T12:00:00"))}</td>`
        + `<td><span data-sans-traduction>${esc(l.codeArticle)}${l.designation ? " · " + esc(l.designation) : ""}</span>${marqueNote(l.codeArticle, l.site)} ${lienFiche(l.codeArticle, l.site)}</td>`
        + `<td><span data-sans-traduction>${esc(l.site)}</span></td><td><span data-sans-traduction>${esc(l.magasin ?? "")}</span></td>`
        + `<td>${esc(TYPES[l.type]?.[0] || l.type)}</td><td><span data-sans-traduction>${esc(l.codeOrigine ?? "")}</span></td>`
        + num(Number(l.quantite)) + (l.valeur == null ? "<td></td>" : num(Number(l.valeur))) + "</tr>").join("") + "</tbody>";
    const reste = page.total - detail.debut;
    $("detailSuite").innerHTML = reste > 0 ? `<button type="button" class="secondaire" id="plusDetail">Afficher ${nf0.format(Math.min(reste, PAGE_DETAIL))} mouvements de plus</button>` : "";
    if (reste > 0) $("plusDetail").onclick = pageDetail;
  } catch (e) { $("detailMeta").innerHTML = `<span class="erreur">${esc(e.message)}</span>`; }
}
function fermerDetail() { $("tiroirDetail").classList.remove("ouvert"); $("voileCube").classList.remove("ouvert"); }

/* ---------- Export ---------- */
function exporterTableau(table, nom) {
  const cel = v => { const t = String(v ?? "").trim(); return /[;"\n]/.test(t) ? `"${t.replaceAll('"', '""')}"` : t; };
  const copie = table.cloneNode(true);
  copie.querySelectorAll(".actions, .barre").forEach(x => x.remove());
  const csv = [...copie.rows].map(tr => [...tr.cells].flatMap(td => {
    const v = td.dataset.v != null && td.dataset.v !== "" ? String(Math.round(Number(td.dataset.v) * 100) / 100).replace(".", ",") : td.textContent.replace(/[▲▼]/g, "");
    return [cel(v), ...Array(Math.max(0, td.colSpan - 1)).fill("")];
  }).join(";")).join("\r\n");
  const a = document.createElement("a");
  a.href = URL.createObjectURL(new Blob(["﻿" + csv], { type: "text/csv;charset=utf-8" }));
  a.download = nom; a.click(); URL.revokeObjectURL(a.href);
}

/* ---------- Événements ---------- */
$("questions").onclick = e => {
  const sup = e.target.closest("[data-supprimer]");
  if (sup) { const l = questionsEnregistrees(); l.splice(Number(sup.dataset.supprimer), 1); enregistrerQuestions(l); dessinerReglages(); return; }
  const perso = e.target.closest("[data-perso]"), q = e.target.closest("[data-question]");
  if (!perso && !q) return;
  appliquer(perso ? questionsEnregistrees()[perso.dataset.perso].etat : QUESTIONS[q.dataset.question].etat);
  (perso || q).classList.add("actif");
};
const basculerAxe = e => {
  const b = e.target.closest("[data-axe]"); if (!b) return;
  const k = b.dataset.axe, i = cube.axes.indexOf(k);
  if (i >= 0) cube.axes.splice(i, 1); else cube.axes.push(k);
  if (cube.colonnes && !cube.axes.slice(1).includes(cube.colonnes)) cube.colonnes = null;
  modifie();
};
$("axes").onclick = basculerAxe;
$("axesAnalyse").onclick = basculerAxe;
$("types").onclick = e => {
  const b = e.target.closest("[data-type]"); if (!b) return;
  const k = b.dataset.type, i = cube.types.indexOf(k);
  if (i >= 0) cube.types.splice(i, 1); else cube.types.push(k);
  modifie();
};
document.querySelectorAll("[data-periode]").forEach(b => b.onclick = () => {
  if (b.dataset.periode === "tout" || !cube.etat?.derniereDate) { cube.du = ""; cube.au = ""; }
  else Object.assign(cube, periodeRecente(Number(b.dataset.periode)));
  modifie();
});
$("du").onchange = () => { cube.du = $("du").value; modifie(); };
$("au").onchange = () => { cube.au = $("au").value; modifie(); };
$("sousTotaux").onchange = () => { cube.sousTotaux = $("sousTotaux").checked; modifie(); };
$("colonnes").onchange = () => { cube.colonnes = $("colonnes").value || null; cube.tri = null; modifie(); };
$("mesure").onchange = () => { cube.mesure = $("mesure").value; modifie(); };
$("comparer").onchange = () => { cube.comparer = $("comparer").value || null; cube.tri = null; modifie(); };
$("graphique").onchange = () => { cube.graphique = $("graphique").checked; modifie(); };
$("filtres").onclick = e => {
  const b = e.target.closest("[data-retirer]"); if (!b) return;
  const [sorte, d] = b.dataset.retirer.split(":");
  delete cube[sorte][d];
  modifie();
};
$("resultat").onclick = e => {
  if (e.target.closest("a")) return;
  const f = e.target.closest("[data-garder], [data-exclure]");
  if (f) {
    const garder = f.dataset.garder != null, d = garder ? f.dataset.garder : f.dataset.exclure, v = f.dataset.valeur;
    if (garder) { cube.filtres[d] = [v]; delete cube.exclusions[d]; }
    else { cube.exclusions[d] = [...new Set([...(cube.exclusions[d] || []), v])]; delete cube.filtres[d]; }
    modifie();
    return;
  }
  const t = e.target.closest("th[data-tri]");
  if (t) {
    const cle = t.dataset.tri;
    cube.tri = [cle, cube.tri && cube.tri[0] === cle ? -cube.tri[1] : -1];
    modifie();
    return;
  }
  const tr = e.target.closest("tr[data-ligne]");
  if (tr) ouvrirDetail(cube.lignes[tr.dataset.ligne].coordonnees, e.target.closest("td[data-colonne]")?.dataset.colonne);
};
$("exporterCube").onclick = () => exporterTableau($("resultat"), "koob-cube.csv");
$("exporterDetail").onclick = () => exporterTableau($("detailCorps"), "koob-mouvements.csv");
$("fermerDetail").onclick = fermerDetail;
$("voileCube").onclick = fermerDetail;
document.addEventListener("keydown", e => { if (e.key === "Escape") fermerDetail(); });
$("enregistrerQuestion").onclick = () => { $("formQuestion").hidden = false; $("nomQuestion").focus(); };
$("formQuestion").onsubmit = e => {
  e.preventDefault();
  const libelle = $("nomQuestion").value.trim(); if (!libelle) return;
  enregistrerQuestions([{ libelle, etat: etatCourant() }, ...questionsEnregistrees().filter(q => q.libelle !== libelle)]);
  $("nomQuestion").value = ""; $("formQuestion").hidden = true;
  dessinerReglages();
  $("questions").querySelector("[data-perso='0']")?.classList.add("actif");
};
$("copierLien").onclick = async () => {
  const lien = lienCube();
  history.replaceState(null, "", lien);
  try { await navigator.clipboard.writeText(lien); $("lienCopie").textContent = "Lien copié : il rouvre cette vue."; }
  catch (_) { $("lienCopie").textContent = "Copiez l'adresse de la page : elle rouvre cette vue."; }
  setTimeout(() => { $("lienCopie").textContent = ""; }, 4000);
};

/* ---------- Question en français ---------- */
/* Analyse locale, par règles : aucun service externe. Elle reconnaît les axes, les types de mouvement, la période,
   la comparaison, le tri, les classes et les valeurs connues (familles, sites, magasins), puis règle le cube. */
const sansAccents = t => t.normalize("NFD").replace(/[̀-ͯ]/g, "").toLowerCase();
const MOTS_AXES = [
  ["FAMILLE", /\bfamilles?\b/], ["ARTICLE", /\b(articles?|references?|pieces?|produits?)\b/], ["SITE", /\b(sites?|usines?|divisions?)\b/],
  ["MAGASIN", /\b(magasins?|emplacements?)\b/], ["TYPE_MOUVEMENT", /\btypes?( de mouvements?)?\b/], ["ANNEE", /\b(annees?|annuel(le)?s?|ans?)\b/],
  ["MOIS", /\b(mois|mensuel(le)?s?)\b/], ["SEGMENT", /\bsegments?\b/], ["CLASSE_ABC", /\b(classes? abc|abc)\b/],
  ["CLASSE_XYZ", /\b(classes? xyz|xyz)\b/], ["ETAT_STOCK", /\b(situations?|etats?) du stock\b/],
];
const MOTS_TYPES = [
  ["CONSOMMATION", /\bconsomm/], ["VENTE", /\b(vend|ventes?|vendu)/], ["RECEPTION", /\b(recep|recu|achat|entrees?\b)/],
  ["TRANSFERT", /\btransfer/], ["AJUSTEMENT", /\b(ajust|inventaire|ecarts?\b|rebuts?)/],
];
const MOIS_NOMS = ["janvier", "fevrier", "mars", "avril", "mai", "juin", "juillet", "aout", "septembre", "octobre", "novembre", "decembre"];
const valeursConnues = {};

function comprendre(question) {
  const t = sansAccents(question), etat = structuredClone(ETAT_VIDE);
  // Axes : les mots qui suivent « par », « chaque », « quels »… (« la famille X » est un filtre, pas un axe), dans
  // l'ordre de la phrase.
  const AMORCE = /(^\s*|(\bpar|\bchaque|\bselon|\bquel(le)?s?|\bles( \d+)?( plus| moins)?|\btop( \d+)?|\bdes|\bet)\s+)$/;
  const trouves = [];
  for (const [d, re] of MOTS_AXES) {
    const g = new RegExp(re.source, "g");
    for (let m; (m = g.exec(t));) {
      if (AMORCE.test(t.slice(Math.max(0, m.index - 16), m.index))) { trouves.push([d, m.index]); break; }
    }
  }
  etat.axes = trouves.sort((a, b) => a[1] - b[1]).map(([d]) => d);
  if (etat.axes.includes("CLASSE_ABC") && etat.axes.includes("SEGMENT")) etat.axes.splice(etat.axes.indexOf("CLASSE_ABC"), 1);
  // Types de mouvement.
  if (/entrees? et (les )?sorties|tous les mouvements/.test(t)) { etat.types = []; if (!etat.axes.includes("TYPE_MOUVEMENT")) etat.axes.push("TYPE_MOUVEMENT"); }
  else {
    etat.types = MOTS_TYPES.filter(([, re]) => re.test(t)).map(([k]) => k);
    if (/\bsorties?\b/.test(t) && !etat.types.length) etat.types = ["CONSOMMATION", "VENTE"];
  }
  // Valeurs connues : familles, sites, magasins ; situations du stock ; segments et classes.
  for (const [d, vals] of Object.entries(valeursConnues)) {
    const v = vals.filter(x => x.length > 1 && new RegExp(`(^|[^a-z0-9])${sansAccents(x).replace(/[.*+?^${}()|[\]\\]/g, "\\$&")}([^a-z0-9]|$)`).test(t));
    if (v.length && !(v.length === vals.length)) { etat.filtres[d] = v; etat.axes = etat.axes.filter(a => a !== d || v.length > 1); }
  }
  for (const [k, re] of [["SURSTOCK", /surstock/], ["RUPTURE", /rupture/], ["DORMANT", /dormant/]]) if (re.test(t)) etat.filtres.ETAT_STOCK = [...(etat.filtres.ETAT_STOCK || []), k];
  if (etat.filtres.ETAT_STOCK) etat.axes = etat.axes.filter(a => a !== "ETAT_STOCK");
  const seg = t.match(/\b(?:segments?|articles?|references?)\s+([abc][xyz])\b/) || t.match(/\b([abc][xyz])\b/);
  if (seg) { etat.filtres.SEGMENT = [seg[1].toUpperCase()]; etat.axes = etat.axes.filter(a => a !== "SEGMENT"); }
  else {
    const cl = t.match(/\b(?:classe|articles?|references?)\s+([abc])\b/);
    if (cl) { etat.filtres.CLASSE_ABC = [cl[1].toUpperCase()]; etat.axes = etat.axes.filter(a => a !== "CLASSE_ABC"); }
  }
  const code = question.match(/\b(?:article|reference|référence|code)\s+([A-Za-z0-9][\w.-]*\d[\w.-]*)/i);
  if (code) { etat.filtres.ARTICLE = [code[1]]; etat.axes = etat.axes.filter(a => a !== "ARTICLE"); }
  // Période.
  const fin = cube.etat?.derniereDate;
  const finD = fin ? new Date(fin + "T12:00:00") : new Date();
  const n = t.match(/(\d+)\s+derniers?\s+mois/);
  const an = t.match(/\b(?:en|sur|annee)\s+(20\d\d)\b/);
  const moisNom = MOIS_NOMS.findIndex(m => new RegExp(`\\b(en|de|d')\\s*${m}\\b`).test(t));
  const trimestre = t.match(/\b(?:t|trimestre\s*)([1-4])\b|\b(premier|deuxieme|second|troisieme|quatrieme)\s+trimestre/);
  if (n && fin) Object.assign(etat, { du: iso(new Date(finD.getFullYear(), finD.getMonth() - Number(n[1]), finD.getDate() + 1, 12)), au: fin });
  else if (/(ce|dernier) trimestre/.test(t) && fin) Object.assign(etat, { du: iso(new Date(finD.getFullYear(), finD.getMonth() - 3, finD.getDate() + 1, 12)), au: fin });
  else if (/(cette annee|12 derniers mois|sur un an|derniere annee)/.test(t) && fin) Object.assign(etat, { du: iso(new Date(finD.getFullYear() - 1, finD.getMonth(), finD.getDate() + 1, 12)), au: fin });
  else if (/(ce|dernier) mois\b/.test(t) && fin) Object.assign(etat, { du: fin.slice(0, 8) + "01", au: fin });
  else if (trimestre) {
    const q = trimestre[1] ? Number(trimestre[1]) : { premier: 1, deuxieme: 2, second: 2, troisieme: 3, quatrieme: 4 }[trimestre[2]];
    const y = an ? Number(an[1]) : finD.getFullYear();
    Object.assign(etat, { du: iso(new Date(y, 3 * (q - 1), 1, 12)), au: iso(new Date(y, 3 * q, 0, 12)) });
  } else if (moisNom >= 0) {
    const y = an ? Number(an[1]) : finD.getFullYear();
    Object.assign(etat, { du: iso(new Date(y, moisNom, 1, 12)), au: iso(new Date(y, moisNom + 1, 0, 12)) });
  } else if (an) Object.assign(etat, { du: `${an[1]}-01-01`, au: `${an[1]}-12-31` });
  // Comparaison.
  if (/(contre|par rapport|compar|\bvs\b|versus)/.test(t)) {
    etat.comparer = /(an dernier|annee (derniere|precedente)|un an avant|l'an passe|n-1)/.test(t) ? "annee" : "precedente";
    if (!etat.du && fin) Object.assign(etat, { du: iso(new Date(finD.getFullYear(), finD.getMonth() - 3, finD.getDate() + 1, 12)), au: fin });
  }
  // Mesure et tri.
  if (/(nombre de mouvements|combien de mouvements|mouvemente|le plus souvent|frequen)/.test(t)) etat.mesure = "nbMouvements";
  else if (/\b(quantite|volume|unites|pieces)\b/.test(t) && !/\bvaleur\b/.test(t)) etat.mesure = "quantite";
  if (/\b(le|les) moins\b/.test(t)) etat.tri = [etat.mesure, 1];
  else if (/(\b(le|les) plus\b|\btop\b|plus gros|principa|classement|qui consomment|qui vendent)/.test(t)) etat.tri = [etat.mesure, -1];
  if (etat.tri && etat.comparer) etat.tri = ["a", -1];
  if (/(graphique|courbe|evolution|tendance)/.test(t)) etat.graphique = true;
  if (/(en colonnes?|croise|tableau croise)/.test(t) && etat.axes.length > 1) etat.colonnes = etat.axes.includes("MOIS") && etat.axes[0] !== "MOIS" ? "MOIS" : etat.axes[1];
  if (etat.axes.length > 1 && !etat.tri && !etat.colonnes && !etat.comparer) etat.sousTotaux = true;
  const reconnu = etat.axes.length || etat.types.length || etat.du || Object.keys(etat.filtres).length || etat.comparer;
  return reconnu ? etat : null;
}

/** Ce que la question a donné, en clair, pour que l'utilisateur vérifie qu'il a été compris. */
function resumeCompris(e) {
  const morceaux = [];
  morceaux.push(e.axes.length ? `<span>par</span> ${e.axes.map(a => `<b>${esc(AXES[a][0])}</b>`).join(" › ")}` : "<span>un seul total</span>");
  morceaux.push(e.types.length ? e.types.map(k => `<b>${esc(TYPES[k][0])}</b>`).join(", ") : "<span>tous les mouvements</span>");
  for (const [d, v] of Object.entries(e.filtres)) morceaux.push(`<span>${esc(AXES[d][0])}</span> = ${v.map(x => valeurHtml(d, x)).join(", ")}`);
  if (e.du) morceaux.push(`${dateFr.format(new Date(e.du + "T12:00:00"))} – ${dateFr.format(new Date(e.au + "T12:00:00"))}`);
  if (e.comparer) morceaux.push(e.comparer === "annee" ? "<span>comparé à l'année d'avant</span>" : "<span>comparé à la période précédente</span>");
  if (e.colonnes) morceaux.push(`<span>en colonnes :</span> <b>${esc(AXES[e.colonnes][0])}</b>`);
  if (e.graphique) morceaux.push("<span>avec un graphique</span>");
  if (e.tri) morceaux.push(e.tri[1] < 0 ? "<span>du plus grand au plus petit</span>" : "<span>du plus petit au plus grand</span>");
  return "<span>Compris :</span> " + morceaux.join(" · ");
}

$("formComprendre").onsubmit = e => {
  e.preventDefault();
  const q = $("question").value.trim(); if (!q) return;
  const etat = comprendre(q);
  if (!etat) {
    $("compris").innerHTML = "<span>Je n'ai pas compris. Essayez par exemple :</span> « <span data-sans-traduction>consommation par famille et par mois en 2025</span> », "
      + "« <span data-sans-traduction>articles en surstock les plus vendus</span> », « <span data-sans-traduction>ventes par site ce trimestre contre le précédent</span> ».";
    return;
  }
  $("compris").innerHTML = resumeCompris(etat);
  appliquer(etat);
};

/** Valeurs des axes nommés dans les questions : lues une fois. */
async function chargerValeursConnues() {
  for (const d of ["FAMILLE", "SITE", "MAGASIN"]) {
    try {
      const r = await poster("/api/cube", { dimensions: [d], types: [], sousTotaux: false });
      valeursConnues[d] = r.cellules.map(c => c.coordonnees[d]).filter(v => v && !v.startsWith("("));
    } catch (_) { /* sans ces valeurs, la question reste comprise sans filtre */ }
  }
}

/** Appelé par la page une fois le modèle interne chargé. */
async function demarrerCube() {
  [cube.etat, notesArticles] = await Promise.all([appel("/api/etat").catch(() => null), appel("/api/notes").catch(() => [])]);
  chargerValeursConnues();
  const partage = lireLien();
  if (partage) { appliquer(partage); $("cube").scrollIntoView(); }
  else { dessinerReglages(); interroger(); }
}
