"use strict";
/* Fonctions partagées par les pages Décisions et Réseau & SDLI. */
const $ = id => document.getElementById(id);
const CLE_PARAMS = "koob.parametres";
const fmt0 = new Intl.NumberFormat("fr-FR", { maximumFractionDigits: 0 });
const fmt1 = new Intl.NumberFormat("fr-FR", { maximumFractionDigits: 1 });
const pct = new Intl.NumberFormat("fr-FR", { style: "percent", maximumFractionDigits: 0 });

function euros(v) {
  if (v == null || Number.isNaN(v)) return "—";
  const a = Math.abs(v);
  if (a >= 1e6) return fmt1.format(v / 1e6) + " M€";
  if (a >= 1e4) return fmt0.format(v / 1e3) + " k€";
  return fmt0.format(v) + " €";
}
function qte(v) { return v == null ? "—" : (Math.abs(v) >= 100 ? fmt0.format(v) : fmt1.format(v)); }
function esc(s) { return String(s ?? "").replace(/[&<>"']/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c])); }
function dateFr(iso) {
  if (!iso) return "";
  const d = iso.length > 10 ? new Date(iso) : new Date(iso + "T00:00:00");
  return d.toLocaleDateString("fr-FR", { day: "numeric", month: "short", year: "numeric" });
}
function aujourdhui() { const d = new Date(); return new Date(d.getTime() - d.getTimezoneOffset() * 6e4).toISOString().slice(0, 10); }

async function api(url, options) {
  const r = await fetch(url, options);
  if (!r.ok) {
    let msg = r.status + " " + r.statusText;
    try { const j = await r.json(); msg = j.detail || j.title || msg; } catch (_) {}
    throw new Error(msg);
  }
  return r.status === 204 ? null : r.json();
}
const envoyer = (url, methode, corps) => api(url, { method: methode, headers: { "Content-Type": "application/json" }, body: JSON.stringify(corps) });

/** Réglages de l'analyse du tableau de bord (enregistrés dans le navigateur), ou ceux par défaut. */
async function parametresCourants() {
  try { const s = localStorage.getItem(CLE_PARAMS); if (s) return JSON.parse(s); } catch (_) {}
  return api("/api/analyse/parametres");
}
function utiliserSurTableauDeBord(parametres) {
  try { localStorage.setItem(CLE_PARAMS, JSON.stringify(parametres)); } catch (_) {}
  location.href = "/";
}

function ouvrirTiroir(id) { $(id).classList.add("ouvert"); $("voile").classList.add("ouvert"); }
function fermerTiroirs() { document.querySelectorAll(".tiroir").forEach(t => t.classList.remove("ouvert")); $("voile").classList.remove("ouvert"); }
document.addEventListener("keydown", e => { if (e.key === "Escape") fermerTiroirs(); });
document.addEventListener("DOMContentLoaded", () => { if ($("voile")) $("voile").onclick = fermerTiroirs; });

function options(valeurs, courant) {
  return Object.entries(valeurs).map(([k, v]) => `<option value="${esc(k)}" ${k === courant ? "selected" : ""}>${esc(v)}</option>`).join("");
}
function ecart(v, ref, inverse = false) {
  if (ref == null || v == null) return "";
  const d = v - ref;
  if (Math.abs(d) < 0.5) return `<span class="doux">=</span>`;
  const bien = inverse ? d > 0 : d < 0;
  return `<span class="${bien ? "gain" : "perte"}">${d > 0 ? "+" : "−"}${euros(Math.abs(d))}</span>`;
}

/** Cases cochées dans l'ordre où l'utilisateur les a cochées : la première sert de référence. */
const ordreCoches = {};
document.addEventListener("change", e => {
  const c = e.target;
  if (c.type !== "checkbox" || !c.className) return;
  const liste = ordreCoches[c.className] = (ordreCoches[c.className] || []).filter(v => v !== c.value);
  if (c.checked) liste.push(c.value);
});
function cochesDansLOrdre(classe) {
  const presentes = new Set([...document.querySelectorAll("." + classe + ":checked")].map(c => c.value));
  return (ordreCoches[classe] || []).filter(v => presentes.has(v));
}
