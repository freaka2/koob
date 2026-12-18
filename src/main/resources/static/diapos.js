"use strict";
/*
 * Présentations PowerPoint (.pptx) écrites dans le navigateur, sans dépendance : une diapositive par rubrique d'un
 * rituel (titre, liste à puces, tableau, chiffres clés), modifiable ensuite dans PowerPoint, Keynote ou Impress.
 *
 * S'appuie sur l'archive ZIP de classeur.js. Testé sous Node (src/test/js).
 */
(function (racine) {
  const C = racine.koobClasseur ?? (typeof require === "function" ? require("./classeur.js") : null);
  const { zip, xmlTexte } = C;
  const t = s => racine.koobI18n?.t(s) ?? s;

  /** 16:9, en EMU (914 400 par pouce). */
  const LARGEUR = 12192000, HAUTEUR = 6858000, MARGE = 457200;
  const ACCENT = "2F5BEA", DOUX = "5D6470", TEXTE = "16181D", TRAIT = "E3E6EB", PERTE = "D9480F", GAIN = "0C8A5F";
  const NS = `xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"`;
  const ENTETE = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>`;
  /** Lignes de tableau au plus par diapositive ; au-delà, la place restante décide et la suite est mentionnée. */
  const LIGNES_MAX = 12, HAUTEUR_LIGNE = 370840, BAS = HAUTEUR - 594360, HAUTEUR_NOTE = 365760, HAUTEUR_SUITE = 320040;

  const run = (texte, { taille = 1800, gras = false, couleur = TEXTE } = {}) =>
    `<a:r><a:rPr lang="fr-FR" sz="${taille}"${gras ? ` b="1"` : ""} dirty="0"><a:solidFill><a:srgbClr val="${couleur}"/></a:solidFill></a:rPr><a:t>${xmlTexte(texte)}</a:t></a:r>`;
  const paragraphe = (texte, style, puce) => `<a:p>${puce ? `<a:pPr marL="285750" indent="-285750"><a:buFont typeface="Arial"/><a:buChar char="•"/></a:pPr>` : ""}${texte === "" ? `<a:endParaRPr lang="fr-FR" sz="${style?.taille ?? 1800}"/>` : run(texte, style)}</a:p>`;

  /** Zone de texte : un paragraphe par élément de la liste. */
  function zoneTexte(id, nom, x, y, cx, cy, paragraphes, { puces = false, style = {}, ancre = "t" } = {}) {
    return `<p:sp><p:nvSpPr><p:cNvPr id="${id}" name="${xmlTexte(nom)}"/><p:cNvSpPr txBox="1"/><p:nvPr/></p:nvSpPr>
      <p:spPr><a:xfrm><a:off x="${x}" y="${y}"/><a:ext cx="${cx}" cy="${cy}"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom><a:noFill/></p:spPr>
      <p:txBody><a:bodyPr wrap="square" lIns="0" rIns="0" anchor="${ancre}"><a:normAutofit/></a:bodyPr><a:lstStyle/>${paragraphes.map(t => paragraphe(t, style, puces)).join("")}</p:txBody></p:sp>`;
  }

  /** Bandeau de couleur sous le titre. */
  const bandeau = (id, y, x = MARGE) => `<p:sp><p:nvSpPr><p:cNvPr id="${id}" name="Bandeau"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr>
      <p:spPr><a:xfrm><a:off x="${x}" y="${y}"/><a:ext cx="914400" cy="45720"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom><a:solidFill><a:srgbClr val="${ACCENT}"/></a:solidFill><a:ln><a:noFill/></a:ln></p:spPr></p:sp>`;

  /** Tableau : en-tête sur fond d'accent, lignes alternées, colonnes réparties selon les poids donnés. */
  function tableau(id, x, y, cx, entetes, lignes, poids) {
    const total = (poids ?? entetes.map(() => 1)).reduce((s, p) => s + p, 0);
    const largeurs = entetes.map((_, i) => Math.round(cx * (poids ? poids[i] : 1) / total));
    const hauteur = HAUTEUR_LIGNE;
    const cellule = (t, entete, pair) => `<a:tc><a:txBody><a:bodyPr/><a:lstStyle/>${paragraphe(String(t ?? ""),
      { taille: 1200, gras: entete, couleur: entete ? "FFFFFF" : TEXTE })}</a:txBody><a:tcPr marL="68580" marR="68580" marT="34290" marB="34290">
      <a:lnL w="0"><a:noFill/></a:lnL><a:lnR w="0"><a:noFill/></a:lnR><a:lnT w="6350"><a:solidFill><a:srgbClr val="${TRAIT}"/></a:solidFill></a:lnT><a:lnB w="6350"><a:solidFill><a:srgbClr val="${TRAIT}"/></a:solidFill></a:lnB>
      <a:solidFill><a:srgbClr val="${entete ? ACCENT : pair ? "F4F5F7" : "FFFFFF"}"/></a:solidFill></a:tcPr></a:tc>`;
    const rangee = (l, entete, pair) => `<a:tr h="${hauteur}">${entetes.map((_, i) => cellule(l[i], entete, pair)).join("")}</a:tr>`;
    return `<p:graphicFrame><p:nvGraphicFramePr><p:cNvPr id="${id}" name="Tableau"/><p:cNvGraphicFramePr><a:graphicFrameLocks noGrp="1"/></p:cNvGraphicFramePr><p:nvPr/></p:nvGraphicFramePr>
      <p:xfrm><a:off x="${x}" y="${y}"/><a:ext cx="${cx}" cy="${hauteur * (lignes.length + 1)}"/></p:xfrm>
      <a:graphic><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/table"><a:tbl><a:tblPr firstRow="1" bandRow="1"/>
      <a:tblGrid>${largeurs.map(w => `<a:gridCol w="${w}"/>`).join("")}</a:tblGrid>
      ${rangee(entetes, true, false)}${lignes.map((l, i) => rangee(l, false, i % 2 === 1)).join("")}</a:tbl></a:graphicData></a:graphic></p:graphicFrame>`;
  }

  /** Tuile de chiffre clé : libellé, valeur, détail. */
  function tuile(id, x, y, cx, cy, t) {
    const couleur = t.ton === "rouge" ? PERTE : t.ton === "vert" ? GAIN : TEXTE;
    return `<p:sp><p:nvSpPr><p:cNvPr id="${id}" name="Chiffre"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr>
      <p:spPr><a:xfrm><a:off x="${x}" y="${y}"/><a:ext cx="${cx}" cy="${cy}"/></a:xfrm><a:prstGeom prst="roundRect"><a:avLst/></a:prstGeom>
        <a:solidFill><a:srgbClr val="F4F5F7"/></a:solidFill><a:ln><a:noFill/></a:ln></p:spPr>
      <p:txBody><a:bodyPr wrap="square" lIns="137160" rIns="137160" tIns="91440" bIns="91440" anchor="ctr"><a:normAutofit/></a:bodyPr><a:lstStyle/>
        ${paragraphe(t.libelle, { taille: 1300, couleur: DOUX })}${paragraphe(t.valeur, { taille: 3200, gras: true, couleur })}${paragraphe(t.detail ?? "", { taille: 1100, couleur: DOUX })}</p:txBody></p:sp>`;
  }

  /**
   * Une diapositive : { titre, sousTitre } pour la couverture, sinon { titre, puces, tableau: { entetes, lignes, poids },
   * chiffres: [{ libelle, valeur, detail, ton }], note } ; un tableau trop long est coupé avec la mention du reste.
   */
  function diapoXml(d, numero, total, pied) {
    const formes = [];
    let id = 2;
    if (d.couverture) {
      formes.push(zoneTexte(id++, "Titre", MARGE * 2, 2057400, LARGEUR - MARGE * 4, 1143000, [d.titre], { style: { taille: 4000, gras: true }, ancre: "b" }));
      formes.push(bandeau(id++, 3292000, MARGE * 2));
      formes.push(zoneTexte(id++, "Sous-titre", MARGE * 2, 3474720, LARGEUR - MARGE * 4, 1371600, d.sousTitre ?? [], { style: { taille: 2000, couleur: DOUX } }));
    } else {
      formes.push(zoneTexte(id++, "Titre", MARGE, 320040, LARGEUR - MARGE * 2, 685800, [d.titre], { style: { taille: 2800, gras: true }, ancre: "b" }));
      formes.push(bandeau(id++, 1051560));
      let y = 1280160;
      if (d.chiffres?.length) {
        const n = d.chiffres.length, ecart = 182880, cx = Math.floor((LARGEUR - MARGE * 2 - ecart * (n - 1)) / n);
        d.chiffres.forEach((t, i) => formes.push(tuile(id++, MARGE + i * (cx + ecart), y, cx, 1188720, t)));
        y += 1188720 + 228600;
      }
      if (d.puces?.length) {
        const cy = Math.min(HAUTEUR - y - 731520, 457200 * d.puces.length + 91440);
        formes.push(zoneTexte(id++, "Texte", MARGE, y, LARGEUR - MARGE * 2, cy, d.puces, { puces: true, style: { taille: 1800 } }));
        y += cy + 91440;
      }
      if (d.tableau) {
        const tab = d.tableau, reserve = (d.note ? HAUTEUR_NOTE + 91440 : 0);
        const place = Math.floor((BAS - reserve - y) / HAUTEUR_LIGNE) - 1;
        const coupe = tab.lignes.length > Math.min(LIGNES_MAX, place);
        const max = Math.max(1, Math.min(LIGNES_MAX, coupe ? Math.floor((BAS - reserve - HAUTEUR_SUITE - y) / HAUTEUR_LIGNE) - 1 : place));
        const lignes = tab.lignes.slice(0, max);
        if (lignes.length) {
          formes.push(tableau(id++, MARGE, y, LARGEUR - MARGE * 2, tab.entetes, lignes, tab.poids));
          y += HAUTEUR_LIGNE * (lignes.length + 1) + 45720;
          if (tab.lignes.length > lignes.length) {
            formes.push(zoneTexte(id++, "Suite", MARGE, y, LARGEUR - MARGE * 2, HAUTEUR_SUITE,
              [t(`et ${tab.lignes.length - lignes.length} autres`)], { style: { taille: 1100, couleur: DOUX } }));
            y += HAUTEUR_SUITE;
          }
        } else {
          formes.push(zoneTexte(id++, "Vide", MARGE, y, LARGEUR - MARGE * 2, 457200, [tab.vide ?? t("Rien à signaler.")], { style: { taille: 1600, couleur: DOUX } }));
          y += 457200;
        }
      }
      if (d.note) formes.push(zoneTexte(id++, "Note", MARGE, Math.min(y + 91440, BAS - HAUTEUR_NOTE), LARGEUR - MARGE * 2, HAUTEUR_NOTE, [d.note], { style: { taille: 1200, couleur: DOUX } }));
    }
    formes.push(zoneTexte(id++, "Pied", MARGE, HAUTEUR - 502920, LARGEUR - MARGE * 2, 274320, [`${pied} · ${numero}/${total}`],
      { style: { taille: 1000, couleur: DOUX } }));
    return `${ENTETE}<p:sld ${NS}><p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
      <p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>
      ${formes.join("")}</p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sld>`;
  }

  const THEME = `${ENTETE}<a:theme xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" name="koob"><a:themeElements>
    <a:clrScheme name="koob"><a:dk1><a:srgbClr val="${TEXTE}"/></a:dk1><a:lt1><a:srgbClr val="FFFFFF"/></a:lt1><a:dk2><a:srgbClr val="${DOUX}"/></a:dk2><a:lt2><a:srgbClr val="F4F5F7"/></a:lt2>
      <a:accent1><a:srgbClr val="${ACCENT}"/></a:accent1><a:accent2><a:srgbClr val="${GAIN}"/></a:accent2><a:accent3><a:srgbClr val="${PERTE}"/></a:accent3>
      <a:accent4><a:srgbClr val="8A5CF5"/></a:accent4><a:accent5><a:srgbClr val="B7791F"/></a:accent5><a:accent6><a:srgbClr val="7B9BFF"/></a:accent6>
      <a:hlink><a:srgbClr val="${ACCENT}"/></a:hlink><a:folHlink><a:srgbClr val="8A5CF5"/></a:folHlink></a:clrScheme>
    <a:fontScheme name="koob"><a:majorFont><a:latin typeface="Calibri"/><a:ea typeface=""/><a:cs typeface=""/></a:majorFont><a:minorFont><a:latin typeface="Calibri"/><a:ea typeface=""/><a:cs typeface=""/></a:minorFont></a:fontScheme>
    <a:fmtScheme name="koob"><a:fillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:fillStyleLst>
      <a:lnStyleLst><a:ln w="6350"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln><a:ln w="12700"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln><a:ln w="19050"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln></a:lnStyleLst>
      <a:effectStyleLst><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle></a:effectStyleLst>
      <a:bgFillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:bgFillStyleLst></a:fmtScheme>
    </a:themeElements><a:objectDefaults/><a:extraClrSchemeLst/></a:theme>`;

  const ARBRE_VIDE = `<p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr></p:spTree>`;
  const REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships/";
  const rels = liens => `${ENTETE}<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">${liens.map(([id, type, cible]) =>
    `<Relationship Id="${id}" Type="${REL}${type}" Target="${cible}"/>`).join("")}</Relationships>`;

  /** Présentation .pptx : diapositives décrites comme pour diapoXml, pied commun en bas de chacune. */
  function presentation(diapos, { pied = "koob" } = {}) {
    if (!diapos.length) throw new Error("Une présentation demande au moins une diapositive");
    const n = diapos.length;
    const types = `${ENTETE}<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/>
      <Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/>
      <Override PartName="/ppt/slideMasters/slideMaster1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml"/>
      <Override PartName="/ppt/slideLayouts/slideLayout1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml"/>
      <Override PartName="/ppt/theme/theme1.xml" ContentType="application/vnd.openxmlformats-officedocument.theme+xml"/>
      ${diapos.map((_, i) => `<Override PartName="/ppt/slides/slide${i + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slide+xml"/>`).join("")}</Types>`;
    const fichiers = [
      ["[Content_Types].xml", types],
      ["_rels/.rels", rels([["rId1", "officeDocument", "ppt/presentation.xml"]])],
      ["ppt/presentation.xml", `${ENTETE}<p:presentation ${NS} saveSubsetFonts="1"><p:sldMasterIdLst><p:sldMasterId id="2147483648" r:id="rId1"/></p:sldMasterIdLst>
        <p:sldIdLst>${diapos.map((_, i) => `<p:sldId id="${256 + i}" r:id="rId${i + 2}"/>`).join("")}</p:sldIdLst>
        <p:sldSz cx="${LARGEUR}" cy="${HAUTEUR}"/><p:notesSz cx="6858000" cy="9144000"/></p:presentation>`],
      ["ppt/_rels/presentation.xml.rels", rels([["rId1", "slideMaster", "slideMasters/slideMaster1.xml"],
        ...diapos.map((_, i) => [`rId${i + 2}`, "slide", `slides/slide${i + 1}.xml`]), [`rId${n + 2}`, "theme", "theme/theme1.xml"]])],
      ["ppt/slideMasters/slideMaster1.xml", `${ENTETE}<p:sldMaster ${NS}><p:cSld><p:bg><p:bgPr><a:solidFill><a:srgbClr val="FFFFFF"/></a:solidFill><a:effectLst/></p:bgPr></p:bg>${ARBRE_VIDE}</p:cSld>
        <p:clrMap bg1="lt1" tx1="dk1" bg2="lt2" tx2="dk2" accent1="accent1" accent2="accent2" accent3="accent3" accent4="accent4" accent5="accent5" accent6="accent6" hlink="hlink" folHlink="folHlink"/>
        <p:sldLayoutIdLst><p:sldLayoutId id="2147483649" r:id="rId1"/></p:sldLayoutIdLst><p:txStyles><p:titleStyle/><p:bodyStyle/><p:otherStyle/></p:txStyles></p:sldMaster>`],
      ["ppt/slideMasters/_rels/slideMaster1.xml.rels", rels([["rId1", "slideLayout", "../slideLayouts/slideLayout1.xml"], ["rId2", "theme", "../theme/theme1.xml"]])],
      ["ppt/slideLayouts/slideLayout1.xml", `${ENTETE}<p:sldLayout ${NS} type="blank" preserve="1"><p:cSld name="Vide">${ARBRE_VIDE}</p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sldLayout>`],
      ["ppt/slideLayouts/_rels/slideLayout1.xml.rels", rels([["rId1", "slideMaster", "../slideMasters/slideMaster1.xml"]])],
      ["ppt/theme/theme1.xml", THEME],
      ...diapos.flatMap((d, i) => [
        [`ppt/slides/slide${i + 1}.xml`, diapoXml(d, i + 1, n, pied)],
        [`ppt/slides/_rels/slide${i + 1}.xml.rels`, rels([["rId1", "slideLayout", "../slideLayouts/slideLayout1.xml"]])],
      ]),
    ];
    const archive = zip(fichiers);
    return new Blob([archive], { type: "application/vnd.openxmlformats-officedocument.presentationml.presentation" });
  }

  const api = { presentation, LIGNES_MAX };
  if (typeof module !== "undefined" && module.exports) module.exports = api;
  racine.koobDiapos = api;
})(typeof window !== "undefined" ? window : globalThis);
