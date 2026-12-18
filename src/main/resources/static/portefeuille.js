"use strict";
/*
 * Portefeuille du consultant : une fiche de suivi par client accompagné, gardée dans ce navigateur. Une fiche résume
 * le suivi d'accompagnement (objectifs, dates, prochaine revue, actions en retard) sans aucune donnée article : elle
 * vient de la page de suivi du client (bouton « Ajouter au portefeuille », puis mise à jour à chaque visite) ou d'un
 * fichier .json envoyé par un client qui tient koob sur son poste. Rien n'est envoyé à un serveur.
 *
 * Fonctions pures testées sous Node (src/test/js) ; le stockage passe par localStorage quand il existe.
 */
(function (racine) {
  const FORMAT = "koob-fiche-suivi", VERSION = 1, CLE = "koob.portefeuille";
  const NB_FICHES_MAX = 200;
  /** Seuils des alertes, en jours. */
  const JOURS_DONNEES_ANCIENNES = 45, JOURS_REVUE_PROCHE = 7, JOURS_RENOUVELLEMENT = 60;
  const INDICATEURS = ["VALEUR_STOCK", "SURSTOCK", "STOCK_DORMANT", "TAUX_SERVICE"];
  const STATUTS = ["ATTEINT", "DANS_LA_TRAJECTOIRE", "EN_RETARD", "NON_MESURABLE"];
  const DATE = /^\d{4}-\d{2}-\d{2}$/, MOIS = /^\d{4}-\d{2}$/;

  class FicheInvalide extends Error {}

  const jours = (de, a) => Math.round((Date.parse(a + "T00:00:00Z") - Date.parse(de + "T00:00:00Z")) / 864e5);
  /** Identifiant d'une fiche : le client (sans casse ni accents) et le début de son accompagnement. */
  const identifiant = (client, debut) => `${String(client ?? "").normalize("NFD").replace(/[\u0300-\u036f]/g, "").toLowerCase().replace(/[^a-z0-9]+/g, "-").replace(/^-|-$/g, "") || "client"}@${debut}`;

  /**
   * Fiche de suivi tirée de la page de suivi : le suivi (/api/suivi), le bilan du plan d'actions et ce qu'il faut
   * garder à côté (forfait mensuel, lien d'accès en version hébergée, source).
   */
  function fiche(suivi, bilan, { forfait = null, lien = null, source = "local", aujourdhui, origine = racine.location?.origin ?? null } = {}) {
    const e = suivi?.engagement;
    if (!e) throw new FicheInvalide("Aucun accompagnement engagé");
    const recents = [...(suivi.comptesRendus ?? [])].sort((a, b) => b.mois.localeCompare(a.mois));
    return valider({
      format: FORMAT, version: VERSION, id: identifiant(e.client, e.debut), client: e.client, consultant: e.consultant,
      debut: e.debut, fin: finDe(e.debut, e.dureeMois), dureeMois: e.dureeMois, moisEnCours: suivi.moisEnCours,
      donneesAu: suivi.actuel?.au ?? null,
      objectifs: (suivi.objectifs ?? []).map(o => ({ indicateur: o.indicateur, reference: o.reference, actuel: o.actuel, cible: o.cible,
        avancement: o.avancement, statut: o.statut })),
      dernierCompteRendu: recents[0]?.mois ?? null,
      prochaineRevue: recents.find(c => c.prochaineRevue)?.prochaineRevue ?? null,
      actions: { ouvertes: bilan?.nbOuvertes ?? null, enRetard: bilan?.nbEnRetard ?? null },
      forfait, lien, source, misAJour: aujourdhui,
    }, origine);
  }

  /** Fin d'un accompagnement : le début plus sa durée, au dernier jour du mois si besoin (31 janvier + 1 mois → 28 février). */
  function finDe(debut, dureeMois) {
    const [a, m, j] = debut.split("-").map(Number), k = m - 1 + dureeMois, an = a + Math.floor(k / 12), mm = k % 12;
    const dernier = new Date(Date.UTC(an, mm + 1, 0)).getUTCDate();
    return `${an}-${String(mm + 1).padStart(2, "0")}-${String(Math.min(j, dernier)).padStart(2, "0")}`;
  }

  const texte = (v, max, nom) => {
    if (v == null) return "";
    if (typeof v !== "string") throw new FicheInvalide(`${nom} : texte attendu`);
    if (v.length > max) throw new FicheInvalide(`${nom} trop long`);
    return v.trim();
  };
  const date = (v, nom, motif = DATE) => {
    if (v == null || v === "") return null;
    if (typeof v !== "string" || !motif.test(v) || Number.isNaN(Date.parse(motif === MOIS ? v + "-01" : v))) throw new FicheInvalide(`${nom} : date invalide`);
    return v;
  };
  const nombre = (v, nom) => {
    if (v == null) return null;
    if (typeof v !== "number" || !Number.isFinite(v)) throw new FicheInvalide(`${nom} : nombre attendu`);
    return v;
  };

  /**
   * Fiche vérifiée champ par champ, réduite à ce qui est connu : un fichier reçu ne peut rien apporter d'autre. Un
   * lien d'accès n'est gardé que s'il mène à la même adresse que cette page (sinon il est retiré).
   */
  function valider(f, origine = null) {
    if (!f || typeof f !== "object" || f.format !== FORMAT) throw new FicheInvalide("Ce fichier n'est pas une fiche de suivi koob");
    if (f.version !== VERSION) throw new FicheInvalide("Version de fiche inconnue");
    const debut = date(f.debut, "Début");
    if (!debut) throw new FicheInvalide("Début : date invalide");
    const dureeMois = nombre(f.dureeMois, "Durée");
    if (!Number.isInteger(dureeMois) || dureeMois < 1 || dureeMois > 36) throw new FicheInvalide("Durée : de 1 à 36 mois");
    const client = texte(f.client, 120, "Client");
    const objectifs = Array.isArray(f.objectifs) ? f.objectifs : [];
    if (objectifs.length > INDICATEURS.length) throw new FicheInvalide("Objectifs : quatre au plus");
    const lien = typeof f.lien === "string" && origine != null && f.lien.startsWith(origine + "/#k=") && /^[\w.#=&:/-]+$/.test(f.lien) ? f.lien : null;
    return {
      format: FORMAT, version: VERSION, id: identifiant(client, debut), client, consultant: texte(f.consultant, 80, "Consultant"),
      debut, fin: finDe(debut, dureeMois), dureeMois,
      moisEnCours: Math.max(0, Math.min(dureeMois, Math.trunc(nombre(f.moisEnCours, "Mois en cours") ?? 0))),
      donneesAu: date(f.donneesAu, "Données au"),
      objectifs: objectifs.map(o => {
        if (!o || !INDICATEURS.includes(o.indicateur) || !STATUTS.includes(o.statut)) throw new FicheInvalide("Objectif invalide");
        return { indicateur: o.indicateur, reference: nombre(o.reference, "Référence"), actuel: nombre(o.actuel, "Actuel"),
          cible: nombre(o.cible, "Cible"), avancement: nombre(o.avancement, "Avancement"), statut: o.statut };
      }),
      dernierCompteRendu: date(f.dernierCompteRendu, "Dernier compte rendu", MOIS),
      prochaineRevue: date(f.prochaineRevue, "Prochaine revue"),
      actions: { ouvertes: nombre(f.actions?.ouvertes, "Actions ouvertes"), enRetard: nombre(f.actions?.enRetard, "Actions en retard") },
      forfait: (() => { const v = nombre(f.forfait, "Forfait"); if (v != null && v < 0) throw new FicheInvalide("Forfait : nombre positif attendu"); return v; })(),
      lien, source: ["local", "heberge", "fichier"].includes(f.source) ? f.source : "fichier",
      misAJour: date(f.misAJour, "Mise à jour"),
    };
  }

  /** Fiche lue dans un fichier .json reçu : vérifiée, source « fichier », lien d'accès retiré. */
  function lireFiche(texteJson) {
    let brut;
    try { brut = JSON.parse(texteJson); } catch (_) { throw new FicheInvalide("Ce fichier n'est pas une fiche de suivi koob"); }
    return { ...valider(brut), lien: null, source: "fichier" };
  }

  /** Ajoute ou remplace la fiche d'un client ; le forfait et le lien déjà connus sont gardés si la nouvelle n'en a pas. */
  function fusionner(fiches, nouvelle) {
    const ancienne = fiches.find(f => f.id === nouvelle.id);
    const f = ancienne ? { ...nouvelle, forfait: nouvelle.forfait ?? ancienne.forfait, lien: nouvelle.lien ?? ancienne.lien } : nouvelle;
    const liste = [f, ...fiches.filter(x => x.id !== nouvelle.id)];
    if (liste.length > NB_FICHES_MAX) throw new FicheInvalide("Portefeuille plein : deux cents clients au plus");
    return liste;
  }

  /**
   * Ce qui demande l'attention du consultant, du plus urgent au moins urgent : [gravité 1 à 3, code, texte, nombre].
   * Revue dépassée ou à tenir sous sept jours, accompagnement terminé ou à renouveler sous soixante jours, données de
   * plus de quarante-cinq jours, objectifs en retard sur la trajectoire, actions en retard, revue non planifiée.
   */
  function alertes(f, aujourdhui) {
    const liste = [];
    if (f.fin < aujourdhui) liste.push([2, "TERMINE", "Accompagnement terminé"]);
    else if (jours(aujourdhui, f.fin) <= JOURS_RENOUVELLEMENT) liste.push([2, "RENOUVELLEMENT", "Renouvellement à préparer", jours(aujourdhui, f.fin)]);
    if (f.fin >= aujourdhui) {
      if (!f.prochaineRevue) liste.push([1, "SANS_REVUE", "Prochaine revue à fixer"]);
      else if (f.prochaineRevue < aujourdhui) liste.push([3, "REVUE_DEPASSEE", "Revue dépassée", jours(f.prochaineRevue, aujourdhui)]);
      else if (jours(aujourdhui, f.prochaineRevue) <= JOURS_REVUE_PROCHE) liste.push([2, "REVUE_PROCHE", "Revue à tenir cette semaine"]);
      if (!f.donneesAu || jours(f.donneesAu, aujourdhui) > JOURS_DONNEES_ANCIENNES) liste.push([2, "DONNEES_ANCIENNES", "Données à redemander au client", f.donneesAu ? jours(f.donneesAu, aujourdhui) : null]);
    }
    const retard = f.objectifs.filter(o => o.statut === "EN_RETARD").length;
    if (retard) liste.push([2, "OBJECTIFS_EN_RETARD", "Objectifs en retard sur la trajectoire", retard]);
    if (f.actions.enRetard) liste.push([1, "ACTIONS_EN_RETARD", "Actions en retard", f.actions.enRetard]);
    return liste.sort((a, b) => b[0] - a[0]);
  }

  /** Fiches triées : la plus urgente d'abord (somme des gravités), puis la revue la plus proche. */
  function trier(fiches, aujourdhui) {
    const poids = f => alertes(f, aujourdhui).reduce((s, a) => s + a[0], 0);
    return [...fiches].sort((a, b) => poids(b) - poids(a) || (a.prochaineRevue ?? "9999").localeCompare(b.prochaineRevue ?? "9999") || a.client.localeCompare(b.client));
  }

  /**
   * Synthèse du portefeuille : clients actifs (accompagnement pas encore terminé), revenu mensuel récurrent (somme
   * des forfaits des actifs), revues dépassées ou à tenir sous sept jours, renouvellements sous soixante jours et
   * revenu mensuel qu'ils représentent, objectifs par statut.
   */
  function synthese(fiches, aujourdhui) {
    const actifs = fiches.filter(f => f.fin >= aujourdhui);
    const renouveler = actifs.filter(f => jours(aujourdhui, f.fin) <= JOURS_RENOUVELLEMENT);
    const parStatut = Object.fromEntries(STATUTS.map(s => [s, 0]));
    actifs.forEach(f => f.objectifs.forEach(o => parStatut[o.statut]++));
    return {
      nbClients: fiches.length, nbActifs: actifs.length,
      revenuMensuel: actifs.reduce((s, f) => s + (f.forfait ?? 0), 0),
      nbRevues: actifs.filter(f => f.prochaineRevue && jours(aujourdhui, f.prochaineRevue) <= JOURS_REVUE_PROCHE).length,
      nbRenouvellements: renouveler.length, revenuARenouveler: renouveler.reduce((s, f) => s + (f.forfait ?? 0), 0),
      objectifs: parStatut,
    };
  }

  /* ---------- Stockage dans ce navigateur ---------- */
  const stockage = () => { try { return racine.localStorage ?? null; } catch (_) { return null; } };
  function charger() {
    try {
      const brut = JSON.parse(stockage()?.getItem(CLE) ?? "[]");
      const origine = racine.location?.origin ?? null;
      return Array.isArray(brut) ? brut.flatMap(f => { try { return [valider(f, origine)]; } catch (_) { return []; } }) : [];
    } catch (_) { return []; }
  }
  function enregistrer(fiches) { stockage()?.setItem(CLE, JSON.stringify(fiches)); }
  /** Met à jour la fiche d'un client déjà au portefeuille ; ne l'ajoute pas (l'ajout est un geste de l'utilisateur). */
  function rafraichir(nouvelle) {
    const fiches = charger();
    if (!fiches.some(f => f.id === nouvelle.id)) return false;
    enregistrer(fusionner(fiches, nouvelle));
    return true;
  }

  const api = { FORMAT, VERSION, NB_FICHES_MAX, JOURS_DONNEES_ANCIENNES, JOURS_REVUE_PROCHE, JOURS_RENOUVELLEMENT, FicheInvalide,
    identifiant, fiche, finDe, valider, lireFiche, fusionner, alertes, trier, synthese, charger, enregistrer, rafraichir };
  if (typeof module !== "undefined" && module.exports) module.exports = api;
  racine.koobPortefeuille = api;
})(typeof window !== "undefined" ? window : globalThis);
