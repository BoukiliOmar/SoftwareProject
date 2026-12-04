/* Yallah Nsafro — homepage: inspiration grid + continent filter, saved destinations,
   travel stories, footer newsletter. Runs after main.js; uses window.YN. */
(function () {
  "use strict";
  const { $, $$, toast, esc, fmt } = window.YN;

  const SAVED_KEY = "yn_saved_dests";
  let continent = "all";

  function getSaved() {
    try { return JSON.parse(localStorage.getItem(SAVED_KEY) || "[]"); } catch (e) { return []; }
  }
  function setSaved(list) {
    try { localStorage.setItem(SAVED_KEY, JSON.stringify(list)); } catch (e) { /* storage unavailable */ }
  }

  /* ---------- Inspiration grid ---------- */
  function renderInspiration() {
    const grid = $("#inspGrid"); if (!grid) return;
    const saved = getSaved();
    const list = DESTINATIONS.filter((d) => continent === "all" || d.continent === continent);
    grid.innerHTML = list.length ? list.map((d, i) => {
      const isSaved = saved.includes(d.id);
      return `
      <article class="insp-card reveal${i % 5 === 0 ? " insp-wide" : ""}">
        <div class="insp-img"><img src="${d.img}" alt="${esc(d.city)} — ${esc(d.country)}" loading="lazy">
          <button class="save-heart${isSaved ? " saved" : ""}" data-save-dest="${d.id}" aria-label="Save ${esc(d.city)}">${isSaved ? "♥" : "♡"}</button>
          <span class="insp-badge">${esc(d.continent)}</span></div>
        <div class="insp-body">
          <span class="kicker">${esc(d.city)}, ${esc(d.country)}</span>
          <h3>${esc(d.city)}</h3>
          <p>${esc(d.blurb)}</p>
          <p class="insp-meta">★ ${d.rating} · from ${fmt(d.hotelNightUSD)}/night · ~${d.flightHours}h flights</p>
          <div class="insp-actions">
            <a class="btn btn-small btn-dark" href="plan.html?dest=${d.id}">Plan this trip</a>
            <a class="btn btn-small btn-ghost" href="explore.html?dest=${d.id}">Fits my budget?</a>
          </div>
        </div>
      </article>`;
    }).join("") : `<p class="empty">No destinations here yet — try another continent.</p>`;
    window.YN.observeReveals();
  }

  function toggleSaveDest(id, btn) {
    const d = DESTINATIONS.find((x) => x.id === id); if (!d) return;
    let saved = getSaved();
    const has = saved.includes(id);
    saved = has ? saved.filter((x) => x !== id) : saved.concat(id);
    setSaved(saved);
    if (btn) { btn.classList.toggle("saved", !has); btn.textContent = !has ? "♥" : "♡"; }
    toast(has ? `Removed ${d.city} from your saved places` : `Saved ${d.city} — find it when you plan`);
  }

  function initInspiration() {
    const grid = $("#inspGrid"); if (!grid) return;
    grid.addEventListener("click", (e) => {
      const btn = e.target.closest("[data-save-dest]");
      if (btn) toggleSaveDest(btn.dataset.saveDest, btn);
    });
    renderInspiration();
    const chips = $("#continentChips");
    if (chips) $$(".chip[data-continent]", chips).forEach((chip) => {
      chip.addEventListener("click", () => {
        continent = chip.dataset.continent;
        $$(".chip[data-continent]", chips).forEach((c) => c.classList.toggle("active", c === chip));
        renderInspiration();
      });
    });
  }

  /* ---------- Stories ---------- */
  function openArticle(id) {
    const a = ARTICLES.find((x) => x.id === id); if (!a) return;
    window.YN.openModal(`<button class="modal-x" data-close aria-label="Close">×</button>
      <img class="modal-img" src="${a.img}" alt="${esc(a.title)}"><div class="modal-body">
      <span class="kicker">${esc(a.tag)} · ${esc(a.read)}</span><h3>${esc(a.title)}</h3><p>${a.body}</p></div>`);
  }
  function renderArticles() {
    const grid = $("#articleGrid"); if (!grid) return;
    grid.innerHTML = ARTICLES.map((a, i) => `
      <article class="story ${i === 0 ? "story-lead" : ""} reveal" data-article="${a.id}" tabindex="0" role="button">
        <div class="story-img"><img src="${a.img}" alt="${esc(a.title)}" loading="lazy"></div>
        <span class="kicker">${esc(a.tag)} · ${esc(a.read)}</span><h3>${esc(a.title)}</h3><p>${esc(a.excerpt)}</p>
        <span class="linklike">Read the story →</span></article>`).join("");
    $$(".story", grid).forEach((el) => {
      const open = () => openArticle(el.dataset.article);
      el.addEventListener("click", open);
      el.addEventListener("keydown", (e) => { if (e.key === "Enter") open(); });
    });
    window.YN.observeReveals();
  }

  /* ---------- Newsletter (homepage footer) ---------- */
  function initNewsletter() {
    const form = $("#newsForm"); if (!form) return;
    form.addEventListener("submit", (e) => {
      e.preventDefault();
      const input = $("#newsEmail");
      const v = input ? input.value.trim() : "";
      if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(v)) { toast("Please enter a valid email to join the caravan."); return; }
      form.innerHTML = `<p class="news-ok">✓ You're in. First story lands in your inbox this Friday.</p>`;
      toast("Subscribed — welcome to the caravan.");
    });
  }

  /* ---------- Init ---------- */
  document.addEventListener("DOMContentLoaded", () => {
    initInspiration();
    renderArticles();
    initNewsletter();
  });
})();
