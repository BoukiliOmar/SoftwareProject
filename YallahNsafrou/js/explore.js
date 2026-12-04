/* Yallah Nsafro — explore.js: budget-first destination discovery (explore.html).
   Dependency-free vanilla JS. Shared contract: data.js, engine.js, window.YN.
   All prices are demo data. */
(function () {
  "use strict";

  var YN = window.YN || {};
  var $ = YN.$ || function (s, c) { return (c || document).querySelector(s); };
  var $$ = YN.$$ || function (s, c) { return Array.from((c || document).querySelectorAll(s)); };
  var esc = YN.esc || function (s) {
    return String(s == null ? "" : s).replace(/[&<>"']/g, function (ch) {
      return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[ch];
    });
  };
  var toast = YN.toast || function () {};
  var fmt = function (usd, cur) {
    if (YN.fmt) return YN.fmt(usd, cur || state.currency);
    return "$" + Math.round(usd || 0).toLocaleString("en-US");
  };

  var prefs = (YN.getPrefs ? YN.getPrefs() : null) || { currency: "USD", style: "standard", interests: [], home: null };

  var state = {
    from: null,
    budget: 1500,
    currency: prefs.currency || "USD",
    days: 7,
    travelers: 1,
    style: prefs.style || "standard",
    interests: new Set(prefs.interests || [])
  };
  var lastSearch = null;   // {fromId, budgetInput, budgetUSD, currency, days, travelers, style, flexPct}
  var lastResults = [];    // raw Engine.explore output
  var compareSet = [];     // destination ids, max 3, insertion order

  function findAirport(id) { return (window.AIRPORTS || []).find(function (a) { return a.id === id; }) || null; }
  function airportLabel(a) { return a.city + ", " + a.country + " (" + a.code + ")"; }
  function resolveAirportFromText(text) {
    var t = String(text || "").trim().toLowerCase();
    if (!t) return null;
    var all = window.AIRPORTS || [];
    return all.find(function (a) { return airportLabel(a).toLowerCase() === t; })
      || all.find(function (a) { return a.code.toLowerCase() === t; })
      || all.find(function (a) { return a.city.toLowerCase() === t; })
      || all.find(function (a) { return a.city.toLowerCase().indexOf(t) === 0; })
      || null;
  }

  /* Small local autocomplete helper (airports). */
  function makeAutocomplete(input, list, onSelect) {
    if (!input || !list) return { setSelected: function () {} };
    var selected = null;
    function render() {
      var q = input.value.trim().toLowerCase();
      var matches = (window.AIRPORTS || []).filter(function (a) {
        return !q || airportLabel(a).toLowerCase().indexOf(q) !== -1;
      }).slice(0, 8);
      if (!matches.length) { list.innerHTML = ""; list.hidden = true; return; }
      list.innerHTML = matches.map(function (a, i) {
        return '<button type="button" class="ac-item" data-ac="' + i + '">' + esc(airportLabel(a)) + "</button>";
      }).join("");
      list.hidden = false;
      $$(".ac-item", list).forEach(function (btn, i) {
        btn.addEventListener("click", function () {
          selected = matches[i];
          input.value = airportLabel(selected);
          list.innerHTML = ""; list.hidden = true;
          onSelect(selected);
        });
      });
    }
    input.addEventListener("input", function () { selected = null; onSelect(null); render(); });
    input.addEventListener("focus", render);
    input.addEventListener("blur", function () { setTimeout(function () { list.hidden = true; }, 150); });
    return { setSelected: function (a) { selected = a; if (a) input.value = airportLabel(a); } };
  }

  var fromAC = null;

  function setErr(msg) { var e = $("#eErr"); if (e) e.textContent = msg || ""; }

  /* ---------------- Search ---------------- */
  function runSearch() {
    var fromInput = $("#eFrom");
    if (!state.from && fromInput) {
      var a = resolveAirportFromText(fromInput.value);
      if (a) { state.from = a.id; if (fromAC) fromAC.setSelected(a); }
    }
    var budgetInput = $("#eBudget");
    if (budgetInput) state.budget = Number(budgetInput.value) || 0;
    var curSel = $("#eCurrency");
    if (curSel && curSel.value) state.currency = curSel.value;
    var styleSel = $("#eStyle");
    if (styleSel && styleSel.value) state.style = styleSel.value;
    var flexSel = $("#eFlex");
    var flexPct = flexSel ? parseFloat(flexSel.value) || 0 : 0;

    if (!state.from) { setErr("Pick your departure airport from the suggestions first."); return false; }
    if (!(state.budget > 0)) { setErr("Add a budget — even a rough one — so we can search within it."); return false; }
    setErr("");

    var cur = (window.CURRENCIES || {})[state.currency];
    var rate = cur && cur.rate ? cur.rate : 1;
    var budgetUSD = state.budget / rate;
    lastSearch = {
      fromId: state.from, budgetInput: state.budget, budgetUSD: budgetUSD,
      currency: state.currency, days: state.days, travelers: state.travelers,
      style: state.style, flexPct: flexPct
    };
    lastResults = Engine.explore({
      fromId: state.from, budgetUSD: budgetUSD, days: state.days,
      travelers: state.travelers, rooms: 1, style: state.style, flexPct: flexPct
    });
    renderResults();
    return true;
  }

  function applyFilters(list) {
    var fCont = $("#fContinent"), fMax = $("#fMaxFlight"), fCli = $("#fClimate"), fInt = $("#fInterest");
    var continent = fCont ? fCont.value : "";
    var maxFlight = fMax ? parseFloat(fMax.value) : NaN;
    var climate = fCli ? fCli.value : "";
    var interest = fInt ? fInt.value : "";
    return list.filter(function (r) {
      var d = r.dest;
      if (continent && d.continent !== continent) return false;
      if (climate && d.climate !== climate) return false;
      if (interest && (d.interests || []).indexOf(interest) === -1) return false;
      if (!isNaN(maxFlight) && maxFlight > 0 && lastSearch) {
        if (Engine.flightHours(lastSearch.fromId, d) > maxFlight) return false;
      }
      return true;
    });
  }

  function fitClass(r) {
    if (r.remainingUSD < 0 || r.usedPct > 100) return "fit-tight";
    if (r.usedPct <= 85) return "fit-good";
    return "fit-mid";
  }

  function renderResults() {
    var section = $("#eResults");
    if (section) section.hidden = false;
    var fromA = lastSearch ? findAirport(lastSearch.fromId) : null;
    var headline = $("#eHeadline");
    if (headline && lastSearch) {
      headline.textContent = lastResults.length + (lastResults.length === 1 ? " world" : " worlds") +
        " within " + fmt(lastSearch.budgetUSD, lastSearch.currency) +
        " — from " + (fromA ? fromA.city : "your airport");
    }
    var filtered = applyFilters(lastResults);
    var grid = $("#eGrid");
    var empty = $("#eEmpty");
    if (empty) empty.hidden = filtered.length > 0;
    if (!grid) return;
    grid.innerHTML = filtered.map(function (r) {
      var d = r.dest, est = r.est;
      var daily = est.foodTotalUSD + est.actTotalUSD + est.transTotalUSD;
      var hours = lastSearch ? Engine.flightHours(lastSearch.fromId, d) : d.flightHours;
      var inCompare = compareSet.indexOf(d.id) !== -1;
      return '<article class="x-card">' +
        '<div class="x-img"><img src="' + esc(d.img) + '" alt="' + esc(d.city) + '" loading="lazy">' +
        '<span class="x-continent">' + esc(d.continent) + "</span>" +
        '<span class="fit-badge ' + fitClass(r) + '">' + esc(r.fit || "") + "</span></div>" +
        '<div class="x-body"><h3>' + esc(d.city) + ", " + esc(d.country) + "</h3>" +
        "<p>" + esc(d.blurb || "") + "</p>" +
        '<div class="x-lines">' +
        "<span>Flights <strong>" + fmt(est.flightTotalUSD, lastSearch.currency) + "</strong></span>" +
        "<span>Stay <strong>" + fmt(est.hotelTotalUSD, lastSearch.currency) + "</strong></span>" +
        "<span>Daily costs <strong>" + fmt(daily, lastSearch.currency) + "</strong> · " +
        fmt(daily / Math.max(1, est.days), lastSearch.currency) + " / day</span></div>" +
        '<div class="used-bar"><span style="width:' + Math.min(100, Math.max(0, r.usedPct)) + '%"></span></div>' +
        '<div class="x-total"><strong>' + fmt(r.totalUSD, lastSearch.currency) + "</strong>" +
        '<span class="x-remaining' + (r.remainingUSD < 0 ? " over" : " ok") + '">' +
        (r.remainingUSD < 0 ? fmt(-r.remainingUSD, lastSearch.currency) + " over budget"
          : fmt(r.remainingUSD, lastSearch.currency) + " left") + "</span></div>" +
        '<p class="x-meta">' + est.days + " days · " + hours + "h flight · ★ " + (d.rating || "") +
        ' · <span class="demo-tag">Demo</span></p>' +
        '<div class="x-actions">' +
        '<button type="button" class="cmp-btn' + (inCompare ? " active" : "") + '" data-id="' + esc(d.id) + '">' +
        (inCompare ? "✓ In compare" : "＋ Compare") + "</button>" +
        '<button type="button" class="journey-btn" data-id="' + esc(d.id) + '">MAKE THIS MY NEXT JOURNEY</button>' +
        "</div></div></article>";
    }).join("");

    $$(".journey-btn", grid).forEach(function (btn) {
      btn.addEventListener("click", function () { makeJourney(btn.dataset.id); });
    });
    $$(".cmp-btn", grid).forEach(function (btn) {
      btn.addEventListener("click", function () { toggleCompare(btn.dataset.id); });
    });
    if (section) section.scrollIntoView({ behavior: "smooth", block: "start" });
  }

  function makeJourney(destId) {
    if (!lastSearch) return;
    var handoff = {
      dest: destId,
      from: lastSearch.fromId,
      budget: lastSearch.budgetInput,
      currency: lastSearch.currency,
      days: lastSearch.days,
      travelers: lastSearch.travelers,
      style: lastSearch.style,
      autogen: 1
    };
    try { localStorage.setItem("yn_handoff", JSON.stringify(handoff)); } catch (e) { /* storage unavailable */ }
    window.location.href = "plan.html";
  }

  /* ---------------- Compare ---------------- */
  function toggleCompare(id) {
    var i = compareSet.indexOf(id);
    if (i !== -1) compareSet.splice(i, 1);
    else {
      if (compareSet.length >= 3) { toast("You can compare up to 3 destinations."); return; }
      compareSet.push(id);
    }
    updateCompareTray();
    if (lastSearch) renderResultsKeepScroll();
  }
  function renderResultsKeepScroll() {
    var y = window.scrollY;
    renderResults();
    window.scrollTo(0, y);
  }
  function updateCompareTray() {
    var tray = $("#compareTray");
    if (tray) tray.hidden = compareSet.length === 0;
    var count = $("#compareCount");
    if (count) count.textContent = compareSet.length + " selected";
    var btn = $("#compareBtn");
    if (btn) btn.disabled = compareSet.length < 2;
    if (compareSet.length < 2) { var w = $("#compareWrap"); if (w) w.hidden = true; }
  }
  function renderCompare() {
    var wrap = $("#compareWrap");
    if (!wrap || compareSet.length < 2 || !lastSearch) return;
    var rows = lastResults.filter(function (r) { return compareSet.indexOf(r.dest.id) !== -1; });
    // keep the user's selection order
    rows.sort(function (a, b) { return compareSet.indexOf(a.dest.id) - compareSet.indexOf(b.dest.id); });
    if (rows.length < 2) return;
    var best = rows.slice().sort(function (a, b) { return a.totalUSD - b.totalUSD; })[0];
    var cur = lastSearch.currency;
    function row(label, fn) {
      return "<tr><th>" + esc(label) + "</th>" + rows.map(function (r) { return "<td>" + fn(r) + "</td>"; }).join("") + "</tr>";
    }
    wrap.innerHTML = '<div class="compare-head"><h3>Side by side</h3>' +
      '<button type="button" class="btn btn-small btn-ghost" id="compareClose">Close</button></div>' +
      '<table class="compare-table"><thead><tr><th></th>' + rows.map(function (r) {
        return '<th class="' + (r === best ? "best" : "") + '">' + esc(r.dest.city) +
          (r === best ? ' <span class="best-tag">Best value</span>' : "") + "</th>";
      }).join("") + "</tr></thead><tbody>" +
      row("Photo", function (r) { return '<img src="' + esc(r.dest.img) + '" alt="' + esc(r.dest.city) + '" loading="lazy">'; }) +
      row("Total", function (r) { return "<strong>" + fmt(r.totalUSD, cur) + "</strong>"; }) +
      row("Flights", function (r) { return fmt(r.est.flightTotalUSD, cur); }) +
      row("Stay", function (r) { return fmt(r.est.hotelTotalUSD, cur); }) +
      row("Daily costs", function (r) { return fmt(r.est.foodTotalUSD + r.est.actTotalUSD + r.est.transTotalUSD, cur); }) +
      row("Remaining", function (r) {
        return '<span class="' + (r.remainingUSD < 0 ? "over" : "ok") + '">' + fmt(r.remainingUSD, cur) + "</span>";
      }) +
      row("Rating", function (r) { return "★ " + (r.dest.rating || ""); }) +
      row("Flight time", function (r) { return Engine.flightHours(lastSearch.fromId, r.dest) + "h"; }) +
      "</tbody></table>";
    wrap.hidden = false;
    var close = $("#compareClose", wrap);
    if (close) close.addEventListener("click", function () { wrap.hidden = true; });
    wrap.scrollIntoView({ behavior: "smooth", block: "start" });
  }

  /* ---------------- Init ---------------- */
  function init() {
    // Live-mode awareness: ranking here stays estimate-based, but if the
    // Java backend is live, say so — Plan fetches real fares per trip.
    if (window.YNLive) {
      YNLive.checkHealth().then(function (live) {
        if (!live) return;
        var badges = document.querySelectorAll(".demo-badge");
        badges.forEach(function (b) {
          b.textContent = "● Live mode on (Duffel · LiteAPI) — estimates below rank destinations; open one in Plan My Trip for live fares.";
          b.classList.add("live-tag");
        });
      }).catch(function () {});
    }
    // Currency options
    var curSel = $("#eCurrency");
    if (curSel) {
      if (!curSel.options.length) {
        curSel.innerHTML = Object.keys(window.CURRENCIES || { USD: 1 }).map(function (k) {
          return '<option value="' + k + '">' + k + "</option>";
        }).join("");
      }
      curSel.value = state.currency;
    }
    var budgetInput = $("#eBudget");
    if (budgetInput && !budgetInput.value) budgetInput.value = state.budget;
    var styleSel = $("#eStyle");
    if (styleSel) styleSel.value = state.style;

    fromAC = makeAutocomplete($("#eFrom"), $("#eFromList"), function (a) { state.from = a ? a.id : null; });
    if (prefs.home) {
      var home = findAirport(prefs.home);
      if (home) { state.from = home.id; fromAC.setSelected(home); }
    }

    // Steppers: targets days / travelers
    var limits = { days: [1, 30, "eDaysVal"], travelers: [1, 9, "eTravelersVal"], eDays: [1, 30, "eDaysVal"], eTravelers: [1, 9, "eTravelersVal"] };
    $$("[data-step-btn]").forEach(function (btn) {
      btn.addEventListener("click", function () {
        var target = String(btn.dataset.target || "").replace(/Val$/, "");
        var conf = limits[target];
        if (!conf) return;
        var key = target.indexOf("ravel") !== -1 ? "travelers" : "days";
        state[key] = Math.min(conf[1], Math.max(conf[0], (state[key] || 0) + (Number(btn.dataset.delta) || 0)));
        var span = document.getElementById(conf[2]);
        if (span) span.textContent = state[key];
      });
    });

    // Interest chips (form)
    var chipWrap = $("#eInterests");
    if (chipWrap) {
      chipWrap.innerHTML = (window.INTERESTS || []).map(function (i) {
        return '<button type="button" class="chip interest-chip' + (state.interests.has(i.id) ? " active" : "") +
          '" data-id="' + esc(i.id) + '">' + esc(i.label) + "</button>";
      }).join("");
      $$(".interest-chip", chipWrap).forEach(function (chip) {
        chip.addEventListener("click", function () {
          var id = chip.dataset.id;
          if (state.interests.has(id)) state.interests.delete(id); else state.interests.add(id);
          chip.classList.toggle("active", state.interests.has(id));
        });
      });
    }

    // Filter selects: populate continent / climate / interest if empty
    var fCont = $("#fContinent");
    if (fCont && fCont.options.length <= 1) {
      var continents = [];
      (window.DESTINATIONS || []).forEach(function (d) { if (continents.indexOf(d.continent) === -1) continents.push(d.continent); });
      continents.forEach(function (c) {
        var o = document.createElement("option"); o.value = c; o.textContent = c; fCont.appendChild(o);
      });
    }
    var fCli = $("#fClimate");
    if (fCli && fCli.options.length <= 1) {
      var climates = [];
      (window.DESTINATIONS || []).forEach(function (d) { if (d.climate && climates.indexOf(d.climate) === -1) climates.push(d.climate); });
      climates.forEach(function (c) {
        var o = document.createElement("option"); o.value = c; o.textContent = c; fCli.appendChild(o);
      });
    }
    var fInt = $("#fInterest");
    if (fInt && fInt.options.length <= 1) {
      (window.INTERESTS || []).forEach(function (i) {
        var o = document.createElement("option"); o.value = i.id; o.textContent = i.label; fInt.appendChild(o);
      });
    }
    var fStyle = $("#fStyle");
    if (fStyle && lastSearch === null && styleSel) fStyle.value = styleSel.value;

    // Filter events
    [fCont, $("#fMaxFlight"), fCli, fInt].forEach(function (el) {
      if (el) el.addEventListener("change", function () { if (lastSearch) renderResults(); });
    });
    if (fStyle) fStyle.addEventListener("change", function () {
      if (!lastSearch) return;
      state.style = fStyle.value;
      if (styleSel) styleSel.value = fStyle.value;
      runSearch(); // style changes pricing — re-run the engine search
    });

    // Submit
    var form = $("#exploreForm");
    if (form) form.addEventListener("submit", function (e) { e.preventDefault(); runSearch(); });
    var go = $("#eGo");
    if (go && (!form || !form.contains(go))) go.addEventListener("click", function () { runSearch(); });

    // Empty-state helpers
    var raise = $("#eRaise");
    if (raise) raise.addEventListener("click", function () {
      state.budget = Math.round((Number(state.budget) || 1500) * 1.2);
      if (budgetInput) budgetInput.value = state.budget;
      runSearch();
    });
    var widen = $("#eWiden");
    if (widen) widen.addEventListener("click", function () {
      var flexSel = $("#eFlex");
      if (flexSel) flexSel.value = "0.25";
      runSearch();
    });

    // Compare tray
    var cmpBtn = $("#compareBtn");
    if (cmpBtn) cmpBtn.addEventListener("click", renderCompare);
    var cmpClear = $("#compareClear");
    if (cmpClear) cmpClear.addEventListener("click", function () {
      compareSet = [];
      updateCompareTray();
      if (lastSearch) renderResultsKeepScroll();
    });
    updateCompareTray();

    // Prefill from URL params
    var params = {};
    new URLSearchParams(window.location.search).forEach(function (v, k) { params[k] = v; });
    var autoSubmit = false;
    if (params.budget) { state.budget = Number(params.budget) || state.budget; if (budgetInput) budgetInput.value = state.budget; }
    if (params.currency && (window.CURRENCIES || {})[params.currency]) {
      state.currency = params.currency; if (curSel) curSel.value = state.currency;
    }
    if (params.from) {
      var a = findAirport(params.from) || resolveAirportFromText(params.from);
      if (a) { state.from = a.id; fromAC.setSelected(a); }
    }
    if (params.days) {
      state.days = Math.min(30, Math.max(1, Number(params.days) || state.days));
      var dv = $("#eDaysVal"); if (dv) dv.textContent = state.days;
    }
    if (params.travelers) {
      state.travelers = Math.min(9, Math.max(1, Number(params.travelers) || state.travelers));
      var tv = $("#eTravelersVal"); if (tv) tv.textContent = state.travelers;
    }
    if (params.style) { state.style = params.style; if (styleSel) styleSel.value = state.style; if (fStyle) fStyle.value = state.style; }
    if (params.dest) autoSubmit = true; // "Fits my budget?" from a destination card
    if (autoSubmit) runSearch();
  }

  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", init);
  else init();
})();
