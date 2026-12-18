"use strict";
/*
 * Classeurs Excel (.xlsx) lus et écrits dans le navigateur, sans dépendance.
 *
 * Un classeur déposé est converti ici en fichiers CSV avant de partir vers le serveur : l'import, ses mappings et,
 * en version hébergée, la pseudonymisation des références (anonymisation.js) travaillent donc sur du texte, comme
 * pour une extraction CSV. Le modèle Excel de koob (feuilles Articles, Consommations, Réceptions) est aussi écrit ici.
 *
 * Ce fichier n'a pas de dépendance : il est testé sous Node (src/test/js).
 */
(function (racine) {
  /** Taille maximale d'une partie du classeur une fois décompressée : protège d'un fichier qui gonflerait sans fin. */
  const TAILLE_MAX = 256 * 1024 * 1024;
  const LIGNES_MAX = 1_100_000;
  const COLONNES_MAX = 16_384;
  /** Site donné aux lignes du modèle laissées sans site : koob en exige un. */
  const SITE_PAR_DEFAUT = "PRINCIPAL";
  const MAGASIN = "MAG";

  class ErreurClasseur extends Error {}

  /* ---------------------------------------------------------------- ZIP */

  const u16 = (b, i) => b[i] | (b[i + 1] << 8);
  const u32 = (b, i) => (b[i] | (b[i + 1] << 8) | (b[i + 2] << 16)) + b[i + 3] * 0x1000000;

  /** Répertoire central : nom → méthode, tailles, position de l'en-tête local. */
  function repertoire(octets) {
    let fin = -1;
    for (let i = octets.length - 22; i >= Math.max(0, octets.length - 65_557); i--) {
      if (u32(octets, i) === 0x06054b50) { fin = i; break; }
    }
    if (fin < 0) throw new ErreurClasseur("Ce fichier n'est pas un classeur Excel (.xlsx) : enregistrez-le au format .xlsx ou CSV");
    const nb = u16(octets, fin + 10), debut = u32(octets, fin + 16);
    if (nb === 0xffff || debut === 0xffffffff) throw new ErreurClasseur("Classeur trop volumineux pour être lu ici : enregistrez ses feuilles en CSV");
    const entrees = new Map();
    let p = debut;
    for (let n = 0; n < nb; n++) {
      if (p + 46 > octets.length || u32(octets, p) !== 0x02014b50) throw new ErreurClasseur("Classeur Excel abîmé : ouvrez-le et enregistrez-le de nouveau");
      const lnom = u16(octets, p + 28), lext = u16(octets, p + 30), lcom = u16(octets, p + 32);
      entrees.set(new TextDecoder().decode(octets.subarray(p + 46, p + 46 + lnom)), {
        methode: u16(octets, p + 10), compresse: u32(octets, p + 20), taille: u32(octets, p + 24), local: u32(octets, p + 42) });
      p += 46 + lnom + lext + lcom;
    }
    return entrees;
  }

  async function decompresser(octets, entree, nom) {
    const l = entree.local;
    if (l + 30 > octets.length || u32(octets, l) !== 0x04034b50) throw new ErreurClasseur("Classeur Excel abîmé : ouvrez-le et enregistrez-le de nouveau");
    const debut = l + 30 + u16(octets, l + 26) + u16(octets, l + 28);
    const donnees = octets.subarray(debut, debut + entree.compresse);
    if (entree.taille > TAILLE_MAX) throw new ErreurClasseur(`Classeur trop volumineux (${nom}) : enregistrez ses feuilles en CSV`);
    if (entree.methode === 0) return donnees;
    if (entree.methode !== 8) throw new ErreurClasseur("Compression inconnue dans ce classeur : enregistrez-le de nouveau depuis Excel");
    const lecteur = new Blob([donnees]).stream().pipeThrough(new DecompressionStream("deflate-raw")).getReader();
    const morceaux = [];
    let total = 0;
    try {
      for (;;) {
        const { value, done } = await lecteur.read();
        if (done) break;
        total += value.length;
        if (total > TAILLE_MAX) { await lecteur.cancel(); throw new ErreurClasseur(`Classeur trop volumineux (${nom}) : enregistrez ses feuilles en CSV`); }
        morceaux.push(value);
      }
    } catch (e) {
      if (e instanceof ErreurClasseur) throw e;
      throw new ErreurClasseur("Classeur Excel abîmé : ouvrez-le et enregistrez-le de nouveau");
    }
    const sortie = new Uint8Array(total);
    let p = 0;
    for (const m of morceaux) { sortie.set(m, p); p += m.length; }
    return sortie;
  }

  /* ---------------------------------------------------------------- XML */

  const ENTITES = { lt: "<", gt: ">", amp: "&", quot: "\"", apos: "'" };

  /** Entités XML, puis échappements Excel « _x000D_ » des caractères de contrôle. */
  function decoder(s) {
    if (s.indexOf("&") >= 0) {
      s = s.replace(/&(#x[0-9a-fA-F]{1,6}|#[0-9]{1,7}|[a-z]{2,4});/g, (tout, e) => {
        if (e[0] !== "#") return ENTITES[e] ?? tout;
        const code = e[1] === "x" ? parseInt(e.slice(2), 16) : parseInt(e.slice(1), 10);
        return code <= 0x10ffff ? String.fromCodePoint(code) : "";
      });
    }
    if (s.indexOf("_x") >= 0) s = s.replace(/_x([0-9A-Fa-f]{4})_/g, (_, h) => String.fromCharCode(parseInt(h, 16)));
    return s;
  }

  const local = nom => { const i = nom.indexOf(":"); return i < 0 ? nom : nom.slice(i + 1); };

  /** Attributs d'une balise ouvrante, préfixes d'espace de noms retirés (« r:id » → « id »). */
  function attributs(corps, depuis) {
    const a = {};
    let i = depuis;
    while (i < corps.length) {
      while (i < corps.length && " \t\r\n/".includes(corps[i])) i++;
      const egal = corps.indexOf("=", i);
      if (egal < 0) break;
      const nom = corps.slice(i, egal).trim();
      let q = egal + 1;
      while (q < corps.length && " \t\r\n".includes(corps[q])) q++;
      const guillemet = corps[q];
      if (guillemet !== "\"" && guillemet !== "'") break;
      const fin = corps.indexOf(guillemet, q + 1);
      if (fin < 0) break;
      a[local(nom)] = decoder(corps.slice(q + 1, fin));
      i = fin + 1;
    }
    return a;
  }

  /**
   * Parcourt un document XML simple : balises ouvrantes (o), fermantes (f) et textes (x). Pas de DTD : un classeur
   * qui en déclare une est refusé (aucune entité externe n'est jamais résolue).
   */
  function* noeuds(xml) {
    let i = 0;
    while (i < xml.length) {
      const lt = xml.indexOf("<", i);
      if (lt < 0) { yield { t: "x", v: xml.slice(i) }; return; }
      if (lt > i) yield { t: "x", v: xml.slice(i, lt) };
      if (xml.startsWith("<?", lt)) { const f = xml.indexOf("?>", lt); if (f < 0) return; i = f + 2; continue; }
      if (xml.startsWith("<!--", lt)) { const f = xml.indexOf("-->", lt); if (f < 0) return; i = f + 3; continue; }
      if (xml.startsWith("<![CDATA[", lt)) {
        const f = xml.indexOf("]]>", lt); if (f < 0) return;
        yield { t: "x", v: xml.slice(lt + 9, f), brut: true }; i = f + 3; continue;
      }
      if (xml.startsWith("<!", lt)) throw new ErreurClasseur("Classeur refusé : il déclare une DTD");
      const gt = xml.indexOf(">", lt);
      if (gt < 0) return;
      const corps = xml.slice(lt + 1, gt);
      if (corps[0] === "/") {
        yield { t: "f", n: local(corps.slice(1).trim()) };
      } else {
        let fin = 0;
        while (fin < corps.length && !" \t\r\n/".includes(corps[fin])) fin++;
        const n = local(corps.slice(0, fin));
        yield { t: "o", n, a: attributs(corps, fin) };
        if (corps.endsWith("/")) yield { t: "f", n };
      }
      i = gt + 1;
    }
  }

  const texteDe = e => e.brut ? e.v : decoder(e.v);

  /* ---------------------------------------------------------------- Lecture du classeur */

  function chaines(xml) {
    const liste = [];
    let courante = null, phonetique = 0, dansT = false;
    for (const e of noeuds(xml)) {
      if (e.t === "o") {
        if (e.n === "si") courante = "";
        else if (e.n === "rPh") phonetique++;
        else if (e.n === "t") dansT = true;
      } else if (e.t === "f") {
        if (e.n === "si") { liste.push(courante ?? ""); courante = null; }
        else if (e.n === "rPh") phonetique--;
        else if (e.n === "t") dansT = false;
      } else if (courante != null && dansT && !phonetique) {
        courante += texteDe(e);
      }
    }
    return liste;
  }

  const FORMATS_DATE = new Set([14, 15, 16, 17, 18, 19, 20, 21, 22, 27, 28, 29, 30, 31, 32, 33, 34, 35, 36, 45, 46, 47,
    50, 51, 52, 53, 54, 55, 56, 57, 58]);

  /** Pour chaque style de cellule, vrai s'il affiche une date. */
  function stylesDate(xml) {
    if (!xml) return [];
    const formats = new Map(), styles = [];
    let dansCellXfs = false;
    for (const e of noeuds(xml)) {
      if (e.t === "o" && e.n === "numFmt") formats.set(Number(e.a.numFmtId), e.a.formatCode ?? "");
      else if (e.t === "o" && e.n === "cellXfs") dansCellXfs = true;
      else if (e.t === "f" && e.n === "cellXfs") dansCellXfs = false;
      else if (e.t === "o" && e.n === "xf" && dansCellXfs) {
        const id = Number(e.a.numFmtId ?? 0);
        styles.push(FORMATS_DATE.has(id) || (formats.has(id) && formatDate(formats.get(id))));
      }
    }
    return styles;
  }

  /** Un format personnalisé est une date s'il contient j, m, a ou h hors texte entre guillemets et crochets. */
  function formatDate(code) {
    let nettoye = "", dans = "";
    for (const c of code) {
      if (dans) { if (c === dans) dans = ""; continue; }
      if (c === "\"") { dans = "\""; continue; }
      if (c === "[") { dans = "]"; continue; }
      nettoye += c;
    }
    return /[dmyhjsa]/i.test(nettoye.replace(/general|standard/gi, ""));
  }

  const deux = n => String(n).padStart(2, "0");

  /**
   * Écriture des nombres et des dates lus dans un classeur. Le CSV produit est relu par le serveur avec le mapping
   * choisi : un mapping « point décimal » retire les virgules, un motif de date imposé refuse les autres formats.
   * Par défaut : virgule décimale et jj/mm/aaaa (mapping du modèle koob, détection automatique).
   */
  const FORMATS_PAR_DEFAUT = Object.freeze({ decimal: ",", date: "dd/MM/yyyy" });
  /** Formats d'écriture qui conviennent à un mapping (formatNombre, formatDate). */
  function formatsPour(mapping) {
    return { decimal: mapping?.formatNombre === "POINT_DECIMAL" ? "." : ",",
      date: typeof mapping?.formatDate === "string" && mapping.formatDate.trim() ? mapping.formatDate : FORMATS_PAR_DEFAUT.date };
  }
  /** Date écrite selon un motif Java simple (yyyy, yy, MM, M, dd, d ; heures à zéro). */
  function ecrireDate(a, m, j, motif) {
    const jetons = { yyyy: String(a), uuuu: String(a), yy: deux(a % 100), MM: deux(m), M: String(m), dd: deux(j), d: String(j),
      HH: "00", H: "0", mm: "00", ss: "00" };
    return motif.replace(/yyyy|uuuu|yy|MM|M|dd|d|HH|H|mm|ss/g, jeton => jetons[jeton]);
  }

  /** Numéro de série Excel → date au motif donné (jj/mm/aaaa par défaut). */
  function dateExcel(serie, base1904, motif = FORMATS_PAR_DEFAUT.date) {
    const ms = (base1904 ? Date.UTC(1904, 0, 1) : Date.UTC(1899, 11, 30)) + Math.floor(serie) * 86_400_000;
    const d = new Date(ms);
    return ecrireDate(d.getUTCFullYear(), d.getUTCMonth() + 1, d.getUTCDate(), motif);
  }

  /** Nombre tel qu'Excel l'enregistre (« 3.2000000000000002 ») → « 3,2 » (ou « 3.2 » avec le point décimal). */
  function nombreTexte(v, decimal = FORMATS_PAR_DEFAUT.decimal) {
    const n = Number(v);
    if (!Number.isFinite(n)) return v;
    return String(Number(n.toPrecision(15))).replace(".", decimal);
  }

  /** Lettres de la référence de cellule (« AB12 ») → index de colonne (27). */
  function colonne(ref) {
    let c = 0, i = 0;
    while (i < ref.length) {
      const k = ref.charCodeAt(i) | 32;
      if (k < 97 || k > 122) break;
      c = c * 26 + (k - 96);
      i++;
    }
    return c - 1;
  }

  function feuille(xml, partagees, dates, base1904, formats = FORMATS_PAR_DEFAUT) {
    const lignes = [];
    let ligne = null, cellule = null, valeur = "", inline = "", dansV = false, dansIs = false, dansT = false, phon = 0, suivante = 0;
    for (const e of noeuds(xml)) {
      if (e.t === "o") {
        switch (e.n) {
          case "row": {
            const r = parseInt(e.a.r, 10);
            const index = Number.isFinite(r) && r > 0 ? r - 1 : lignes.length;
            if (index >= LIGNES_MAX) throw new ErreurClasseur("Feuille trop longue : enregistrez-la en CSV");
            ligne = [];
            lignes[index] = ligne;
            suivante = 0;
            break;
          }
          case "c":
            cellule = { col: e.a.r ? colonne(e.a.r) : suivante, type: e.a.t ?? "n", style: Number(e.a.s ?? 0) };
            if (cellule.col < 0 || cellule.col >= COLONNES_MAX) throw new ErreurClasseur("Référence de cellule invalide dans le classeur");
            valeur = ""; inline = "";
            break;
          case "v": dansV = true; break;
          case "is": dansIs = true; break;
          case "t": dansT = true; break;
          case "rPh": phon++; break;
        }
      } else if (e.t === "f") {
        switch (e.n) {
          case "v": dansV = false; break;
          case "is": dansIs = false; break;
          case "t": dansT = false; break;
          case "rPh": phon--; break;
          case "c":
            if (ligne && cellule) {
              ligne[cellule.col] = valeurCellule(cellule, valeur, inline, partagees, dates, base1904, formats);
              suivante = cellule.col + 1;
            }
            cellule = null;
            break;
          case "row": ligne = null; break;
        }
      } else if (cellule) {
        if (dansV) valeur += texteDe(e);
        else if (dansIs && dansT && !phon) inline += texteDe(e);
      }
    }
    const sortie = [];
    for (let i = 0; i < lignes.length; i++) sortie.push(Array.from(lignes[i] ?? [], c => c ?? ""));
    return sortie;
  }

  function valeurCellule(c, valeur, inline, partagees, dates, base1904, formats) {
    switch (c.type) {
      case "s": return partagees[Number(valeur)] ?? "";
      case "inlineStr": return inline;
      case "str": return valeur;
      case "b": return valeur === "1" ? "VRAI" : "FAUX";
      case "e": return "";
      case "d": { const d = valeur.slice(0, 10).split("-").map(Number); return d.length === 3 && d.every(Number.isInteger) ? ecrireDate(d[0], d[1], d[2], formats.date) : valeur; }
      default:
        if (valeur === "") return "";
        return dates[c.style] && Number.isFinite(Number(valeur)) ? dateExcel(Number(valeur), base1904, formats.date) : nombreTexte(valeur, formats.decimal);
    }
  }

  /** Lit un classeur .xlsx : ses feuilles, dans l'ordre, chacune en lignes de textes (nombres et dates aux formats donnés). */
  async function lire(source, formats = FORMATS_PAR_DEFAUT) {
    const octets = source instanceof Uint8Array ? source : new Uint8Array(await source.arrayBuffer());
    const entrees = repertoire(octets);
    const texte = async nom => {
      const e = entrees.get(nom);
      return e ? new TextDecoder().decode(await decompresser(octets, e, nom)) : null;
    };
    const classeur = await texte("xl/workbook.xml");
    if (!classeur) throw new ErreurClasseur("Ce fichier n'est pas un classeur Excel (.xlsx) : enregistrez-le au format .xlsx ou CSV");
    const liens = new Map();
    for (const e of noeuds(await texte("xl/_rels/workbook.xml.rels") ?? "")) {
      if (e.t === "o" && e.n === "Relationship") liens.set(e.a.Id, e.a.Target ?? "");
    }
    let base1904 = false;
    const declarees = [];
    for (const e of noeuds(classeur)) {
      if (e.t === "o" && e.n === "workbookPr") base1904 = e.a.date1904 === "1" || e.a.date1904 === "true";
      if (e.t === "o" && e.n === "sheet") declarees.push({ nom: e.a.name ?? "", cible: liens.get(e.a.id) ?? "" });
    }
    const partageesXml = await texte("xl/sharedStrings.xml");
    const partagees = partageesXml ? chaines(partageesXml) : [];
    const dates = stylesDate(await texte("xl/styles.xml"));
    const feuilles = [];
    for (const d of declarees) {
      const chemin = d.cible.startsWith("/") ? d.cible.slice(1) : "xl/" + d.cible.replace(/^\.\//, "");
      const xml = await texte(chemin);
      if (xml != null) feuilles.push({ nom: d.nom, lignes: feuille(xml, partagees, dates, base1904, formats) });
    }
    return { feuilles };
  }

  /** Vrai si les premiers octets sont ceux d'une archive ZIP (classeur .xlsx). */
  async function estClasseur(fichier) {
    const debut = new Uint8Array(await fichier.slice(0, 4).arrayBuffer());
    return debut.length === 4 && debut[0] === 0x50 && debut[1] === 0x4b && debut[2] === 3 && debut[3] === 4;
  }

  /* ---------------------------------------------------------------- Tableaux et CSV */

  const normaliser = s => String(s ?? "").normalize("NFD").replace(/[̀-ͯ]/g, "").toLowerCase().replace(/[^a-z0-9]/g, "");

  /** Lignes utiles : vides retirées, en-tête = première ligne non vide, colonnes au-delà de l'en-tête retirées. */
  function tableau(f) {
    const pleines = f.lignes.filter(l => l.some(c => String(c).trim() !== ""));
    if (!pleines.length) return null;
    const entetes = pleines[0].map(c => String(c).trim());
    while (entetes.length && entetes[entetes.length - 1] === "") entetes.pop();
    return { nom: f.nom, entetes, lignes: pleines.slice(1).map(l => entetes.map((_, i) => String(l[i] ?? "").trim())) };
  }

  function trouverFeuille(classeur, ...noms) {
    const voulus = noms.map(normaliser);
    return classeur.feuilles.find(f => voulus.includes(normaliser(f.nom)));
  }

  const champCsv = c => /[;"\r\n]/.test(c) ? "\"" + c.replaceAll("\"", "\"\"") + "\"" : c;
  const versCsv = (entetes, lignes) => [entetes, ...lignes].map(l => l.map(c => champCsv(String(c ?? ""))).join(";")).join("\n") + "\n";
  const fichierCsv = (nom, entetes, lignes) => new File([versCsv(entetes, lignes)], nom, { type: "text/csv" });

  /**
   * Feuille d'un classeur à lire pour une nature de fichier (ARTICLES, MOUVEMENTS…) : celle qui porte son nom, sinon
   * la première feuille non vide. Pour les mouvements, une feuille « Consommations » mensuelle est convertie.
   */
  function feuillePour(classeur, nature, formats = FORMATS_PAR_DEFAUT) {
    const noms = { ARTICLES: ["Articles", "Article"], MOUVEMENTS: ["Mouvements", "Mouvement"], RECEPTIONS: ["Réceptions", "Receptions"],
      COMMANDES_OUVERTES: ["Commandes ouvertes", "Commandes"] }[nature] ?? [];
    const nommee = trouverFeuille(classeur, ...noms);
    if (nommee && tableau(nommee)) return tableau(nommee);
    if (nature === "MOUVEMENTS" && trouverFeuille(classeur, "Consommations")) {
      const m = mouvementsMensuels(classeur, formats);
      if (m.erreurs.length) throw new ErreurClasseur(m.erreurs.join("\n"));
      return { nom: "Consommations", entetes: ENTETES_MOUVEMENTS, lignes: m.lignes };
    }
    const premiere = classeur.feuilles.map(tableau).find(t => t);
    if (!premiere) throw new ErreurClasseur("Le classeur ne contient aucune feuille remplie");
    return premiere;
  }

  /**
   * Un fichier déposé, rendu en CSV s'il s'agit d'un classeur ; un CSV passe tel quel. Les formats (formatsPour) sont
   * ceux du mapping qui relira le fichier.
   */
  async function enCsv(fichier, nature, formats = FORMATS_PAR_DEFAUT) {
    if (!(await estClasseur(fichier))) return fichier;
    const t = feuillePour(await lire(fichier, formats), nature, formats);
    return fichierCsv(fichier.name.replace(/\.xls[xm]?$/i, "") + "-" + normaliser(t.nom) + ".csv", t.entetes, t.lignes);
  }

  /**
   * Formulaire prêt à envoyer : chaque classeur qu'il porte devient un CSV. La nature du fichier vient du nom du champ
   * (articles, mouvements), du champ « nature », sinon de celle donnée par l'appelant.
   */
  async function formulaireEnCsv(formulaire, natureParDefaut, formats = FORMATS_PAR_DEFAUT) {
    const sortie = new FormData();
    for (const [cle, valeur] of formulaire.entries()) {
      if (valeur instanceof File && valeur.size) {
        const nature = { articles: "ARTICLES", mouvements: "MOUVEMENTS" }[cle] ?? formulaire.get("nature") ?? natureParDefaut;
        const csv = await enCsv(valeur, nature, formats);
        sortie.append(cle, csv, csv.name);
      } else {
        sortie.append(cle, valeur);
      }
    }
    return sortie;
  }

  /* ---------------------------------------------------------------- Consommations mensuelles */

  const ENTETES_ARTICLES = ["Code article", "Site", "Désignation", "Unité", "Famille", "Prix unitaire", "Stock actuel",
    "Délai (jours)", "Stock de sécurité", "Taille de lot"];
  const ENTETES_MOUVEMENTS = ["Code article", "Site", "Magasin", "Date", "Type", "Quantité"];
  const MOIS = [["janv", "jan"], ["fevr", "fev", "feb"], ["mars", "mar"], ["avr", "apr"], ["mai", "may"], ["juin", "jun"],
    ["juil", "jul"], ["aout", "aug"], ["sept", "sep"], ["oct"], ["nov"], ["dec"]];

  /**
   * Mois désigné par un en-tête de colonne, « aaaa-mm », ou nul : « 2025-01 », « 01/2025 », « janv. 2025 »,
   * « janvier-25 », une date « 01/01/2025 » (en-tête saisi comme date dans Excel).
   */
  function mois(entete) {
    const s = String(entete ?? "").normalize("NFD").replace(/[̀-ͯ]/g, "").toLowerCase().trim();
    let m = /^(\d{4})[-/.](\d{1,2})(?:[-/.]\d{1,2})?$/.exec(s);
    if (m) return valide(+m[1], +m[2]);
    m = /^(?:\d{1,2}[-/.])?(\d{1,2})[-/.](\d{4})$/.exec(s);
    if (m) return valide(+m[2], +m[1]);
    m = /^([a-z]+)\.?[\s-]*(\d{4}|\d{2})$/.exec(s);
    if (m) {
      const i = MOIS.findIndex(noms => noms.some(n => m[1].startsWith(n)));
      if (i >= 0) return valide(m[2].length === 2 ? 2000 + +m[2] : +m[2], i + 1);
    }
    return null;
  }
  const valide = (a, m) => a >= 1990 && a <= 2100 && m >= 1 && m <= 12 ? `${a}-${deux(m)}` : null;

  /** Quantité saisie : vide → nul ; « 1 234,5 » ou « 1234.5 » → 1234,5 ; sinon NaN. */
  function quantite(texte) {
    const s = String(texte ?? "").replace(/[\s\u00a0\u202f]/g, "");
    if (s === "" || s === "-") return null;
    return /^-?\d+(?:[.,]\d+)?$/.test(s) ? Number(s.replace(",", ".")) : NaN;
  }

  /**
   * Convertit les feuilles mensuelles du modèle en mouvements au format du modèle koob :
   * une consommation (quantité négative) par article et par mois, datée du 1er du mois, sauf le dernier mois, daté de
   * son dernier jour pour que la période analysée couvre tous les mois saisis ; une réception par mois tirée de la
   * feuille « Réceptions » si elle est remplie, sinon égale à la consommation du mois, le même jour (stock supposé
   * stable, au niveau du stock actuel).
   */
  function mouvementsMensuels(classeur, formats = FORMATS_PAR_DEFAUT) {
    const erreurs = [];
    const consos = tableau(trouverFeuille(classeur, "Consommations") ?? { nom: "Consommations", lignes: [] });
    if (!consos) return { lignes: [], erreurs: ["La feuille « Consommations » est vide"], mois: [], receptionsSaisies: false };
    const recFeuille = trouverFeuille(classeur, "Réceptions", "Receptions");
    const recs = recFeuille ? tableau(recFeuille) : null;
    const receptionsSaisies = !!(recs && recs.lignes.length);

    const lire = (t, quoi) => {
      const iCode = t.entetes.findIndex(e => ["codearticle", "article", "reference", "code"].includes(normaliser(e)));
      const iSite = t.entetes.findIndex(e => normaliser(e) === "site");
      if (iCode < 0) { erreurs.push(`Colonne « Code article » introuvable dans la feuille « ${t.nom} »`); return null; }
      const colonnes = t.entetes.map((e, i) => ({ i, ym: mois(e) })).filter(c => c.ym);
      if (!colonnes.length) { erreurs.push(`Aucune colonne de mois reconnue dans la feuille « ${t.nom} » (ex. 2025-01)`); return null; }
      const valeurs = new Map();
      t.lignes.forEach((l, n) => {
        const code = l[iCode];
        if (!code) return;
        const site = (iSite >= 0 && l[iSite]) || SITE_PAR_DEFAUT;
        for (const c of colonnes) {
          const q = quantite(l[c.i]);
          if (q == null) continue;
          if (Number.isNaN(q)) {
            if (erreurs.length < 20) erreurs.push(`Feuille ${quoi}, ligne ${n + 2} (mois ${t.entetes[c.i]}) : « ${l[c.i]} » n'est pas une quantité`);
            continue;
          }
          const cle = code + "\u0000" + site + "\u0000" + c.ym;
          valeurs.set(cle, (valeurs.get(cle) ?? 0) + q);
        }
      });
      return { valeurs, mois: colonnes.map(c => c.ym) };
    };

    const c = lire(consos, "Consommations");
    const r = receptionsSaisies ? lire(recs, "Réceptions") : null;
    if (!c || (receptionsSaisies && !r) || erreurs.length) return { lignes: [], erreurs, mois: [], receptionsSaisies };

    const cles = [...new Set([...c.valeurs.keys(), ...(r ? r.valeurs.keys() : [])])]
      .map(k => k.split("\u0000")).sort((a, b) => a[0].localeCompare(b[0]) || a[1].localeCompare(b[1]) || a[2].localeCompare(b[2]));
    // Mois portant au moins une quantité : la période s'arrête au dernier mois rempli.
    const tous = [...new Set(cles.map(k => k[2]))].sort();
    const dernier = tous[tous.length - 1];
    const dateDe = ym => { const [a, m] = ym.split("-").map(Number); return ecrireDate(a, m, ym === dernier ? new Date(Date.UTC(a, m, 0)).getUTCDate() : 1, formats.date); };
    const lignes = [];
    const fmt = q => nombreTexte(q, formats.decimal);
    for (const [code, site, ym] of cles) {
      const k = code + "\u0000" + site + "\u0000" + ym;
      const consomme = c.valeurs.get(k) ?? 0;
      const recu = r ? (r.valeurs.get(k) ?? 0) : Math.max(0, consomme);
      if (recu) lignes.push([code, site, MAGASIN, dateDe(ym), "RECEPTION", fmt(recu)]);
      if (consomme) lignes.push([code, site, MAGASIN, dateDe(ym), "CONSOMMATION", fmt(-consomme)]);
    }
    return { lignes, erreurs, mois: tous, receptionsSaisies };
  }

  /**
   * Le modèle Excel de koob rempli : articles et mouvements, en CSV au format du mapping « Modèle koob ».
   * Les mouvements viennent de la feuille « Mouvements » si elle est remplie, sinon des consommations mensuelles.
   */
  async function preparerModele(fichier) {
    if (!(await estClasseur(fichier))) throw new ErreurClasseur("Déposez le modèle Excel rempli (fichier .xlsx)");
    const classeur = await lire(fichier);
    const feuilleArticles = trouverFeuille(classeur, "Articles");
    const articles = feuilleArticles ? tableau(feuilleArticles) : null;
    if (!articles || !articles.lignes.length) throw new ErreurClasseur("La feuille « Articles » du modèle est vide ou absente");
    const iSite = articles.entetes.findIndex(e => normaliser(e) === "site");
    const lignesArticles = articles.lignes.filter(l => l.some(c => c)).map(l => {
      if (iSite >= 0 && !l[iSite]) { const copie = [...l]; copie[iSite] = SITE_PAR_DEFAUT; return copie; }
      return l;
    });
    const entetesArticles = iSite >= 0 ? articles.entetes : [...articles.entetes, "Site"];
    const lignesFinales = iSite >= 0 ? lignesArticles : lignesArticles.map(l => [...l, SITE_PAR_DEFAUT]);

    const feuilleMouvements = trouverFeuille(classeur, "Mouvements");
    const longs = feuilleMouvements ? tableau(feuilleMouvements) : null;
    let mouvements, resume;
    if (longs && longs.lignes.length) {
      mouvements = fichierCsv("mouvements.csv", longs.entetes, longs.lignes);
      resume = { source: "Mouvements", nbMois: null, receptionsSaisies: true };
    } else {
      const m = mouvementsMensuels(classeur);
      if (m.erreurs.length) throw new ErreurClasseur(m.erreurs.join("\n"));
      if (!m.lignes.length) throw new ErreurClasseur("Aucune consommation saisie dans la feuille « Consommations »");
      mouvements = fichierCsv("mouvements.csv", ENTETES_MOUVEMENTS, m.lignes);
      resume = { source: "Consommations", nbMois: m.mois.length, receptionsSaisies: m.receptionsSaisies };
    }
    return { articles: fichierCsv("articles.csv", entetesArticles, lignesFinales), mouvements, resume };
  }

  /* ---------------------------------------------------------------- Écriture du modèle */

  const TABLE_CRC = (() => {
    const t = new Uint32Array(256);
    for (let n = 0; n < 256; n++) { let c = n; for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1; t[n] = c >>> 0; }
    return t;
  })();
  function crc32(octets) {
    let c = 0xffffffff;
    for (let i = 0; i < octets.length; i++) c = TABLE_CRC[(c ^ octets[i]) & 0xff] ^ (c >>> 8);
    return (c ^ 0xffffffff) >>> 0;
  }

  /** Archive ZIP sans compression : nom → texte. */
  function zip(fichiers) {
    const enc = new TextEncoder(), morceaux = [], central = [];
    let position = 0;
    const ecrire16 = (v, i, x) => { v.setUint16(i, x, true); }, ecrire32 = (v, i, x) => { v.setUint32(i, x, true); };
    for (const [nom, texte] of fichiers) {
      const n = enc.encode(nom), d = enc.encode(texte), crc = crc32(d);
      const tete = new DataView(new ArrayBuffer(30));
      ecrire32(tete, 0, 0x04034b50); ecrire16(tete, 4, 20); ecrire16(tete, 6, 0x0800); ecrire16(tete, 8, 0);
      ecrire32(tete, 14, crc); ecrire32(tete, 18, d.length); ecrire32(tete, 22, d.length); ecrire16(tete, 26, n.length);
      morceaux.push(new Uint8Array(tete.buffer), n, d);
      const c = new DataView(new ArrayBuffer(46));
      ecrire32(c, 0, 0x02014b50); ecrire16(c, 4, 20); ecrire16(c, 6, 20); ecrire16(c, 8, 0x0800); ecrire16(c, 10, 0);
      ecrire32(c, 16, crc); ecrire32(c, 20, d.length); ecrire32(c, 24, d.length); ecrire16(c, 28, n.length);
      ecrire32(c, 42, position);
      central.push(new Uint8Array(c.buffer), n);
      position += 30 + n.length + d.length;
    }
    const tailleCentral = central.reduce((s, m) => s + m.length, 0);
    const fin = new DataView(new ArrayBuffer(22));
    ecrire32(fin, 0, 0x06054b50); ecrire16(fin, 8, fichiers.length); ecrire16(fin, 10, fichiers.length);
    ecrire32(fin, 12, tailleCentral); ecrire32(fin, 16, position);
    return new Blob([...morceaux, ...central, new Uint8Array(fin.buffer)],
      { type: "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" });
  }

  const xmlTexte = s => String(s).replace(/[<>&"]/g, c => ({ "<": "&lt;", ">": "&gt;", "&": "&amp;", "\"": "&quot;" }[c]));
  const lettre = i => { let s = ""; for (i++; i > 0; i = Math.floor((i - 1) / 26)) s = String.fromCharCode(65 + (i - 1) % 26) + s; return s; };

  function feuilleXml(lignes, largeurs, figer) {
    const cols = largeurs.length ? `<cols>${largeurs.map((l, i) => `<col min="${i + 1}" max="${i + 1}" width="${l}" customWidth="1"/>`).join("")}</cols>` : "";
    const vue = figer ? `<sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>` : "";
    const donnees = lignes.map((l, r) => `<row r="${r + 1}">${l.map((c, i) => c === "" || c == null || (typeof c === "number" && !Number.isFinite(c)) ? "" : typeof c === "number"
      ? `<c r="${lettre(i)}${r + 1}"><v>${c}</v></c>`
      : `<c r="${lettre(i)}${r + 1}" t="inlineStr"${r === 0 && figer ? ` s="1"` : ""}><is><t xml:space="preserve">${xmlTexte(c)}</t></is></c>`).join("")}</row>`).join("");
    return `<?xml version="1.0" encoding="UTF-8" standalone="yes"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">${vue}${cols}<sheetData>${donnees}</sheetData></worksheet>`;
  }

  /** Les douze derniers mois complets avant la date donnée, « aaaa-mm ». */
  function douzeMois(aujourdhui) {
    const liste = [];
    for (let k = 12; k >= 1; k--) {
      const d = new Date(Date.UTC(aujourdhui.getFullYear(), aujourdhui.getMonth() - k, 1));
      liste.push(`${d.getUTCFullYear()}-${deux(d.getUTCMonth() + 1)}`);
    }
    return liste;
  }

  /**
   * Le modèle Excel à remplir : Lisez-moi, Articles, Consommations, Réceptions (facultative). Des lignes peuvent y
   * être déjà portées (articles, consommations, receptions), dans l'ordre des colonnes de chaque feuille.
   */
  function modele(aujourdhui = new Date(), lignes = {}) {
    const m = douzeMois(aujourdhui);
    const lisezMoi = [
      ["Modèle koob : votre stock depuis Excel, sans extraction de l'ERP"],
      [""],
      ["1. Feuille Articles : une ligne par article (et par site si vous en avez plusieurs)."],
      ["   Obligatoires : Code article, Prix unitaire. Recommandés : Désignation, Famille, Stock actuel, Délai (jours)."],
      ["   Site : laissez vide si vous n'avez qu'un site."],
      ["2. Feuille Consommations : une ligne par article, la quantité consommée (ou vendue) chaque mois."],
      ["   Les colonnes de mois peuvent être renommées ou ajoutées (ex. 2025-01, 01/2025, janv. 2025). Cellule vide = rien."],
      ["3. Feuille Réceptions (facultative) : les quantités reçues chaque mois, même présentation."],
      ["   Laissée vide, koob suppose le stock stable : chaque mois, il reçoit ce qu'il consomme."],
      [""],
      ["Déposez ensuite ce classeur dans koob, page Importer, cadre « Modèle Excel »."],
      ["Le classeur est lu dans votre navigateur ; seuls les chiffres nécessaires à l'analyse sont envoyés à koob."],
      [""],
      ["Exemple de ligne Articles", "REF-001", "", "Roulement 6204", "PC", "Mécanique", 3.2, 450, 14, 100, 500],
      ["Exemple de ligne Consommations", "REF-001", "", ...m.map((_, i) => 80 + (i % 3) * 10)],
    ];
    return ecrire([
      { nom: "Lisez-moi", lignes: lisezMoi, largeurs: [34, 12, 10, 18] },
      { nom: "Articles", lignes: [ENTETES_ARTICLES, ...(lignes.articles ?? [])], largeurs: [16, 12, 34, 8, 16, 14, 13, 13, 17, 13], entete: true },
      { nom: "Consommations", lignes: [["Code article", "Site", ...m], ...(lignes.consommations ?? [])], largeurs: [16, 12, ...m.map(() => 10)], entete: true },
      { nom: "Réceptions", lignes: [["Code article", "Site", ...m], ...(lignes.receptions ?? [])], largeurs: [16, 12, ...m.map(() => 10)], entete: true },
    ]);
  }

  /** Nom de feuille accepté par Excel : 31 caractères au plus, sans : \ / ? * [ ]. */
  const nomFeuille = nom => String(nom).replace(/[:\\/?*[\]]/g, " ").slice(0, 31) || "Feuille";

  /**
   * Classeur .xlsx à partir de feuilles { nom, lignes, largeurs, entete } : lignes de textes et de nombres, largeurs
   * de colonnes en caractères, première ligne en gras et figée si entete.
   */
  function ecrire(listeFeuilles) {
    const feuilles = listeFeuilles.map(f => [nomFeuille(f.nom), feuilleXml(f.lignes, f.largeurs ?? [], !!f.entete)]);
    const fichiers = [
      ["[Content_Types].xml", `<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>${feuilles.map((_, i) => `<Override PartName="/xl/worksheets/sheet${i + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>`).join("")}</Types>`],
      ["_rels/.rels", `<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>`],
      ["xl/workbook.xml", `<?xml version="1.0" encoding="UTF-8" standalone="yes"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>${feuilles.map(([nom], i) => `<sheet name="${xmlTexte(nom)}" sheetId="${i + 1}" r:id="rId${i + 1}"/>`).join("")}</sheets></workbook>`],
      ["xl/_rels/workbook.xml.rels", `<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">${feuilles.map((_, i) => `<Relationship Id="rId${i + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet${i + 1}.xml"/>`).join("")}<Relationship Id="rId${feuilles.length + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>`],
      ["xl/styles.xml", `<?xml version="1.0" encoding="UTF-8" standalone="yes"?><styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><fonts count="2"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><name val="Calibri"/></font></fonts><fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills><borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders><cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs><cellXfs count="2"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/><xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/></cellXfs><cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>`],
      ...feuilles.map(([, xml], i) => [`xl/worksheets/sheet${i + 1}.xml`, xml]),
    ];
    return zip(fichiers);
  }

  /** Contenu texte de chaque partie d'une archive ZIP (classeur, présentation) : nom → texte. */
  async function parties(source) {
    const octets = source instanceof Uint8Array ? source : new Uint8Array(await source.arrayBuffer());
    const sortie = new Map();
    for (const [nom, e] of repertoire(octets)) sortie.set(nom, new TextDecoder().decode(await decompresser(octets, e, nom)));
    return sortie;
  }

  /** Télécharge le modèle à remplir (bouton « Télécharger le modèle Excel »). */
  function telechargerModele() {
    telecharger(modele(), "modele-koob.xlsx");
  }

  /** Propose d'enregistrer un fichier produit dans le navigateur. */
  function telecharger(blob, nom) {
    const lien = document.createElement("a");
    lien.href = URL.createObjectURL(blob);
    lien.download = nom;
    document.body.append(lien);
    lien.click();
    lien.remove();
    setTimeout(() => URL.revokeObjectURL(lien.href), 10_000);
  }

  const api = { FORMATS_PAR_DEFAUT, formatsPour, ecrireDate, lire, telechargerModele, telecharger, ecrire, zip, xmlTexte, parties, estClasseur, enCsv, formulaireEnCsv, feuillePour, preparerModele, mouvementsMensuels, mois, modele, douzeMois,
    tableau, versCsv, colonne, ErreurClasseur, SITE_PAR_DEFAUT };
  if (typeof module !== "undefined" && module.exports) module.exports = api;
  racine.koobClasseur = api;
})(typeof window !== "undefined" ? window : globalThis);
