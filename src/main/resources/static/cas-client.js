"use strict";
/*
 * Cas client anonymisé : la fiche avant / après d'un accompagnement, à montrer à un prospect sans trahir le client.
 *
 * Le nom de l'entreprise laisse place au secteur et à une classe de taille ; les montants sont arrondis à deux chiffres
 * significatifs (ou retirés), les écarts donnés en pourcentage entier et le service en points entiers. Les textes
 * libres sont relus contre une liste de noms à ne jamais citer, le nom du client en tête.
 *
 * Ce fichier n'a pas de dépendance : il est testé sous Node (src/test/js).
 */
(function (racine) {
  /** Indicateurs du suivi, dans l'ordre de la fiche ; « baisser » : un progrès est une baisse. */
  const INDICATEURS = [
    { code: "VALEUR_STOCK", champ: "valeurStock", libelle: "Valeur du stock", baisser: true, taux: false },
    { code: "SURSTOCK", champ: "surstockValeur", libelle: "Surstock", baisser: true, taux: false },
    { code: "STOCK_DORMANT", champ: "stockDormantValeur", libelle: "Stock dormant", baisser: true, taux: false },
    { code: "TAUX_SERVICE", champ: "tauxService", libelle: "Taux de service", baisser: false, taux: true },
  ];

  /** Classes de taille proposées à la place du nom (effectif salarié, catégories usuelles). */
  const TAILLES = {
    TPE: "moins de 10 salariés",
    PETITE: "10 à 49 salariés",
    MOYENNE: "50 à 249 salariés",
    ETI: "250 à 4 999 salariés",
    GRANDE: "5 000 salariés et plus",
  };

  const fini = v => typeof v === "number" && Number.isFinite(v);

  /** Deux chiffres significatifs : 2 375 132 → 2 400 000 ; 0 et les valeurs absentes restent telles quelles. */
  function arrondi(v) {
    if (!fini(v) || v === 0) return fini(v) ? 0 : null;
    const p = Math.pow(10, Math.floor(Math.log10(Math.abs(v))) - 1);
    return Math.round(v / p) * p;
  }

  /** Écart relatif (après − avant) / avant, arrondi au pour cent ; absent si l'avant est nul ou négatif. */
  function variation(avant, apres) {
    if (!fini(avant) || !fini(apres) || avant <= 0) return null;
    return Math.round((apres - avant) / avant * 100) / 100;
  }

  /**
   * Résultats avant / après d'un suivi (/api/suivi) : la référence de l'engagement face au dernier relevé. Chaque
   * ligne : { code, libelle, taux, avant, apres, ecart, progres } — montants arrondis (ou null sans montants), service
   * en pour cent entier, écart relatif pour un montant, en points entiers pour le service ; « progres » dit si l'écart
   * va dans le bon sens. Un indicateur sans valeur avant ou après, ou dans « masques », est omis.
   */
  function resultats(suivi, { montants = true, masques = [] } = {}) {
    const ref = suivi?.engagement?.reference, act = suivi?.actuel;
    if (!ref || !act) return [];
    return INDICATEURS.filter(i => !masques.includes(i.code) && fini(ref[i.champ]) && fini(act[i.champ])).map(i => {
      const a = ref[i.champ], b = act[i.champ];
      if (i.taux) {
        const avant = Math.round(a * 100), apres = Math.round(b * 100);
        return { code: i.code, libelle: i.libelle, taux: true, avant, apres, ecart: apres - avant, progres: apres > avant };
      }
      const ecart = variation(a, b);
      return { code: i.code, libelle: i.libelle, taux: false, avant: montants ? arrondi(a) : null, apres: montants ? arrondi(b) : null,
        ecart, progres: ecart != null && ecart < 0 };
    }).filter(r => r.ecart != null);
  }

  /** Trésorerie libérée : baisse de la valeur du stock, arrondie ; null sans baisse. */
  function tresorerie(suivi) {
    const a = suivi?.engagement?.reference?.valeurStock, b = suivi?.actuel?.valeurStock;
    return fini(a) && fini(b) && a > b ? arrondi(a - b) : null;
  }

  /** Mois d'accompagnement mesurés : du début à la date des dernières données (le mois en cours du suivi). */
  const duree = suivi => Math.max(0, Math.trunc(suivi?.moisEnCours ?? 0));

  /**
   * Titre proposé : deux progrès en mots simples (« −13 % de valeur du stock et +5 points de service en 4 mois »), la
   * valeur du stock et le service d'abord (ce que lit un dirigeant), puis le plus net des autres. Sans progrès, un
   * titre neutre.
   */
  function titreAuto(lignes, mois, t = x => x) {
    const force = r => (r.code === "VALEUR_STOCK" || r.code === "TAUX_SERVICE" ? 10 : 0) + (r.taux ? r.ecart / 100 : -r.ecart);
    const nets = lignes.filter(r => r.progres).sort((x, y) => force(y) - force(x)).slice(0, 2);
    const fin = mois > 0 ? ` ${t(`en ${mois} mois`)}` : "";
    if (!nets.length) return t("Un accompagnement de la chaîne d'approvisionnement") + fin;
    return nets.map(r => t(r.taux ? `+${r.ecart} points de service` : `−${Math.abs(Math.round(r.ecart * 100))} % de ${r.libelle.toLowerCase()}`))
      .join(` ${t("et")} `) + fin;
  }

  const plier = s => String(s ?? "").normalize("NFD").replace(/[\u0300-\u036f]/g, "").toLowerCase().replace(/[^a-z0-9]+/g, " ").trim();

  /**
   * Noms à ne jamais citer qui apparaissent dans les textes : comparaison sans casse ni accent, sur des mots entiers
   * (« Dupont » est trouvé dans « chez DUPONT SA », pas dans « Dupontel »). Les noms de moins de trois caractères sont
   * ignorés, faute de pouvoir les distinguer d'un mot courant.
   */
  function fuites(textes, noms) {
    const corpus = textes.map(x => ` ${plier(x)} `);
    return [...new Set(noms.map(n => String(n ?? "").trim()).filter(n => plier(n).length >= 3))]
      .filter(n => corpus.some(c => c.includes(` ${plier(n)} `)));
  }

  /** Texte brut de la fiche, à coller dans un e-mail ou un message. */
  function texte(c, lignes, { format, t = x => x }) {
    const l = [c.titre, [c.secteur, TAILLES[c.taille] && t(TAILLES[c.taille])].filter(Boolean).join(" · "), ""];
    if (c.contexte) l.push(c.contexte.trim(), "");
    for (const r of lignes) {
      l.push(r.taux ? `${t(r.libelle)} : ${r.avant} % → ${r.apres} % (${r.ecart >= 0 ? "+" : "−"}${Math.abs(r.ecart)} ${t("points")})`
        : `${t(r.libelle)} : ${r.avant != null ? `${format(r.avant)} → ${format(r.apres)} ` : ""}(${r.ecart >= 0 ? "+" : "−"}${Math.abs(Math.round(r.ecart * 100))} %)`);
    }
    if (c.leviers) l.push("", c.leviers.trim());
    if (c.temoignage) l.push("", `« ${c.temoignage.trim()} »${c.fonction ? ` — ${c.fonction.trim()}` : ""}`);
    return l.join("\n").replace(/\n{3,}/g, "\n\n").trim();
  }

  const api = { INDICATEURS, TAILLES, arrondi, variation, resultats, tresorerie, duree, titreAuto, fuites, texte };
  if (typeof module !== "undefined" && module.exports) module.exports = api;
  racine.koobCasClient = api;
})(typeof window !== "undefined" ? window : globalThis);
