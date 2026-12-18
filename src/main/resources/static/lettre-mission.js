"use strict";
/*
 * Lettre de mission : la proposition acceptée devient le document à signer. Prestations et honoraires viennent de la
 * proposition (jours × tarif journalier, forfaits mensuels), l'échéancier se calcule (acompte à la signature, solde
 * des journées, mensualités du suivi), les clauses se relisent et se modifient.
 *
 * Un modèle à adapter, pas un conseil juridique. Gardé dans ce navigateur. Testé sous Node (src/test/js).
 */
(function (racine) {
  const CLE = "koob.lettreMission";
  const DATE = /^\d{4}-\d{2}-\d{2}$/;
  /** Date AAAA-MM-JJ qui existe au calendrier (Date.parse accepte un 30 février). */
  function dateValide(s) {
    if (typeof s !== "string" || !DATE.test(s)) return false;
    const d = new Date(s + "T00:00:00Z");
    return !Number.isNaN(d.getTime()) && d.toISOString().slice(0, 10) === s;
  }
  const fini = v => typeof v === "number" && Number.isFinite(v);
  const positif = v => fini(v) && v >= 0 ? v : 0;
  const arrondi2 = v => Math.round(v * 100) / 100;

  /** Clauses proposées ; chacune se modifie dans la page. */
  const CLAUSES = {
    contexte: "L'entreprise souhaite réduire son stock sans dégrader le service à ses clients, et installer une conduite des approvisionnements qui tienne dans la durée. La présente mission fait suite au diagnostic réalisé sur ses données et à la proposition qui en découle.",
    engagementsPrestataire: "Le consultant réalise les prestations ci-dessus aux dates convenues avec le client, remet un compte rendu après chaque journée et tient à jour le plan d'actions partagé. Il est tenu à une obligation de moyens.",
    engagementsClient: "Le client désigne un interlocuteur pour la mission, fournit chaque mois les extractions de son ERP (articles, mouvements, commandes) et rend disponibles les personnes concernées aux dates convenues.",
    donnees: "Les données du client restent sur ses postes ou dans un espace qui lui est propre ; les codes et libellés y sont pseudonymisés avant tout envoi. Le consultant s'engage à la confidentialité sur toutes les informations reçues pendant la mission et après son terme, et ne les réutilise pour aucun autre client.",
    resiliation: "Chaque partie peut mettre fin au suivi mensuel à la fin d'un mois, par écrit, avec un préavis d'un mois. Les journées réalisées et les mois commencés restent dus.",
  };

  /**
   * Honoraires d'après les prestations retenues : montant des journées = jours × tarif, montant du suivi = forfait ×
   * mois ; total HT, TVA au taux donné, TTC. Montants au centime.
   */
  function honoraires(proposition, { tva = 0.2 } = {}) {
    const tarif = positif(proposition?.tarif);
    const lignes = (Array.isArray(proposition?.lignes) ? proposition.lignes : []).filter(l => l && l.inclus).map(l => {
      const jours = positif(l.jours), forfait = positif(l.forfait), mois = Math.trunc(positif(l.mois));
      const montantJours = arrondi2(jours * tarif), montantForfait = arrondi2(forfait * mois);
      return { libelle: String(l.libelle ?? "").slice(0, 200), jours, montantJours, forfait, mois, montantForfait, total: arrondi2(montantJours + montantForfait) };
    });
    const totalJours = arrondi2(lignes.reduce((s, l) => s + l.montantJours, 0));
    const totalForfaits = arrondi2(lignes.reduce((s, l) => s + l.montantForfait, 0));
    const totalHT = arrondi2(totalJours + totalForfaits);
    const taux = fini(tva) && tva >= 0 && tva <= 1 ? tva : 0.2;
    return { tarif, lignes, totalJours, totalForfaits, totalHT, tauxTva: taux, tva: arrondi2(totalHT * taux), ttc: arrondi2(totalHT * (1 + taux)),
      nbJours: lignes.reduce((s, l) => s + l.jours, 0) };
  }

  /**
   * Échéancier HT : acompte (part des journées) à la signature, solde des journées à leur réalisation, puis chaque mois
   * la somme des forfaits encore en cours (un forfait de 6 mois compte du mois 1 au mois 6). La somme des échéances
   * vaut le total HT.
   */
  function echeancier(h, { acompte = 0.3 } = {}) {
    const part = fini(acompte) && acompte >= 0 && acompte <= 1 ? acompte : 0.3;
    const liste = [];
    if (h.totalJours > 0) {
      const a = arrondi2(h.totalJours * part);
      if (a > 0) liste.push({ code: "ACOMPTE", libelle: "Acompte à la signature", montant: a });
      liste.push({ code: "SOLDE", libelle: "Solde des journées, à leur réalisation", montant: arrondi2(h.totalJours - a) });
    }
    const nbMois = Math.max(0, ...h.lignes.map(l => l.forfait > 0 ? l.mois : 0));
    for (let m = 1; m <= nbMois; m++) {
      const montant = arrondi2(h.lignes.reduce((s, l) => s + (l.forfait > 0 && l.mois >= m ? l.forfait : 0), 0));
      liste.push({ code: "MOIS", mois: m, libelle: `Suivi, mois ${m}`, montant });
    }
    return liste.filter(e => e.montant > 0);
  }

  /** Ajoute des mois à une date AAAA-MM-JJ ; le jour est ramené au dernier du mois s'il n'existe pas. */
  function plusMois(iso, n) {
    const [a, m, j] = iso.split("-").map(Number), k = m - 1 + n, an = a + Math.floor(k / 12), mm = ((k % 12) + 12) % 12;
    const dernier = new Date(Date.UTC(an, mm + 1, 0)).getUTCDate();
    return { iso: new Date(Date.UTC(an, mm, Math.min(j, dernier))).toISOString().slice(0, 10), ramene: j > dernier };
  }

  /** Mois (AAAA-MM) de la m-ième mensualité : le mois du début pour m = 1. */
  function moisEcheance(debut, m) {
    return dateValide(debut) ? plusMois(debut.slice(0, 8) + "01", m - 1).iso.slice(0, 7) : null;
  }

  /**
   * Date de fin : la veille du même jour, autant de mois plus tard que le plus long des forfaits, ou que le délai de
   * réalisation des journées s'il est plus long (un mois commencé le 15 finit le 14 du mois suivant ; le 31 janvier
   * plus un mois finit le 28 ou 29 février).
   */
  function fin(debut, h, delaiJours = 3) {
    if (!dateValide(debut)) return null;
    const mois = Math.max(0, ...h.lignes.map(l => l.forfait > 0 ? l.mois : 0), h.nbJours > 0 ? Math.max(1, Math.trunc(positif(delaiJours))) : 0);
    if (!mois) return debut;
    const { iso, ramene } = plusMois(debut, mois);
    if (ramene) return iso;
    const d = new Date(iso + "T00:00:00Z");
    d.setUTCDate(d.getUTCDate() - 1);
    return d.toISOString().slice(0, 10);
  }

  /** Réglages et clauses relus du navigateur : champs connus, textes bornés, taux et dates valides. */
  function relire(brut) {
    const b = brut && typeof brut === "object" ? brut : {};
    const texte = (v, n, defaut = "") => typeof v === "string" ? v.slice(0, n) : defaut;
    const taux = (v, d) => fini(v) && v >= 0 && v <= 1 ? v : d;
    return {
      prestataire: texte(b.prestataire, 200), adressePrestataire: texte(b.adressePrestataire, 300), siret: texte(b.siret, 40),
      client: texte(b.client, 120), representant: texte(b.representant, 120), adresseClient: texte(b.adresseClient, 300),
      debut: dateValide(b.debut) ? b.debut : null,
      tva: taux(b.tva, 0.2), acompte: taux(b.acompte, 0.3),
      delaiPaiement: fini(b.delaiPaiement) && b.delaiPaiement >= 0 && b.delaiPaiement <= 90 ? Math.trunc(b.delaiPaiement) : 30,
      delaiJours: fini(b.delaiJours) && b.delaiJours >= 1 && b.delaiJours <= 24 ? Math.trunc(b.delaiJours) : 3,
      lieu: texte(b.lieu, 80),
      // null : la clause proposée (traduite à l'affichage) ; "" : clause retirée de la lettre
      ...Object.fromEntries(Object.keys(CLAUSES).map(k => [k, texte(b[k], 3000, null)])),
    };
  }

  const stockage = () => { try { return racine.localStorage ?? null; } catch (_) { return null; } };
  function charger() { try { return relire(JSON.parse(stockage()?.getItem(CLE) ?? "null")); } catch (_) { return relire(null); } }
  function enregistrer(l) { stockage()?.setItem(CLE, JSON.stringify(relire(l))); }

  const api = { CLE, CLAUSES, honoraires, echeancier, moisEcheance, fin, relire, charger, enregistrer };
  if (typeof module !== "undefined" && module.exports) module.exports = api;
  racine.koobLettreMission = api;
})(typeof window !== "undefined" ? window : globalThis);
