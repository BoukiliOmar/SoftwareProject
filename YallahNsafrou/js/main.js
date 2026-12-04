/* Yallah Nsafro — shared chrome: helpers, prefs, preloader, toast, modal, auth, nav, reveal.
   Exposes window.YN synchronously at load; page scripts (loaded after this file) use it. */
(function () {
  "use strict";

  /* ---------- Helpers ---------- */
  const $ = (s, c) => (c || document).querySelector(s);
  const $$ = (s, c) => Array.from((c || document).querySelectorAll(s));
  const esc = (s) => String(s == null ? "" : s)
    .replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;").replace(/'/g, "&#39;");

  /* ---------- Prefs & user ---------- */
  const PREFS_KEY = "yn_prefs", USER_KEY = "yn_user";
  const PREFS_DEFAULTS = { currency: "USD", style: "standard", interests: [], home: "casablanca" };
  let prefs = Object.assign({}, PREFS_DEFAULTS);
  try { prefs = Object.assign({}, PREFS_DEFAULTS, JSON.parse(localStorage.getItem(PREFS_KEY) || "{}")); }
  catch (e) { /* corrupted storage — keep defaults */ }

  function getPrefs() { return prefs; }
  function savePrefs(p) {
    prefs = Object.assign({}, prefs, p || {});
    try { localStorage.setItem(PREFS_KEY, JSON.stringify(prefs)); } catch (e) { /* storage unavailable */ }
    return prefs;
  }
  /* The signed-in account comes from the Java backend (/api/auth/me). The session lives in an
     HttpOnly cookie that JavaScript cannot read — nothing about the login is kept in localStorage. */
  let currentUser = null;
  try { localStorage.removeItem(USER_KEY); } catch (e) { /* old demo login — no longer used */ }
  function getUser() { return currentUser; }
  function can(permission) { return !!(currentUser && (currentUser.permissions || []).indexOf(permission) >= 0); }

  /** JSON call to our own backend. Resolves { ok, status, data }; never throws. */
  async function api(method, url, body) {
    try {
      const opts = { method, credentials: "same-origin", headers: { Accept: "application/json" } };
      if (body !== undefined) { opts.headers["Content-Type"] = "application/json"; opts.body = JSON.stringify(body); }
      const r = await fetch(url, opts);
      let data = null;
      try { data = await r.json(); } catch (e) { /* empty or non-JSON body */ }
      return { ok: r.ok, status: r.status, data };
    } catch (e) {
      return { ok: false, status: 0, data: null };
    }
  }
  let userReady = null;
  function refreshUser() {
    userReady = api("GET", "/api/auth/me").then((r) => {
      currentUser = r.ok && r.data ? r.data.user : null;
      renderUser();
      document.dispatchEvent(new CustomEvent("yn:user", { detail: currentUser }));
      return currentUser;
    });
    return userReady;
  }
  function whenUserReady() { return userReady || refreshUser(); }

  /* ---------- Currency formatting ---------- */
  function fmtUSD(usd) { return "$" + Math.round(usd).toLocaleString("en-US"); }
  function fmt(usd, cur) {
    const code = cur || (prefs && prefs.currency) || "USD";
    const c = (typeof CURRENCIES !== "undefined" && CURRENCIES[code]) || { rate: 1, symbol: "$" };
    const num = Math.round(usd * c.rate).toLocaleString("en-US");
    return c.suffix ? num + " " + String(c.symbol).trim() : c.symbol + num;
  }

  /* ---------- Preloader ---------- */
  window.addEventListener("load", () => setTimeout(() => document.body.classList.add("loaded"), 350));
  setTimeout(() => document.body.classList.add("loaded"), 2500); // safety

  /* ---------- Toast ---------- */
  function toast(msg) {
    const t = $("#toast"); if (!t) return;
    t.textContent = msg; t.classList.add("show");
    clearTimeout(t._h); t._h = setTimeout(() => t.classList.remove("show"), 2800);
  }

  /* ---------- Modal ---------- */
  function openModal(html) {
    const modal = $("#modal"), modalCard = $("#modalCard");
    if (!modal || !modalCard) return;
    modalCard.innerHTML = html; modal.classList.add("open"); document.body.style.overflow = "hidden";
  }
  function closeModal() {
    const modal = $("#modal"); if (!modal) return;
    modal.classList.remove("open"); document.body.style.overflow = "";
  }

  /* ---------- Reveal on scroll ---------- */
  let revealIO = null;
  function observeReveals() {
    const els = $$(".reveal").filter((el) => !el.dataset.revealObserved);
    if (!els.length) return;
    if (!("IntersectionObserver" in window)) { els.forEach((el) => el.classList.add("in")); return; }
    if (!revealIO) {
      revealIO = new IntersectionObserver((es) => es.forEach((en) => {
        if (en.isIntersecting) { en.target.classList.add("in"); revealIO.unobserve(en.target); }
      }), { threshold: 0.12 });
    }
    els.forEach((el) => { el.dataset.revealObserved = "1"; revealIO.observe(el); });
  }

  /* ---------- Auth (Java backend: /api/auth/*) ---------- */
  const MIN_PASSWORD = 12;
  const ROLE_LABEL = { TRAVELER: "Traveler", SUPPORT: "Support", ADMIN: "Administrator" };

  function openAuth(mode, reason) {
    openModal(`<button class="modal-x" data-close aria-label="Close">×</button>
      <div class="modal-body auth">
        <span class="kicker">Yallah Nsafro</span><h3>${mode === "signup" ? "Create your account" : "Welcome back"}</h3>
        ${reason ? `<p class="auth-reason">${esc(reason)}</p>` : ""}
        <div class="auth-tabs">
          <button class="${mode === "login" ? "active" : ""}" data-auth="login" type="button">Login</button>
          <button class="${mode === "signup" ? "active" : ""}" data-auth="signup" type="button">Sign Up</button></div>
        <form id="authForm" novalidate>
          ${mode === "signup" ? `<label>Full name<input id="authName" type="text" autocomplete="name" maxlength="100" placeholder="e.g. Salma Benali" required></label>` : ""}
          <label>Email<input id="authEmail" type="email" autocomplete="email" maxlength="254" placeholder="you@example.com" required></label>
          <label>Password<input id="authPass" type="password" maxlength="128" autocomplete="${mode === "signup" ? "new-password" : "current-password"}" placeholder="${mode === "signup" ? "At least " + MIN_PASSWORD + " characters" : "Your password"}" required></label>
          <p class="form-err" id="authErr" role="alert"></p>
          <button class="btn btn-terra btn-wide" type="submit">${mode === "signup" ? "Sign up" : "Log in"}</button>
        </form>
        <p class="auth-note">${mode === "signup" ? "Tip: a short sentence makes a strong, memorable password. " : ""}Your password is never stored — only a salted hash.</p>
      </div>`);
    const modalCard = $("#modalCard"); if (!modalCard) return;
    $$("[data-auth]", modalCard).forEach((b) => b.addEventListener("click", () => openAuth(b.dataset.auth, reason)));
    const form = $("#authForm", modalCard); if (!form) return;
    const firstInput = $("input", form); if (firstInput) firstInput.focus();
    form.addEventListener("submit", async (e) => {
      e.preventDefault();
      const email = $("#authEmail").value.trim(), pass = $("#authPass").value;
      const name = mode === "signup" ? $("#authName").value.trim() : "";
      const err = $("#authErr"), btn = $("button[type=submit]", form);
      err.textContent = "";
      if (mode === "signup" && name.length < 2) { err.textContent = "Please enter your name."; return; }
      if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) { err.textContent = "Please enter a valid email address."; return; }
      if (mode === "signup" && pass.length < MIN_PASSWORD) { err.textContent = `Password must be at least ${MIN_PASSWORD} characters.`; return; }
      if (!pass) { err.textContent = "Please enter your password."; return; }
      btn.disabled = true; btn.textContent = mode === "signup" ? "Creating account…" : "Signing in…";
      const r = mode === "signup"
        ? await api("POST", "/api/auth/register", { name, email, password: pass })
        : await api("POST", "/api/auth/login", { email, password: pass });
      if (!r.ok || !r.data || !r.data.user) {
        btn.disabled = false; btn.textContent = mode === "signup" ? "Sign up" : "Log in";
        err.textContent = r.status === 0
          ? "Can't reach the server. Accounts need the Java backend running (cd backend && mvn exec:java)."
          : (r.data && r.data.error) || "Something went wrong. Please try again.";
        return;
      }
      currentUser = r.data.user;
      renderUser();
      document.dispatchEvent(new CustomEvent("yn:user", { detail: currentUser }));
      const first = currentUser.name.split(" ")[0];
      openModal(`<button class="modal-x" data-close aria-label="Close">×</button><div class="modal-body auth center">
        <div class="success-ring">✓</div><h3>${mode === "signup" ? "Account created" : "Welcome back"}, ${esc(first)}!</h3>
        <p>You're signed in as ${esc(currentUser.email)}. Live flight and hotel prices are now unlocked.</p>
        <button class="btn btn-dark" data-close type="button">Start exploring</button></div>`);
      toast(`Signed in as ${first}`);
    });
  }

  function openAccount() {
    const u = currentUser; if (!u) { openAuth("login"); return; }
    openModal(`<button class="modal-x" data-close aria-label="Close">×</button>
      <div class="modal-body auth">
        <span class="kicker">Your account</span><h3>${esc(u.name)}</h3>
        <p class="account-meta">${esc(u.email)} · <span class="role-chip role-${esc(u.role.toLowerCase())}">${esc(ROLE_LABEL[u.role] || u.role)}</span></p>
        ${can("USERS_READ") ? `<a class="btn btn-ghost btn-wide" href="admin.html">Open user administration</a>` : ""}
        <form id="pwForm" class="pw-form" novalidate>
          <h4>Change password</h4>
          <label>Current password<input id="pwCur" type="password" autocomplete="current-password" maxlength="128" required></label>
          <label>New password<input id="pwNew" type="password" autocomplete="new-password" maxlength="128" placeholder="At least ${MIN_PASSWORD} characters" required></label>
          <p class="form-err" id="pwErr" role="alert"></p>
          <button class="btn btn-dark btn-wide" type="submit">Update password</button>
          <p class="auth-note">Changing your password signs you out on every other device.</p>
        </form>
        <button id="logoutBtn" class="btn btn-terra btn-wide" type="button">Log out</button>
      </div>`);
    const card = $("#modalCard"); if (!card) return;
    $("#logoutBtn", card).addEventListener("click", async () => {
      await api("POST", "/api/auth/logout", {});
      currentUser = null; renderUser(); closeModal();
      document.dispatchEvent(new CustomEvent("yn:user", { detail: null }));
      toast("Logged out. Safe travels!");
      if (/admin\.html$/.test(location.pathname)) location.href = "index.html";
    });
    $("#pwForm", card).addEventListener("submit", async (e) => {
      e.preventDefault();
      const cur = $("#pwCur").value, next = $("#pwNew").value, err = $("#pwErr");
      err.textContent = "";
      if (next.length < MIN_PASSWORD) { err.textContent = `New password must be at least ${MIN_PASSWORD} characters.`; return; }
      const r = await api("POST", "/api/auth/password", { currentPassword: cur, newPassword: next });
      if (!r.ok) { err.textContent = (r.data && r.data.error) || "Could not change the password."; return; }
      currentUser = r.data.user; closeModal(); toast("Password updated.");
    });
  }

  function renderUser() {
    const btn = $("#authBtn"); if (!btn) return;
    const user = getUser();
    if (user) { btn.textContent = `👤 ${user.name.split(" ")[0]}`; btn.title = "Your account"; }
    else { btn.textContent = "Sign In"; btn.title = ""; }
  }

  /* ---------- Public namespace (defined synchronously, before DOMContentLoaded) ---------- */
  window.YN = { $, $$, toast, openModal, closeModal, fmt, getPrefs, savePrefs, getUser, can, api,
    whenUserReady, openAuth, esc, observeReveals };

  /* ---------- Chrome wiring ---------- */
  document.addEventListener("DOMContentLoaded", () => {
    /* Modal: backdrop / [data-close] click + Escape */
    const modal = $("#modal");
    if (modal) modal.addEventListener("click", (e) => { if (e.target === modal || e.target.closest("[data-close]")) closeModal(); });
    document.addEventListener("keydown", (e) => { if (e.key === "Escape") closeModal(); });

    /* Auth button */
    const authBtn = $("#authBtn");
    if (authBtn) {
      renderUser();
      authBtn.addEventListener("click", () => { if (getUser()) openAccount(); else openAuth("login"); });
    }
    whenUserReady();

    /* Mobile nav */
    const burger = $("#burger"), nav = $("#navLinks");
    if (burger && nav) {
      burger.addEventListener("click", () => { nav.classList.toggle("open"); burger.classList.toggle("x"); });
      $$("a", nav).forEach((a) => a.addEventListener("click", () => { nav.classList.remove("open"); burger.classList.remove("x"); }));
    }

    /* Active page link */
    if (nav) {
      const here = (location.pathname.split("/").pop() || "index.html").toLowerCase();
      $$("a", nav).forEach((a) => {
        const target = (a.getAttribute("href") || "").split(/[?#]/)[0].split("/").pop().toLowerCase();
        if (target && target === here) a.classList.add("active");
      });
    }

    /* Header shadow on scroll */
    const header = $("#siteNav");
    if (header) window.addEventListener("scroll", () => header.classList.toggle("scrolled", window.scrollY > 40), { passive: true });

    /* Reveal for static content; page scripts re-call YN.observeReveals() after dynamic renders */
    observeReveals();
  });
})();
