"use strict";
/*
 * Compte rendu de démonstration : à la sortie de l'heure de démonstration, ce qui a été vu sur les données du
 * dirigeant, ce qui l'a fait réagir, ses priorités et la suite convenue, en un e-mail prêt à envoyer. Le prospect
 * avance d'une étape et sa relance est datée.
 *
 * Rien ne part seul : l'e-mail est copié ou ouvert dans la messagerie de l'utilisateur. Gardé dans ce navigateur.
 * Ce fichier n'a pas de dépendance : il est testé sous Node (src/test/js).
 */
(function (racine) {
  const CLE = "koob.demo";
  const NB_MAX = 100;
  const DATE = /^\d{4}-\d{2}-\d{2}$/;
  /** Chiffres clés que l'on peut citer, lus dans la synthèse de l'analyse (/api/analyse). */
  const CHIFFRES = {
    VALEUR_STOCK: { libelle: "Valeur du stock", champ: "valeurStockActuel", type: "euros" },
    SURSTOCK: { libelle: "Surstock", champ: "surstockValeur", type: "euros", nombre: "nbArticlesEnSurstock", detail: "articles concernés" },
    DORMANT: { libelle: "Stock dormant", champ: "stockDormantValeur", type: "euros", nombre: "nbArticlesDormants", detail: "articles sans mouvement" },
    TRESORERIE: { libelle: "Trésorerie libérable", champ: "tresorerieLiberee", type: "euros" },
    GAIN: { libelle: "Gain annuel estimé", champ: "gainAnnuel", type: "euros" },
    SERVICE: { libelle: "Taux de service observé", champ: "tauxServiceObserveGlobal", type: "taux" },
    RUPTURES: { libelle: "Articles en rupture sur la période", champ: "nbArticlesAvecRupture", type: "nombre" },
  };
  const PAR_DEFAUT = ["VALEUR_STOCK", "SURSTOCK", "TRESORERIE", "SERVICE"];

  const fini = v => typeof v === "number" && Number.isFinite(v);
  const lignes = s => String(s ?? "").split("\n").map(l => l.replace(/^\s*[-•*]\s*/, "").trim()).filter(Boolean);
  const coupe = (s, n) => s.length > n ? s.slice(0, n - 1) + "…" : s;

  /** Chiffres retenus, dans l'ordre du catalogue, avec leur valeur ; ceux que la synthèse ne donne pas sont omis. */
  function chiffres(synthese, codes = PAR_DEFAUT) {
    return Object.entries(CHIFFRES).filter(([c, d]) => codes.includes(c) && fini(synthese?.[d.champ]))
      .map(([c, d]) => ({ code: c, libelle: d.libelle, type: d.type, valeur: synthese[d.champ],
        nombre: d.nombre && fini(synthese[d.nombre]) ? synthese[d.nombre] : null, detail: d.detail ?? null }));
  }

  /** Compte rendu relu du navigateur : champs connus, textes bornés, dates valides ; sinon un compte rendu vide. */
  function relire(brut) {
    const b = brut && typeof brut === "object" ? brut : {};
    const texte = (v, n) => typeof v === "string" ? v.slice(0, n) : "";
    const date = v => typeof v === "string" && DATE.test(v) && !Number.isNaN(Date.parse(v)) ? v : null;
    return {
      prospectId: typeof b.prospectId === "string" && /^prospect-[a-z0-9-]{1,80}$/.test(b.prospectId) ? b.prospectId : null,
      entreprise: texte(b.entreprise, 120), contact: texte(b.contact, 120), date: date(b.date), participants: texte(b.participants, 300),
      reactions: texte(b.reactions, 2000), priorites: texte(b.priorites, 2000), objections: texte(b.objections, 2000),
      suite: texte(b.suite, 200), suiteLe: date(b.suiteLe), signature: texte(b.signature, 200),
      chiffres: Array.isArray(b.chiffres) ? b.chiffres.filter(c => Object.hasOwn(CHIFFRES, c)) : [...PAR_DEFAUT],
    };
  }

  /**
   * E-mail de suite : objet et corps en texte brut. « format » met en forme montants, taux et dates ; « t » traduit les
   * phrases fixes. Les rubriques vides sont omises.
   */
  function courriel(cr, liste, { euros, pourcent, date, nombre = String, t = x => x }) {
    const objet = [cr.date ? `${t("Suite à notre démonstration du")} ${date(cr.date)}` : t("Suite à notre démonstration"), cr.entreprise ? `· ${cr.entreprise}` : ""].filter(Boolean).join(" ");
    const c = [cr.contact ? `${t("Bonjour")} ${cr.contact},` : `${t("Bonjour")},`, "",
      cr.date ? `${t("Merci pour le temps accordé le")} ${date(cr.date)}. ${t("Voici ce que nous avons vu ensemble sur vos données.")}`
        : `${t("Merci pour le temps accordé.")} ${t("Voici ce que nous avons vu ensemble sur vos données.")}`];
    const rubrique = (titre, items) => { if (items.length) c.push("", titre, ...items.map(i => `- ${i}`)); };
    rubrique(t("Les chiffres clés :"), liste.map(x => `${t(x.libelle)} : ${x.type === "euros" ? euros(x.valeur) : x.type === "taux" ? pourcent(x.valeur) : nombre(x.valeur)}`
      + (x.nombre != null ? ` (${nombre(x.nombre)} ${t(x.detail)})` : "")));
    rubrique(t("Ce qui vous a fait réagir :"), lignes(cr.reactions));
    rubrique(t("Vos priorités :"), lignes(cr.priorites));
    rubrique(t("Vos questions, et nos réponses :"), lignes(cr.objections));
    if (cr.suite.trim()) c.push("", `${t("Prochaine étape :")} ${cr.suite.trim()}${cr.suiteLe ? ` (${date(cr.suiteLe)})` : ""}.`);
    c.push("", t("Bien cordialement,"), ...(cr.signature.trim() ? lignes(cr.signature) : []));
    return { objet, corps: c.join("\n") };
  }

  /** Lien mailto sans destinataire : la messagerie de l'utilisateur s'ouvre, c'est lui qui envoie. */
  const mailto = ({ objet, corps }) => `mailto:?subject=${encodeURIComponent(objet)}&body=${encodeURIComponent(corps)}`;

  /**
   * Ce que le compte rendu change au prospect : l'étape passe à « démonstration faite » si elle était avant (jamais en
   * arrière, jamais pour un prospect signé ou perdu), la suite devient sa prochaine action et sa date sa relance, et un
   * résumé daté s'ajoute à ses notes.
   */
  function pourProspect(p, cr, { etapes, aujourdhui }) {
    const ordre = Object.keys(etapes);
    const close = p.etape === "SIGNE" || p.etape === "PERDU";
    const etape = !close && ordre.indexOf(p.etape) < ordre.indexOf("DEMO") ? "DEMO" : p.etape;
    const resume = [`Démonstration du ${cr.date ?? aujourdhui}${cr.participants.trim() ? ` (${cr.participants.trim()})` : ""}`, ...lignes(cr.reactions).slice(0, 3).map(l => `- ${l}`)].join("\n");
    const notes = coupe([p.notes?.trim(), resume].filter(Boolean).join("\n\n"), 2000);
    return { etape, notes, prochaineAction: cr.suite.trim() ? coupe(cr.suite.trim(), 200) : p.prochaineAction,
      relance: cr.suiteLe ?? p.relance };
  }

  /* ---------- Stockage : un compte rendu par prospect (ou « libre »), dans ce navigateur ---------- */
  const stockage = () => { try { return racine.localStorage ?? null; } catch (_) { return null; } };
  function tous() {
    try { const b = JSON.parse(stockage()?.getItem(CLE) ?? "{}"); return b && typeof b === "object" && !Array.isArray(b) ? b : {}; } catch (_) { return {}; }
  }
  const charger = cle => relire(tous()[cle]);
  function enregistrer(cle, cr) {
    const t = tous();
    delete t[cle];
    const entrees = [...Object.entries(t), [cle, relire(cr)]].slice(-NB_MAX);
    stockage()?.setItem(CLE, JSON.stringify(Object.fromEntries(entrees)));
  }

  const api = { CLE, CHIFFRES, PAR_DEFAUT, chiffres, relire, courriel, mailto, pourProspect, charger, enregistrer };
  if (typeof module !== "undefined" && module.exports) module.exports = api;
  racine.koobCompteRenduDemo = api;
})(typeof window !== "undefined" ? window : globalThis);
