/* Requêtes SQL en lecture seule (section #sql de donnees.html). S'appuie sur $, esc et appel. */
const EXEMPLES_SQL = [
  ["Les 10 articles les plus consommés en valeur", `SELECT a.code, a.designation, -sum(m.quantite) AS quantite,
       -sum(m.quantite * a.prix_unitaire) AS valeur
FROM mouvements m JOIN articles a ON a.code = m.code_article AND a.site = m.site
WHERE m.type = 'CONSOMMATION'
GROUP BY ALL ORDER BY valeur DESC LIMIT 10`],
  ["Articles sans aucun mouvement", `SELECT a.code, a.site, a.designation, a.stock_actuel
FROM articles a
WHERE NOT EXISTS (SELECT 1 FROM mouvements m WHERE m.code_article = a.code AND m.site = a.site)`],
  ["Mouvements par code ERP et type", `SELECT code_origine, type, count(*) AS mouvements, sum(quantite) AS quantite
FROM mouvements GROUP BY ALL ORDER BY mouvements DESC`],
  ["Retards fournisseurs (jours)", `SELECT fournisseur, count(*) AS receptions,
       avg(date_reception - date_prevue) AS retard_moyen
FROM receptions WHERE date_prevue IS NOT NULL
GROUP BY ALL ORDER BY retard_moyen DESC`],
  ["Décrire la table des mouvements", "DESCRIBE mouvements"],
];
const nfSql = new Intl.NumberFormat("fr-FR", { maximumFractionDigits: 3 });
let dernierSql = null;

$("exemplesSql").innerHTML = EXEMPLES_SQL.map(([l], i) => `<button type="button" data-exemple="${i}">${esc(l)}</button>`).join("");
$("exemplesSql").onclick = e => {
  const b = e.target.closest("[data-exemple]"); if (!b) return;
  $("requeteSql").value = EXEMPLES_SQL[b.dataset.exemple][1];
  executerSql();
};
$("executerSql").onclick = executerSql;
$("requeteSql").onkeydown = e => { if (e.key === "Enter" && (e.ctrlKey || e.metaKey)) { e.preventDefault(); executerSql(); } };
$("exporterSql").onclick = () => {
  if (!dernierSql) return;
  const cel = v => { const t = v == null ? "" : typeof v === "number" ? String(v).replace(".", ",") : String(v); return /[;"\n]/.test(t) ? `"${t.replaceAll('"', '""')}"` : t; };
  const csv = [dernierSql.colonnes, ...dernierSql.lignes].map(l => l.map(cel).join(";")).join("\r\n");
  const a = document.createElement("a");
  a.href = URL.createObjectURL(new Blob(["﻿" + csv], { type: "text/csv;charset=utf-8" }));
  a.download = "koob-requete.csv"; a.click(); URL.revokeObjectURL(a.href);
};

async function executerSql() {
  const sql = $("requeteSql").value.trim();
  if (!sql) return;
  $("executerSql").disabled = true;
  $("bilanSql").className = ""; $("bilanSql").textContent = "…";
  try {
    const r = await appel("/api/sql", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ sql }) });
    dernierSql = r;
    $("bilanSql").innerHTML = `<span>${nfSql.format(r.lignes.length)} ligne(s)</span>${r.tronque ? " · <span>tronqué : affinez la requête</span>" : ""} · ${r.dureeMs} ms`;
    $("resultatSql").innerHTML = `<thead><tr>${r.colonnes.map(c => `<th data-sans-traduction>${esc(c)}</th>`).join("")}</tr></thead><tbody data-sans-traduction>`
      + r.lignes.map(l => "<tr>" + l.map(v => typeof v === "number" ? `<td class="n">${nfSql.format(v)}</td>` : `<td>${esc(v ?? "")}</td>`).join("") + "</tr>").join("") + "</tbody>";
    $("exporterSql").disabled = false;
  } catch (e) {
    dernierSql = null;
    $("bilanSql").className = "erreur"; $("bilanSql").textContent = e.message;
    $("resultatSql").innerHTML = ""; $("exporterSql").disabled = true;
  }
  $("executerSql").disabled = false;
}
