/* Yallah Nsafro — journeys.js: My Journeys, saved destinations, preferences (journeys.html).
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
  var openModal = YN.openModal || function () {};
  var fmt = function (usd, cur) {
    if (YN.fmt) return YN.fmt(usd, cur || "USD");
    return "$" + Math.round(usd || 0).toLocaleString("en-US");
  };
  var FALLBACK_IMG = (window.IMG ? IMG("1488646953014-85cb44e25828", 1200)
    : "https://images.unsplash.com/photo-1488646953014-85cb44e25828?q=80&w=1200&auto=format&fit=crop");

  var journeys = [];
  var compareIds = []; // max 2 journey ids
  var prefInterests = new Set();
  var prefHomeId = null;

  function loadJourneys() {
    try {
      var parsed = JSON.parse(localStorage.getItem("yn_journeys") || "[]");
      journeys = Array.isArray(parsed) ? parsed : [];
    } catch (e) { journeys = []; }
    return journeys;
  }
  function storeJourneys() { localStorage.setItem("yn_journeys", JSON.stringify(journeys)); }
  function findDest(id) { return (window.DESTINATIONS || []).find(function (d) { return d.id === id; }) || null; }
  function destCity(d, fallback) { return d ? (d.city || d.name || fallback || "") : (fallback || ""); }
  function prettyDate(s) {
    if (!s) return "";
    var p = String(s).split("-");
    var d = new Date(+p[0], (+p[1] || 1) - 1, +p[2] || 1);
    return d.toLocaleDateString("en-GB", { day: "numeric", month: "short", year: "numeric" });
  }
  function planURL(j) {
    var q = new URLSearchParams({
      dest: j.destId || "", from: j.fromId || "",
      budget: j.budget != null ? String(j.budget) : "",
      currency: j.currency || "USD", autogen: "1"
    });
    return "plan.html?" + q.toString();
  }

  /* ---------------- Journey cards ---------------- */
  function renderJourneys() {
    loadJourneys();
    var list = $("#jList"), empty = $("#jEmpty");
    compareIds = compareIds.filter(function (id) { return journeys.some(function (j) { return j.id === id; }); });
    if (!journeys.length) {
      if (list) list.innerHTML = "";
      if (list) list.hidden = true;
      if (empty) empty.hidden = false;
      updateCompareBar();
      return;
    }
    if (empty) empty.hidden = true;
    if (!list) return;
    list.hidden = false;
    list.innerHTML = journeys.map(function (j) {
      var dest = findDest(j.destId);
      var img = dest ? dest.img : FALLBACK_IMG;
      var total = j.totalsUSD ? j.totalsUSD.total : 0;
      var remaining = j.remainingUSD != null ? j.remainingUSD : ((j.budgetUSD || 0) - total);
      var checked = compareIds.indexOf(j.id) !== -1;
      return '<article class="journey-card">' +
        '<div class="j-img"><img src="' + esc(img) + '" alt="' + esc(j.city || destCity(dest)) + '" loading="lazy"></div>' +
        '<div class="j-body"><h3>' + esc(j.city || destCity(dest)) + ", " + esc(j.country || (dest ? dest.country : "")) + "</h3>" +
        '<p class="j-meta">' + esc(prettyDate(j.outDate)) + " → " + esc(prettyDate(j.backDate)) + " · " +
        esc(j.days || "") + " days · " + esc(j.travelers || 1) + " traveler" + (j.travelers > 1 ? "s" : "") +
        " · " + esc(j.style || "standard") + ' · <span class="demo-tag">Demo</span></p>' +
        '<p class="j-total">Total <strong>' + fmt(total, j.currency) + "</strong> · " +
        '<span class="' + (remaining < 0 ? "over" : "ok") + '">' +
        (remaining < 0 ? fmt(-remaining, j.currency) + " over budget" : fmt(remaining, j.currency) + " remaining") + "</span></p>" +
        '<div class="j-actions">' +
        '<button type="button" class="btn btn-small btn-dark" data-view="' + esc(j.id) + '">View</button>' +
        '<a class="btn btn-small btn-ghost" href="' + esc(planURL(j)) + '">Re-plan</a>' +
        '<button type="button" class="btn btn-small btn-ghost" data-del="' + esc(j.id) + '">Delete</button>' +
        '<label class="j-cmp-wrap"><input type="checkbox" class="j-cmp" data-id="' + esc(j.id) + '"' +
        (checked ? " checked" : "") + "> Compare</label>" +
        "</div></div></article>";
    }).join("");

    $$("[data-view]", list).forEach(function (b) { b.addEventListener("click", function () { viewJourney(b.dataset.view); }); });
    $$("[data-del]", list).forEach(function (b) { b.addEventListener("click", function () { deleteJourney(b.dataset.del); }); });
    $$(".j-cmp", list).forEach(function (cb) {
      cb.addEventListener("change", function () {
        if (cb.checked) {
          if (compareIds.length >= 2) {
            cb.checked = false;
            toast("You can compare 2 journeys at a time.");
            return;
          }
          compareIds.push(cb.dataset.id);
        } else {
          compareIds = compareIds.filter(function (id) { return id !== cb.dataset.id; });
        }
        updateCompareBar();
      });
    });
    updateCompareBar();
  }

  function viewJourney(id) {
    var j = journeys.find(function (x) { return x.id === id; });
    if (!j) return;
    var t = j.totalsUSD || {};
    var rows = [
      ["Flights", t.flights], ["Accommodation", t.hotel], ["Food", t.food],
      ["Activities", t.activities], ["Transportation", t.transport], ["Other", t.other]
    ];
    var remaining = j.remainingUSD != null ? j.remainingUSD : ((j.budgetUSD || 0) - (t.total || 0));
    var itin = Array.isArray(j.itinerary) ? j.itinerary : [];
    openModal(
      '<button class="modal-x" data-close aria-label="Close">×</button>' +
      '<div class="modal-body">' +
      '<span class="kicker">' + esc(j.city || "") + ", " + esc(j.country || "") + ' · <span class="demo-tag">Demo</span></span>' +
      "<h3>Your journey to " + esc(j.city || "") + "</h3>" +
      "<p>" + esc(prettyDate(j.outDate)) + " → " + esc(prettyDate(j.backDate)) + " · " + esc(j.days || "") +
      " days · " + esc(j.travelers || 1) + " traveler" + (j.travelers > 1 ? "s" : "") + " · " + esc(j.style || "standard") +
      " style" + (j.hotelName ? " · Staying at " + esc(j.hotelName) : "") + "</p>" +
      "<h4>Cost breakdown</h4>" +
      rows.map(function (r) {
        return '<div class="break-row"><span>' + esc(r[0]) + "</span><strong>" + fmt(r[1] || 0, j.currency) + "</strong></div>";
      }).join("") +
      '<div class="break-row total-row"><span>Total</span><strong>' + fmt(t.total || 0, j.currency) + "</strong></div>" +
      '<p class="' + (remaining < 0 ? "over" : "ok") + '">' +
      (remaining < 0 ? fmt(-remaining, j.currency) + " over budget" : fmt(remaining, j.currency) + " remaining of your budget") + "</p>" +
      (itin.length ? "<h4>Itinerary</h4>" + itin.map(function (day) {
        return '<div class="itin-day"><strong>Day ' + esc(day.day) + " — " + esc(day.theme || "") + "</strong><ul>" +
          (day.items || []).map(function (it) {
            return "<li>" + esc(it.slot ? it.slot + " · " : "") + esc(it.name) +
              (it.costUSD ? " — " + fmt(it.costUSD, j.currency) + " / person" : "") + "</li>";
          }).join("") + "</ul></div>";
      }).join("") : "") +
      '<p class="demo-note">Demo data — all prices are illustrative estimates, not real bookings.</p>' +
      "</div>"
    );
  }

  function deleteJourney(id) {
    var j = journeys.find(function (x) { return x.id === id; });
    if (!j) return;
    if (!window.confirm("Delete your saved journey to " + (j.city || "this destination") + "?")) return;
    journeys = journeys.filter(function (x) { return x.id !== id; });
    storeJourneys();
    renderJourneys();
    toast("Journey deleted.");
  }

  /* ---------------- Journey compare ---------------- */
  function updateCompareBar() {
    var bar = $("#jCompareBar");
    if (bar) bar.hidden = compareIds.length === 0;
    var btn = $("#jCompareBtn");
    if (btn) btn.disabled = compareIds.length !== 2;
    if (compareIds.length !== 2) { var w = $("#jCompareWrap"); if (w) w.hidden = true; }
  }
  function renderCompare() {
    var wrap = $("#jCompareWrap");
    if (!wrap || compareIds.length !== 2) return;
    var pair = compareIds.map(function (id) { return journeys.find(function (j) { return j.id === id; }); }).filter(Boolean);
    if (pair.length !== 2) return;
    var best = pair[0].totalsUSD.total <= pair[1].totalsUSD.total ? pair[0] : pair[1];
    var cats = [
      ["Flights", "flights"], ["Accommodation", "hotel"], ["Food", "food"],
      ["Activities", "activities"], ["Transportation", "transport"], ["Other", "other"]
    ];
    function row(label, fn) {
      return "<tr><th>" + esc(label) + "</th>" + pair.map(function (j) { return "<td>" + fn(j) + "</td>"; }).join("") + "</tr>";
    }
    wrap.innerHTML = '<div class="compare-head"><h3>Side by side</h3>' +
      '<button type="button" class="btn btn-small btn-ghost" id="jCompareClose">Close</button></div>' +
      '<table class="compare-table"><thead><tr><th></th>' + pair.map(function (j) {
        return '<th class="' + (j === best ? "best" : "") + '">' + esc(j.city || "") +
          (j === best ? ' <span class="best-tag">Lower total</span>' : "") + "</th>";
      }).join("") + "</tr></thead><tbody>" +
      cats.map(function (c) {
        return row(c[0], function (j) { return fmt((j.totalsUSD || {})[c[1]] || 0, j.currency); });
      }).join("") +
      row("Total", function (j) { return "<strong>" + fmt((j.totalsUSD || {}).total || 0, j.currency) + "</strong>"; }) +
      row("Remaining", function (j) {
        var rem = j.remainingUSD != null ? j.remainingUSD : ((j.budgetUSD || 0) - ((j.totalsUSD || {}).total || 0));
        return '<span class="' + (rem < 0 ? "over" : "ok") + '">' + fmt(rem, j.currency) + "</span>";
      }) +
      row("Dates", function (j) { return esc(prettyDate(j.outDate)) + " → " + esc(prettyDate(j.backDate)); }) +
      row("Travelers / style", function (j) { return esc(j.travelers || 1) + " · " + esc(j.style || "standard"); }) +
      "</tbody></table>";
    wrap.hidden = false;
    var close = $("#jCompareClose", wrap);
    if (close) close.addEventListener("click", function () { wrap.hidden = true; });
    wrap.scrollIntoView({ behavior: "smooth", block: "start" });
  }

  /* ---------------- Saved destinations ---------------- */
  function renderSavedDests() {
    var ids = [];
    try {
      var parsed = JSON.parse(localStorage.getItem("yn_saved_dests") || "[]");
      ids = Array.isArray(parsed) ? parsed : [];
    } catch (e) { ids = []; }
    var dests = ids.map(findDest).filter(Boolean);
    var grid = $("#savedDestGrid"), none = $("#noSavedDest");
    if (none) none.hidden = dests.length > 0;
    if (!grid) return;
    grid.innerHTML = dests.map(function (d) {
      return '<article class="insp-card">' +
        '<div class="insp-img"><img src="' + esc(d.img) + '" alt="' + esc(destCity(d)) + '" loading="lazy">' +
        '<button type="button" class="saved-heart active" data-undest="' + esc(d.id) + '" aria-label="Remove ' +
        esc(destCity(d)) + ' from saved">♥</button></div>' +
        '<div class="insp-body"><span class="kicker">' + esc(d.continent || "") + "</span>" +
        "<h3>" + esc(destCity(d)) + ", " + esc(d.country || "") + "</h3>" +
        "<p>" + esc(d.blurb || d.line || "") + "</p>" +
        '<a class="btn btn-small btn-dark" href="plan.html?dest=' + encodeURIComponent(d.id) + '">Plan this trip</a>' +
        "</div></article>";
    }).join("");
    $$("[data-undest]", grid).forEach(function (btn) {
      btn.addEventListener("click", function () {
        var next = ids.filter(function (x) { return x !== btn.dataset.undest; });
        localStorage.setItem("yn_saved_dests", JSON.stringify(next));
        renderSavedDests();
        toast("Removed from saved destinations.");
      });
    });
  }

  /* ---------------- Preferences ---------------- */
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

  function initPrefs() {
    var prefs = (YN.getPrefs ? YN.getPrefs() : null) || { currency: "USD", style: "standard", interests: [], home: null };
    prefInterests = new Set(prefs.interests || []);
    prefHomeId = prefs.home || null;

    var curSel = $("#prefCurrency");
    if (curSel) {
      if (!curSel.options.length) {
        curSel.innerHTML = Object.keys(window.CURRENCIES || { USD: 1 }).map(function (k) {
          return '<option value="' + k + '">' + k + "</option>";
        }).join("");
      }
      curSel.value = prefs.currency || "USD";
    }
    var styleSel = $("#prefStyle");
    if (styleSel) {
      if (!styleSel.options.length) {
        styleSel.innerHTML = ["budget", "standard", "luxury"].map(function (s) {
          return '<option value="' + s + '">' + s.charAt(0).toUpperCase() + s.slice(1) + "</option>";
        }).join("");
      }
      styleSel.value = prefs.style || "standard";
    }

    var homeAC = makeAutocomplete($("#prefHome"), $("#prefHomeList"), function (a) { prefHomeId = a ? a.id : null; });
    if (prefHomeId) {
      var home = (window.AIRPORTS || []).find(function (a) { return a.id === prefHomeId; });
      if (home) homeAC.setSelected(home);
    }

    var chipWrap = $("#prefInterests");
    if (chipWrap) {
      chipWrap.innerHTML = (window.INTERESTS || []).map(function (i) {
        return '<button type="button" class="chip interest-chip' + (prefInterests.has(i.id) ? " active" : "") +
          '" data-id="' + esc(i.id) + '">' + esc(i.label) + "</button>";
      }).join("");
      $$(".interest-chip", chipWrap).forEach(function (chip) {
        chip.addEventListener("click", function () {
          var id = chip.dataset.id;
          if (prefInterests.has(id)) prefInterests.delete(id); else prefInterests.add(id);
          chip.classList.toggle("active", prefInterests.has(id));
        });
      });
    }

    var form = $("#prefForm");
    if (form) form.addEventListener("submit", function (e) {
      e.preventDefault();
      var homeInput = $("#prefHome");
      if (!prefHomeId && homeInput && homeInput.value.trim()) {
        var a = resolveAirportFromText(homeInput.value);
        if (a) prefHomeId = a.id;
      }
      var next = {
        currency: curSel && curSel.value ? curSel.value : (prefs.currency || "USD"),
        style: styleSel && styleSel.value ? styleSel.value : (prefs.style || "standard"),
        interests: Array.from(prefInterests),
        home: prefHomeId || null
      };
      if (YN.savePrefs) YN.savePrefs(next);
      else {
        var merged = {};
        try { merged = JSON.parse(localStorage.getItem("yn_prefs") || "{}"); } catch (err) { merged = {}; }
        Object.keys(next).forEach(function (k) { merged[k] = next[k]; });
        localStorage.setItem("yn_prefs", JSON.stringify(merged));
      }
      toast("Preferences saved — they'll prefill your next plan.");
    });
  }

  /* ---------------- Init ---------------- */
  function init() {
    renderJourneys();
    renderSavedDests();
    initPrefs();
    var cmpBtn = $("#jCompareBtn");
    if (cmpBtn) cmpBtn.addEventListener("click", renderCompare);
    if (YN.observeReveals) YN.observeReveals();
  }

  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", init);
  else init();
})();
