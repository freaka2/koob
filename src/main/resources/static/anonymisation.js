"use strict";
/*
 * Pseudonymisation dans le navigateur, pour la version hébergée.
 *
 * Avant qu'un fichier parte vers le serveur, les colonnes qui identifient l'entreprise (codes article, désignations,
 * familles, fournisseurs, numéros de commande, approvisionneurs) sont remplacées par des pseudonymes « ZK… »
 * calculés avec une clé que seul le navigateur connaît (HMAC-SHA-256). Le serveur fait ses calculs sur les
 * pseudonymes ; le navigateur remet les vrais libellés dans les réponses, à l'affichage et dans les exports.
 *
 * La table pseudonyme → valeur réelle est chiffrée ici (AES-256-GCM) avant d'être confiée au serveur, qui ne peut
 * donc pas la lire. La clé du navigateur fait partie du lien d'accès : sans elle, les libellés ne reviennent pas.
 *
 * Ce fichier n'a pas de dépendance : il est testé sous Node (src/test/js).
 */
(function (racine) {
  const ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
  const MOTIF = /ZK[0-9A-HJKMNP-TV-Z]{10}/g;
  const SEPARATEURS = [";", "\t", "|", ","];

  const normaliser = s => String(s ?? "").normalize("NFD").replace(/[̀-ͯ]/g, "").toLowerCase().replace(/[^a-z0-9]/g, "");

  /** En-têtes reconnus par koob pour chaque nature de donnée sensible (mêmes synonymes que le serveur). */
  const SENSIBLES = {
    article: ["Article", "Code article", "Référence", "Matériel", "Material", "Item", "MATNR", "ITMREF", "AR_Ref", "No.",
      "Item No.", "Item number", "Item code", "ItemCode", "Product", "Product code", "Produit", "Référence interne",
      "Internal Reference", "SKU", "Part number", "Part", "SEGMENT1", "Code produit", "Référence article", "Réf. article"],
    designation: ["Désignation article", "Désignation", "Texte court article", "Libellé", "Description",
      "Material Description", "MAKTX", "ITMDES1", "AR_Design", "Product name", "Item name", "ItemName", "Nom", "Name",
      "Libellé article"],
    famille: ["Groupe de marchandises", "Groupe marchandises", "Famille", "Famille article", "Material Group", "MATKL",
      "TCLCOD", "FA_CodeFamille", "Item group", "Item Category Code", "Category", "Catégorie", "Product category",
      "Catégorie d'article", "Catégorie de produit", "Catégorie article", "ITEM_TYPE", "ItmsGrpCod"],
    fournisseur: ["Nom du fournisseur", "Nom fournisseur", "Fournisseur", "Raison sociale", "Vendor name",
      "Supplier name", "Vendor", "Supplier", "Name 1", "NAME1", "LIFNR", "BPSNUM", "CardName", "CardCode",
      "Buy-from Vendor Name", "Buy-from Vendor No.", "Tiers"],
    commande: ["Document d'achat", "Doc. achat", "Commande", "N° commande", "Numéro de commande", "Bon de commande",
      "Purchase order", "Purchasing Document", "PO", "PO number", "EBELN", "POHNUM", "DocNum", "Document No.", "Order No."],
    personne: ["Approvisionneur", "Approvisionneuse", "Gestionnaire MRP", "Gestionnaire", "MRP controller", "DISPO",
      "Acheteur", "Acheteuse", "Buyer", "Planificateur", "Planner"],
  };
  /** En-têtes d'autres champs qui peuvent porter le même nom (ex. « Reference » = type de mouvement chez certains ERP). */
  const AUTRES = ["Type de mouvement", "Type mouvement", "TMvt", "Code mouvement", "Movement Type", "MvT", "BWART",
    "TRSTYP", "DO_Type", "Entry Type", "Transaction type", "TRANSACTION_TYPE_NAME", "TransType", "Type", "Reference",
    "Type de transaction", "Type d'opération", "Operation type", "Nature"];

  function index(listes) {
    const m = new Map();
    for (const [nature, noms] of Object.entries(listes)) for (const n of noms) if (!m.has(normaliser(n))) m.set(normaliser(n), nature);
    return m;
  }
  const INDEX_SENSIBLES = index(SENSIBLES);
  const INDEX_AUTRES = new Set(AUTRES.map(normaliser));

  /**
   * Colonnes à pseudonymiser. Un en-tête ambigu (synonyme d'un champ sensible et d'un autre champ) n'est retenu que
   * si le fichier n'a pas d'autre colonne sans ambiguïté pour la même nature.
   * @param supplementaires en-têtes sensibles en plus, par nature (ex. colonnes des mappings de l'utilisateur)
   */
  function colonnesSensibles(entetes, supplementaires = {}) {
    const sensibles = new Map(INDEX_SENSIBLES);
    for (const [nature, noms] of Object.entries(supplementaires)) for (const n of noms || []) sensibles.set(normaliser(n), nature);
    const natures = entetes.map(e => sensibles.get(normaliser(e)) || null);
    const ambigu = i => natures[i] && INDEX_AUTRES.has(normaliser(entetes[i]));
    return entetes.map((e, i) => ({ i, nom: e, nature: natures[i] }))
      .filter(c => c.nature && (!ambigu(c.i) || !natures.some((n, j) => j !== c.i && n === c.nature && !ambigu(j))));
  }

  // ---- Lecture et écriture des fichiers, comme le lecteur du serveur (LecteurTableauTexte) ----

  function decoder(octets) {
    let texte;
    try { texte = new TextDecoder("utf-8", { fatal: true }).decode(octets); }
    catch (_) { texte = new TextDecoder("windows-1252").decode(octets); }
    return texte.charCodeAt(0) === 0xFEFF ? texte.slice(1) : texte;
  }
  const ligneDeTirets = l => /^[-|+= ]+$/.test(l.trim());
  function detecterSeparateur(entete) {
    let meilleur = ";", compte = 0;
    for (const s of SEPARATEURS) { const n = entete.split(s).length - 1; if (n > compte) { meilleur = s; compte = n; } }
    return meilleur;
  }
  function decouper(ligne, sep) {
    let contenu = ligne;
    if (sep === "|") {
      contenu = contenu.trim();
      if (contenu.startsWith("|")) contenu = contenu.slice(1);
      if (contenu.endsWith("|")) contenu = contenu.slice(0, -1);
    }
    const champs = [];
    let courant = "", guillemets = false;
    for (let i = 0; i < contenu.length; i++) {
      const c = contenu[i];
      if (guillemets) {
        if (c === '"' && contenu[i + 1] === '"') { courant += '"'; i++; }
        else if (c === '"') guillemets = false;
        else courant += c;
      } else if (c === '"') guillemets = true;
      else if (c === sep) { champs.push(courant); courant = ""; }
      else courant += c;
    }
    champs.push(courant);
    return champs;
  }
  function joindre(champs, sep) {
    const cellule = v => (v.includes(sep) || v.includes('"') || /^\s|\s$/.test(v) && sep !== "|") ? '"' + v.replace(/"/g, '""') + '"' : v;
    const ligne = champs.map(cellule).join(sep);
    return sep === "|" ? "|" + ligne + "|" : ligne;
  }

  // ---- Pseudonymes ----

  /** Valeurs laissées telles quelles : vides, ou une ou deux majuscules (classes A, B, AX… jamais confondues). */
  const aGarder = v => !v.trim() || /^[A-Z]{1,2}$/.test(v.trim());
  /** « 000123 » et « 123 » désignent le même article : même pseudonyme (le serveur retire aussi les zéros de tête). */
  const forme = v => { const t = v.trim(); return /^\d+$/.test(t) ? (t.replace(/^0+/, "") || "0") : t; };

  async function cleHmac(cle, usage) {
    const base = await crypto.subtle.importKey("raw", cle, { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
    return new Uint8Array(await crypto.subtle.sign("HMAC", base, new TextEncoder().encode(usage)));
  }

  /** Fonction valeur → pseudonyme, stable pour une clé donnée. */
  async function pseudonymiseur(cleClient) {
    const cle = await crypto.subtle.importKey("raw", await cleHmac(cleClient, "koob/pseudonymes"),
      { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
    const memo = new Map();
    return async valeur => {
      const f = forme(valeur);
      let p = memo.get(f);
      if (!p) {
        const o = new Uint8Array(await crypto.subtle.sign("HMAC", cle, new TextEncoder().encode(f)));
        let bits = 0n;
        for (let i = 0; i < 7; i++) bits = (bits << 8n) | BigInt(o[i]);
        p = "ZK";
        for (let i = 0; i < 10; i++) p += ALPHABET[Number((bits >> BigInt(51 - 5 * i)) & 31n)];
        memo.set(f, p);
      }
      return p;
    };
  }

  /**
   * Pseudonymise un fichier d'extraction (texte). Rend le nouveau texte, les colonnes traitées et les
   * correspondances pseudonyme → valeur réelle rencontrées.
   */
  async function pseudonymiserTexte(texte, pseudonyme, supplementaires) {
    const lignes = texte.split(/\r\n|\n|\r/);
    const fin = texte.includes("\r\n") ? "\r\n" : "\n";
    let sep = null, colonnes = [];
    const correspondances = new Map();
    for (let n = 0; n < lignes.length; n++) {
      const l = lignes[n];
      if (!l.trim() || ligneDeTirets(l)) continue;
      if (sep === null) {
        sep = detecterSeparateur(l);
        colonnes = colonnesSensibles(decouper(l, sep).map(e => e.trim()), supplementaires);
        if (!colonnes.length) break;
        continue;
      }
      const champs = decouper(l, sep);
      let change = false;
      for (const c of colonnes) {
        const v = champs[c.i];
        if (v == null || aGarder(v)) continue;
        const p = await pseudonyme(v);
        // Forme affichée par le serveur en mode local : sans les zéros de tête d'un code numérique.
        if (!correspondances.has(p)) correspondances.set(p, forme(v));
        champs[c.i] = p;
        change = true;
      }
      if (change) lignes[n] = joindre(champs, sep);
    }
    return { texte: colonnes.length ? lignes.join(fin) : texte, colonnes: colonnes.map(c => c.nom), correspondances };
  }

  async function pseudonymiserFichier(fichier, pseudonyme, supplementaires) {
    const texte = decoder(new Uint8Array(await fichier.arrayBuffer()));
    const r = await pseudonymiserTexte(texte, pseudonyme, supplementaires);
    if (!r.colonnes.length) return { ...r, fichier };
    const nouveau = new File([new TextEncoder().encode(r.texte)], fichier.name, { type: "text/csv;charset=utf-8" });
    return { ...r, fichier: nouveau };
  }

  // ---- Retour aux vraies valeurs ----

  const neutraliser = t => /^[=+\-@\t\r]/.test(t) && !/^-\d[\d\s.,]*$/.test(t) ? "'" + t : t;

  function reidentifierJson(texte, table) {
    return texte.replace(MOTIF, p => table.has(p) ? JSON.stringify(table.get(p)).slice(1, -1) : p);
  }
  /** Dans un CSV, une valeur réelle qui contient le séparateur ou un guillemet est mise entre guillemets. */
  function reidentifierCsv(texte, table) {
    const sep = detecterSeparateur(texte.split(/\r?\n/, 1)[0] || "");
    return texte.replace(MOTIF, (p, pos) => {
      if (!table.has(p)) return p;
      const v = table.get(p);
      const avant = pos === 0 ? "\n" : texte[pos - 1], apres = texte[pos + p.length] ?? "\n";
      const celluleEntiere = (avant === sep || avant === "\n" || avant === "\r") && (apres === sep || apres === "\n" || apres === "\r");
      if (!celluleEntiere) return v.replace(/"/g, avant === '"' ? '""' : '"');
      const w = neutraliser(v);
      return /[";\t,\r\n|]/.test(w) && (w.includes(sep) || w.includes('"') || /[\r\n]/.test(w)) ? '"' + w.replace(/"/g, '""') + '"' : w;
    });
  }
  const reidentifierTexte = (texte, table) => texte.replace(MOTIF, p => table.has(p) ? table.get(p) : p);

  /** Valeurs réelles saisies ou affichées par une page, renvoyées au serveur : remplacées par leur pseudonyme. */
  function versPseudonymes(valeur, inverse) {
    if (typeof valeur === "string") return !aGarder(valeur) && inverse.has(valeur) ? inverse.get(valeur) : valeur;
    if (Array.isArray(valeur)) return valeur.map(v => versPseudonymes(v, inverse));
    if (valeur && typeof valeur === "object") {
      const o = {};
      for (const [k, v] of Object.entries(valeur)) o[versPseudonymes(k, inverse)] = versPseudonymes(v, inverse);
      return o;
    }
    return valeur;
  }

  // ---- Table de correspondance chiffrée ----

  async function cleTable(cleClient) {
    return crypto.subtle.importKey("raw", await cleHmac(cleClient, "koob/correspondances"), "AES-GCM", false, ["encrypt", "decrypt"]);
  }
  async function transformer(octets, flux) {
    return new Uint8Array(await new Response(new Blob([octets]).stream().pipeThrough(flux)).arrayBuffer());
  }
  async function chiffrerTable(table, cleClient) {
    const clair = await transformer(new TextEncoder().encode(JSON.stringify([...table])), new CompressionStream("gzip"));
    const iv = crypto.getRandomValues(new Uint8Array(12));
    const chiffre = new Uint8Array(await crypto.subtle.encrypt({ name: "AES-GCM", iv }, await cleTable(cleClient), clair));
    const sortie = new Uint8Array(12 + chiffre.length);
    sortie.set(iv); sortie.set(chiffre, 12);
    return sortie;
  }
  async function dechiffrerTable(octets, cleClient) {
    const clair = await crypto.subtle.decrypt({ name: "AES-GCM", iv: octets.slice(0, 12) }, await cleTable(cleClient), octets.slice(12));
    const json = new TextDecoder().decode(await transformer(new Uint8Array(clair), new DecompressionStream("gzip")));
    return new Map(JSON.parse(json));
  }

  const b64url = o => btoa(String.fromCharCode(...o)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
  const deB64url = s => Uint8Array.from(atob(s.replace(/-/g, "+").replace(/_/g, "/")), c => c.charCodeAt(0));
  const nouvelleCle = () => b64url(crypto.getRandomValues(new Uint8Array(32)));

  racine.koobAnonymisation = {
    MOTIF, normaliser, colonnesSensibles, decouper, joindre, detecterSeparateur, decoder,
    pseudonymiseur, pseudonymiserTexte, pseudonymiserFichier,
    reidentifierJson, reidentifierCsv, reidentifierTexte, versPseudonymes,
    chiffrerTable, dechiffrerTable, nouvelleCle, b64url, deB64url,
  };
})(typeof window !== "undefined" ? window : globalThis);
