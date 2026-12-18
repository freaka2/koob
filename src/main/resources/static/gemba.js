"use strict";
/*
 * Gemba walk : la tournée terrain préparée par les données.
 *
 * koob choisit les articles à aller voir et dit pourquoi (surstock, stock dormant, ruptures observées, mauvais
 * emplacement, contrôle d'un article de classe A) ; sur place, on note le stock constaté et ce qu'on voit ; l'écart
 * au stock théorique est chiffré, et chaque observation peut devenir une action du plan (rituel « Gemba walk »).
 *
 * Ce fichier n'a pas de dépendance : il est testé sous Node (src/test/js).
 */
(function (racine) {
  const VERSION = 1;
  /** Motifs de visite, dans l'ordre où ils sont choisis, avec le nombre d'articles retenus au plus. */
  const MOTIFS = {
    SURSTOCK: { libelle: "Surstock", aVoir: "Pourquoi autant ? Lots, commandes en avance, retours", nb: 4 },
    DORMANT: { libelle: "Stock dormant", aVoir: "Encore utile ? État, obsolescence, destination", nb: 3 },
    RUPTURE: { libelle: "Ruptures observées", aVoir: "Où est le stock ? Bord de ligne, encours, réceptions en attente", nb: 3 },
    EMPLACEMENT: { libelle: "Emplacement à revoir", aVoir: "Distance au poste, manutention, place disponible", nb: 2 },
    CONTROLE: { libelle: "Contrôle d'exactitude", aVoir: "Le stock du système est-il le stock réel ?", nb: 2 },
  };
  /** Écart toléré entre stock constaté et stock théorique, en part du théorique, pour juger un stock exact. */
  const TOLERANCE = 0.02;
  /** Disponibilité observée sous laquelle un article compte comme en rupture. */
  const SEUIL_DISPONIBILITE = 0.95;
  const MOTS_BDL = "BDL, BORD, LIGNE, LINE, POU";
  const LONGUEUR_OBSERVATION_MAX = 1000;

  const fini = v => typeof v === "number" && Number.isFinite(v);
  const cle = a => `${a.code}|${a.site ?? ""}`;
  const valeurStock = a => (fini(a.stockFinal) ? a.stockFinal : 0) * (fini(a.prix) ? a.prix : 0);

  /** Emplacement actuel d'après le nom du magasin (mêmes mots que l'écran d'implantation) ; null sans magasin. */
  function emplacementActuel(a, mots = MOTS_BDL) {
    if (!a.magasinActuel) return null;
    const liste = String(mots).split(/[,;]/).map(m => m.trim().toUpperCase()).filter(Boolean);
    return liste.some(m => a.magasinActuel.toUpperCase().includes(m)) ? "BORD_DE_LIGNE" : "MAGASIN";
  }

  /** Candidats de chaque motif, du plus parlant au moins parlant. */
  function candidats(articles, motsBdl) {
    const actifs = articles.filter(a => a && a.code);
    return {
      SURSTOCK: actifs.filter(a => a.gains?.surstockValeur > 0 && !a.gains?.dormant).sort((x, y) => y.gains.surstockValeur - x.gains.surstockValeur),
      DORMANT: actifs.filter(a => a.gains?.dormant && valeurStock(a) > 0).sort((x, y) => valeurStock(y) - valeurStock(x)),
      RUPTURE: actifs.filter(a => !a.sansConsommation && fini(a.disponibiliteObservee) && a.disponibiliteObservee < SEUIL_DISPONIBILITE)
        .sort((x, y) => (x.classeAbc ?? "Z").localeCompare(y.classeAbc ?? "Z") || x.disponibiliteObservee - y.disponibiliteObservee),
      EMPLACEMENT: actifs.filter(a => !a.sansConsommation && a.emplacementCible && emplacementActuel(a, motsBdl) != null
        && emplacementActuel(a, motsBdl) !== a.emplacementCible).sort((x, y) => (y.valeurConsommationAnnuelle ?? 0) - (x.valeurConsommationAnnuelle ?? 0)),
      CONTROLE: actifs.filter(a => a.classeAbc === "A" && valeurStock(a) > 0).sort((x, y) => valeurStock(y) - valeurStock(x)),
    };
  }

  /**
   * Tournée préparée depuis les articles de l'analyse (/api/analyse) : pour chaque motif, les premiers candidats pas
   * encore retenus ; un article retenu une fois garde aussi les autres motifs qui le concernent (le contrôle d'exactitude seulement s'il
   * a été choisi pour cela). Ordre de passage :
   * par magasin, puis par code, pour ne pas revenir sur ses pas. Avec « site », seuls les articles de ce site.
   */
  function preparer(articles, { site = null, motsBdl = MOTS_BDL, aujourdhui, donneesAu = null, nbParMotif = {} } = {}) {
    const c = candidats((articles ?? []).filter(a => site == null || (a.site ?? "") === site), motsBdl);
    const retenus = new Map();
    for (const [motif, d] of Object.entries(MOTIFS)) {
      let n = 0;
      for (const a of c[motif]) {
        if (n >= (nbParMotif[motif] ?? d.nb)) break;
        if (retenus.has(cle(a))) continue;
        retenus.set(cle(a), { a, motif }); n++;
      }
    }
    const lignes = [...retenus.values()].map(({ a, motif }) => ({
      cle: cle(a), code: String(a.code), site: a.site ?? "", designation: a.designation ?? "", unite: a.unite ?? "",
      prix: fini(a.prix) ? a.prix : null, magasin: a.magasinActuel ?? "", stockTheorique: fini(a.stockFinal) ? a.stockFinal : null,
      motifs: [motif, ...Object.keys(MOTIFS).filter(m => m !== motif && m !== "CONTROLE" && c[m].some(x => cle(x) === cle(a)))],
      constate: null, observation: "", actionId: null,
    })).sort((x, y) => x.magasin.localeCompare(y.magasin) || x.code.localeCompare(y.code));
    return { version: VERSION, creeLe: aujourdhui, donneesAu, site, lignes };
  }

  /** Sites des articles, celui qui porte le plus de valeur de stock d'abord : la tournée se fait sur un site. */
  function sites(articles) {
    const v = new Map();
    for (const a of articles ?? []) v.set(a.site ?? "", (v.get(a.site ?? "") ?? 0) + valeurStock(a));
    return [...v.entries()].sort((x, y) => y[1] - x[1] || x[0].localeCompare(y[0])).map(([s]) => s);
  }

  /** Écart constaté − théorique, en quantité ; null tant que rien n'est compté. */
  function ecart(l) {
    return fini(l.constate) && fini(l.stockTheorique) ? l.constate - l.stockTheorique : null;
  }
  /** Stock exact : écart au plus égal à la tolérance du théorique (un théorique nul doit être constaté nul). */
  function exact(l, tolerance = TOLERANCE) {
    const e = ecart(l);
    return e == null ? null : Math.abs(e) <= tolerance * Math.abs(l.stockTheorique) + 1e-9;
  }

  /**
   * Bilan de la tournée : articles comptés, exactitude des stocks (part des comptés exacts), valeur des écarts (somme
   * des écarts absolus au prix, et écart net), observations notées, actions créées.
   */
  function bilan(t, tolerance = TOLERANCE) {
    const comptees = t.lignes.filter(l => ecart(l) != null);
    const justes = comptees.filter(l => exact(l, tolerance));
    const valeur = l => ecart(l) * (l.prix ?? 0);
    return {
      nbLignes: t.lignes.length, nbComptees: comptees.length, nbExactes: justes.length,
      exactitude: comptees.length ? justes.length / comptees.length : null,
      valeurEcartsAbsolus: comptees.reduce((s, l) => s + Math.abs(valeur(l)), 0),
      valeurEcartNet: comptees.reduce((s, l) => s + valeur(l), 0),
      nbObservations: t.lignes.filter(l => l.observation.trim()).length,
      nbActions: t.lignes.filter(l => l.actionId).length,
    };
  }

  const coupe = (s, n) => s.length > n ? s.slice(0, n - 1) + "…" : s;

  /** Action du plan tirée d'une observation : titre court, rituel « Gemba walk », article, échéance sous huit jours. */
  function action(l, { echeance, t = x => x } = {}) {
    const obs = l.observation.trim();
    if (!obs) return null;
    const premiere = obs.split("\n")[0].trim();
    const e = ecart(l);
    const details = [obs, e == null ? "" : `${t("Écart constaté")} : ${e > 0 ? "+" : ""}${e} ${l.unite}`.trim(),
      `${t("Motif de visite")} : ${l.motifs.map(m => t(MOTIFS[m].libelle)).join(", ")}`].filter(Boolean).join("\n");
    return { titre: coupe(`${l.code} · ${premiere}`, 300), responsable: "", echeance, rituel: "GEMBA", code: l.code, site: l.site,
      commentaire: coupe(details, 2000), statut: null };
  }

  /** Tournée relue depuis le navigateur : seuls les champs connus, aux formats attendus ; sinon null. */
  function relire(brut) {
    if (!brut || brut.version !== VERSION || !Array.isArray(brut.lignes) || brut.lignes.length > 100) return null;
    const texte = (v, n) => typeof v === "string" ? v.slice(0, n) : "";
    const nombre = v => fini(v) ? v : null;
    return {
      version: VERSION, creeLe: texte(brut.creeLe, 10), donneesAu: typeof brut.donneesAu === "string" ? brut.donneesAu.slice(0, 10) : null,
      site: typeof brut.site === "string" ? brut.site.slice(0, 40) : null,
      lignes: brut.lignes.filter(l => l && typeof l.code === "string").map(l => ({
        cle: texte(l.cle, 200), code: texte(l.code, 80), site: texte(l.site, 40), designation: texte(l.designation, 200), unite: texte(l.unite, 20),
        prix: nombre(l.prix), magasin: texte(l.magasin, 40), stockTheorique: nombre(l.stockTheorique),
        motifs: Array.isArray(l.motifs) ? l.motifs.filter(m => Object.hasOwn(MOTIFS, m)) : [],
        constate: nombre(l.constate), observation: texte(l.observation, LONGUEUR_OBSERVATION_MAX),
        actionId: typeof l.actionId === "string" && /^action-[\w-]{1,120}$/.test(l.actionId) ? l.actionId : null,
      })),
    };
  }

  const api = { VERSION, MOTIFS, TOLERANCE, SEUIL_DISPONIBILITE, MOTS_BDL, LONGUEUR_OBSERVATION_MAX, emplacementActuel, preparer, sites, ecart, exact, bilan, action, relire };
  if (typeof module !== "undefined" && module.exports) module.exports = api;
  racine.koobGemba = api;
})(typeof window !== "undefined" ? window : globalThis);
