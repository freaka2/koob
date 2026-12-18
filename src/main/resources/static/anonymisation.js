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

  /** Fonction valeur → pseudonyme, stable pour une clé donnée ; « connu » rend sans attendre un pseudonyme déjà calculé. */
  async function pseudonymiseur(cleClient) {
    const cle = await crypto.subtle.importKey("raw", await cleHmac(cleClient, "koob/pseudonymes"),
      { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
    const memo = new Map();
    const calculer = async valeur => {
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
    calculer.connu = valeur => memo.get(forme(valeur));
    return calculer;
  }

  /**
   * Traitement ligne à ligne d'un fichier d'extraction : la première ligne utile donne le séparateur et les colonnes
   * à pseudonymiser, les suivantes sont réécrites. Garde les correspondances pseudonyme → valeur réelle rencontrées.
   */
  function traitement(pseudonyme, supplementaires) {
    let sep = null;
    const t = { colonnes: [], correspondances: new Map(), aucune: false };
    t.ligne = async l => {
      if (t.aucune || !l.trim() || ligneDeTirets(l)) return l;
      if (sep === null) {
        sep = detecterSeparateur(l);
        t.colonnes = colonnesSensibles(decouper(l, sep).map(e => e.trim()), supplementaires);
        t.aucune = !t.colonnes.length;
        return l;
      }
      const champs = decouper(l, sep);
      let change = false;
      for (const c of t.colonnes) {
        const v = champs[c.i];
        if (v == null || aGarder(v)) continue;
        const p = pseudonyme.connu?.(v) ?? await pseudonyme(v);
        // Forme affichée par le serveur en mode local : sans les zéros de tête d'un code numérique.
        if (!t.correspondances.has(p)) t.correspondances.set(p, forme(v));
        champs[c.i] = p;
        change = true;
      }
      return change ? joindre(champs, sep) : l;
    };
    return t;
  }

  /**
   * Pseudonymise un fichier d'extraction (texte). Rend le nouveau texte, les colonnes traitées et les
   * correspondances pseudonyme → valeur réelle rencontrées.
   */
  async function pseudonymiserTexte(texte, pseudonyme, supplementaires) {
    const lignes = texte.split(/\r\n|\n|\r/);
    const fin = texte.includes("\r\n") ? "\r\n" : "\n";
    const t = traitement(pseudonyme, supplementaires);
    for (let n = 0; n < lignes.length && !t.aucune; n++) lignes[n] = await t.ligne(lignes[n]);
    return { texte: t.colonnes.length ? lignes.join(fin) : texte, colonnes: t.colonnes.map(c => c.nom), correspondances: t.correspondances };
  }

  /** Compresse un fichier en gzip, au fil de l'eau ; le serveur reconnaît la compression. */
  async function compresser(fichier) {
    const blob = await new Response(fichier.stream().pipeThrough(new CompressionStream("gzip"))).blob();
    return new File([blob], fichier.name, { type: "application/gzip" });
  }

  /** Une passe sur le fichier, décodé dans l'encodage donné ; la sortie (UTF-8) est compressée au fil de l'eau. */
  async function passe(fichier, encodage, pseudonyme, supplementaires) {
    const t = traitement(pseudonyme, supplementaires);
    const lecteur = fichier.stream().pipeThrough(new TextDecoderStream(encodage, { fatal: encodage === "utf-8" })).getReader();
    const { readable, writable } = new TransformStream();
    const sortie = new Response(readable.pipeThrough(new TextEncoderStream()).pipeThrough(new CompressionStream("gzip"))).blob();
    const ecrivain = writable.getWriter();
    let reste = "", fin = null, tampon = "";
    const vider = async () => { if (tampon) { await ecrivain.write(tampon); tampon = ""; } };
    try {
      for (;;) {
        const { value, done } = await lecteur.read();
        const texte = reste + (value ?? "");
        // Découpe en lignes complètes ; un « \r » en fin de morceau attend le suivant (peut-être un « \r\n »).
        const coupe = done ? texte.length : Math.max(texte.lastIndexOf("\n") + 1, texte.endsWith("\r") ? 0 : texte.lastIndexOf("\r") + 1);
        reste = texte.slice(coupe);
        const bloc = texte.slice(0, coupe);
        if (bloc) {
          fin ??= bloc.includes("\r\n") ? "\r\n" : "\n";
          const lignes = bloc.split(/\r\n|\n|\r/);
          if (!done && lignes[lignes.length - 1] === "") lignes.pop();
          for (let i = 0; i < lignes.length; i++) {
            const derniere = done && i === lignes.length - 1;
            tampon += (await t.ligne(lignes[i])) + (derniere ? "" : fin);
            if (tampon.length > 1 << 20) await vider();
          }
        }
        if (t.aucune) {
          // Rien à pseudonymiser : on s'arrête là, l'appelant compresse le fichier tel quel.
          await lecteur.cancel().catch(() => {});
          await ecrivain.abort().catch(() => {});
          sortie.catch(() => {});
          return { t, blob: null };
        }
        if (done) break;
      }
      await vider();
      await ecrivain.close();
    } catch (e) {
      sortie.catch(() => {});
      await ecrivain.abort(e).catch(() => {});
      await lecteur.cancel().catch(() => {});
      throw e;
    }
    return { t, blob: await sortie };
  }

  /**
   * Pseudonymise un fichier d'extraction sans jamais le tenir en entier en mémoire, et le rend compressé en gzip.
   * Encodage : UTF-8, ou Windows-1252 si le fichier n'est pas de l'UTF-8 valide (seconde passe), comme le serveur.
   */
  async function pseudonymiserFichier(fichier, pseudonyme, supplementaires) {
    let r;
    try { r = await passe(fichier, "utf-8", pseudonyme, supplementaires); }
    catch (e) {
      if (!(e instanceof TypeError)) throw e;
      r = await passe(fichier, "windows-1252", pseudonyme, supplementaires);
    }
    const colonnes = r.t.colonnes.map(c => c.nom);
    const sortie = colonnes.length ? new File([r.blob], fichier.name, { type: "application/gzip" }) : await compresser(fichier);
    return { fichier: sortie, colonnes, correspondances: r.t.correspondances };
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

  // Valeurs réelles connues, les plus longues d'abord (une désignation avant le code qu'elle contient), par table.
  const clesTriees = new WeakMap();
  function clesDe(inverse) {
    const c = clesTriees.get(inverse);
    if (c && c.taille === inverse.size) return c.cles;
    const cles = [...inverse.keys()].filter(k => k.length >= 2 && !aGarder(k)).sort((x, y) => y.length - x.length);
    clesTriees.set(inverse, { taille: inverse.size, cles });
    return cles;
  }
  const estMot = c => c !== undefined && /[\p{L}\p{N}]/u.test(c);

  /**
   * Valeurs réelles écrites dans un texte libre (« ROUL-6204 · surstock », une observation, un titre d'action) :
   * chacune, prise comme un mot entier, devient son pseudonyme. Au retour, reidentifier rétablit le texte.
   */
  function pseudonymiserDansTexte(texte, inverse) {
    const trouves = [];
    for (const k of clesDe(inverse)) {
      if (k.length > texte.length) continue;
      for (let i = texte.indexOf(k); i >= 0; i = texte.indexOf(k, i + 1)) {
        const fin = i + k.length;
        if (estMot(texte[i - 1]) || estMot(texte[fin]) || trouves.some(t => i < t.fin && fin > t.debut)) continue;
        trouves.push({ debut: i, fin, pseudonyme: inverse.get(k) });
      }
    }
    if (!trouves.length) return texte;
    trouves.sort((x, y) => x.debut - y.debut);
    let sortie = "", pos = 0;
    for (const t of trouves) { sortie += texte.slice(pos, t.debut) + t.pseudonyme; pos = t.fin; }
    return sortie + texte.slice(pos);
  }

  /** Valeurs réelles saisies ou affichées par une page, renvoyées au serveur : remplacées par leur pseudonyme. */
  function versPseudonymes(valeur, inverse) {
    if (typeof valeur === "string") {
      if (aGarder(valeur)) return valeur;
      if (inverse.has(valeur)) return inverse.get(valeur);
      // Seul un texte libre (avec des espaces) est parcouru : un corps peut porter des milliers de codes isolés.
      return /\s/.test(valeur) ? pseudonymiserDansTexte(valeur, inverse) : valeur;
    }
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
    pseudonymiseur, pseudonymiserTexte, pseudonymiserFichier, compresser,
    reidentifierJson, reidentifierCsv, reidentifierTexte, versPseudonymes,
    chiffrerTable, dechiffrerTable, nouvelleCle, b64url, deB64url,
  };
})(typeof window !== "undefined" ? window : globalThis);
