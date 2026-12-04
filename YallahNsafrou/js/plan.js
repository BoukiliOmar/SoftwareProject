/* Yallah Nsafro — plan.js: the 5-step journey-planning wizard (plan.html).
   Dependency-free vanilla JS. Relies on the shared contract:
   data.js (IMG, CURRENCIES, INTERESTS, AIRPORTS, DESTINATIONS, ARTICLES),
   engine.js (Engine), main.js (window.YN). All prices are demo data. */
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

  var PALETTE = ["#183D32", "#C66B48", "#DCCBB1", "#7A9B8E", "#8A6D4F", "#242424"];
  var LOAD_MSGS = [
    "Finding the best flights…",
    "Exploring accommodation options…",
    "Building your itinerary…",
    "Calculating your estimated expenses…",
    "Polishing the final details…"
  ];

  /* ---------------- State ---------------- */
  var prefs = (YN.getPrefs ? YN.getPrefs() : null) || { currency: "USD", style: "standard", interests: [], home: null };
  var state = {
    step: 1,
    from: null,            // airport id
    dest: null,            // destination id (string). Free text that matches no
                           // dataset destination is blocked at validation —
                           // see validateStep(1). Engine functions look the
                           // destId up in the global DESTINATIONS, so a
                           // synthetic "custom" entry would break them.
    adults: 2,
    children: 0,
    rooms: 1,
    budget: 0,
    currency: prefs.currency || "USD",
    flex: 0,
    style: prefs.style || "standard",
    interests: new Set(prefs.interests || []),
    outDate: "",
    backDate: "",
    // results state
    flights: [],
    selectedFlightId: null,
    hotels: [],
    selectedHotelName: null,
    itinerary: [],
    actOverride: null,     // USD activities total after itinerary edits
    est: null,
    totals: null,
    days: 7
  };

  function travelers() { return state.adults + state.children; }
  function findDest(id) { return (window.DESTINATIONS || []).find(function (d) { return d.id === id; }) || null; }
  function findAirport(id) { return (window.AIRPORTS || []).find(function (a) { return a.id === id; }) || null; }
  function destCity(d) { return d ? (d.city || d.name || "") : ""; }
  function budgetUSD() {
    var cur = (window.CURRENCIES || {})[state.currency];
    var rate = cur && cur.rate ? cur.rate : 1;
    return (Number(state.budget) || 0) / rate;
  }

  /* ---------------- Dates ---------------- */
  function toISO(d) {
    var m = String(d.getMonth() + 1).padStart(2, "0");
    var day = String(d.getDate()).padStart(2, "0");
    return d.getFullYear() + "-" + m + "-" + day;
  }
  function parseISO(s) { var p = String(s || "").split("-"); return new Date(+p[0], (+p[1] || 1) - 1, +p[2] || 1); }
  function addDaysISO(s, n) { var d = parseISO(s); d.setDate(d.getDate() + n); return toISO(d); }
  function diffDays(a, b) { return Math.round((parseISO(b) - parseISO(a)) / 86400000); }
  function prettyDate(s) {
    return parseISO(s).toLocaleDateString("en-GB", { weekday: "short", day: "numeric", month: "short", year: "numeric" });
  }
  function syncDatesFromInputs() {
    var out = $("#pDateOut"), back = $("#pDateBack");
    if (out && out.value) state.outDate = out.value;
    if (back && back.value) state.backDate = back.value;
  }
  /* Ensures back > out and 2 <= days <= 30; auto-fixes and returns a note or "". */
  function fixDates() {
    syncDatesFromInputs();
    if (!state.outDate) state.outDate = toISO(new Date(Date.now() + 30 * 86400000));
    var note = "";
    var days = diffDays(state.outDate, state.backDate);
    if (!state.backDate || days < 2) {
      state.backDate = addDaysISO(state.outDate, Math.max(2, days || 7));
      note = "Return date adjusted — trips run at least 2 days in this demo.";
      days = diffDays(state.outDate, state.backDate);
    }
    if (days > 30) {
      state.backDate = addDaysISO(state.outDate, 30);
      note = "Trip length capped at 30 days in this demo — return date adjusted.";
      days = 30;
    }
    state.days = days;
    var out = $("#pDateOut"), back = $("#pDateBack");
    if (out) out.value = state.outDate;
    if (back) back.value = state.backDate;
    return note;
  }

  /* ---------------- Autocomplete ---------------- */
  function makeAutocomplete(input, list, items, labelFn, onSelect) {
    if (!input || !list) return { resolve: function () { return null; } };
    var selected = null;
    function render() {
      var q = input.value.trim().toLowerCase();
      var matches = items().filter(function (it) {
        return !q || labelFn(it).toLowerCase().indexOf(q) !== -1;
      }).slice(0, 8);
      if (!matches.length) { list.innerHTML = ""; list.hidden = true; return; }
      list.innerHTML = matches.map(function (it, i) {
        return '<button type="button" class="ac-item" data-ac="' + i + '">' + esc(labelFn(it)) + "</button>";
      }).join("");
      list.hidden = false;
      $$(".ac-item", list).forEach(function (btn, i) {
        btn.addEventListener("click", function () {
          selected = matches[i];
          input.value = labelFn(selected);
          list.innerHTML = ""; list.hidden = true;
          onSelect(selected);
        });
      });
    }
    input.addEventListener("input", function () { selected = null; onSelect(null); render(); });
    input.addEventListener("focus", render);
    input.addEventListener("blur", function () { setTimeout(function () { list.hidden = true; }, 150); });
    return {
      getSelected: function () { return selected; },
      setSelected: function (it) { selected = it; if (it) input.value = labelFn(it); }
    };
  }
  function airportLabel(a) { return a.city + ", " + a.country + " (" + a.code + ")"; }
  function destLabel(d) { return destCity(d) + ", " + d.country + " — " + d.continent; }

  /* Free text that names a dataset city counts as selected. */
  function resolveDestFromText(text) {
    var t = String(text || "").trim().toLowerCase();
    if (!t) return null;
    var all = window.DESTINATIONS || [];
    return all.find(function (d) { return destLabel(d).toLowerCase() === t; })
      || all.find(function (d) { return destCity(d).toLowerCase() === t; })
      || all.find(function (d) { return destCity(d).toLowerCase().indexOf(t) === 0; })
      || all.find(function (d) { return t.indexOf(destCity(d).toLowerCase()) !== -1; })
      || null;
  }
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

  var fromAC = null, destAC = null;

  /* ---------------- Wizard navigation ---------------- */
  function setErr(msg) { var e = $("#stepErr"); if (e) e.textContent = msg || ""; }
  function showStep(n) {
    state.step = n;
    $$(".step-panel").forEach(function (p) { p.hidden = ("step" + n) !== p.id; });
    $$("#stepDots li[data-step]").forEach(function (li) {
      var s = +li.dataset.step;
      li.classList.toggle("active", s === n);
      li.classList.toggle("done", s < n);
    });
    var prev = $("#btnPrev"), next = $("#btnNext");
    if (prev) prev.hidden = n === 1;
    if (next) next.textContent = n === 5 ? "Generate my journey ✦" : (n === 4 ? "Review →" : "Next →");
    setErr("");
    if (n === 5) renderReview();
    var wiz = $("#wizard");
    if (wiz) wiz.scrollIntoView({ behavior: "smooth", block: "start" });
  }
  function validateStep(n) {
    if (n === 1) {
      var fromInput = $("#pFrom"), destInput = $("#pDest");
      if (!state.from && fromInput) {
        var a = resolveAirportFromText(fromInput.value);
        if (a) { state.from = a.id; if (fromAC) fromAC.setSelected(a); }
      }
      if (!state.dest && destInput) {
        var typed = destInput.value.trim();
        var d = resolveDestFromText(typed);
        if (d) state.dest = d.id;
        else if (typed) {
          setErr("We couldn't find '" + typed + "' in our demo dataset yet — pick one of the suggested destinations.");
          return false;
        }
      }
      if (!state.from) { setErr("Choose where you're flying from — pick an airport from the suggestions."); return false; }
      if (!state.dest) { setErr("Choose a destination — pick one from the suggestions."); return false; }
      if (state.from && state.dest) {
        var dest = findDest(state.dest);
        if (dest && dest.airportCode) {
          var fromA = findAirport(state.from);
          if (fromA && fromA.code === dest.airportCode) {
            setErr("You're already there — pick a different starting point or destination.");
            return false;
          }
        }
      }
    }
    if (n === 2) {
      var note = fixDates();
      if (note) setErr(note); // note shown, but the fix lets them proceed next click
      if (note) return false;
    }
    if (n === 3) {
      var b = $("#pBudget");
      if (b) state.budget = Number(b.value) || 0;
      var c = $("#pCurrency");
      if (c && c.value) state.currency = c.value;
      var f = $("#pFlex");
      if (f) state.flex = parseFloat(f.value) || 0;
      if (!(state.budget > 0)) { setErr("Add a budget so we can shape the journey around it."); return false; }
    }
    if (n === 4) {
      if (state.interests.size === 0) {
        setErr("No interests picked — we'll mix a bit of everything.");
        // zero interests is allowed ("mix everything"); note only, don't block.
      }
    }
    return true;
  }
  function renderReview() {
    var box = $("#reviewBox");
    if (!box) return;
    fixDates();
    var fromA = findAirport(state.from), dest = findDest(state.dest);
    var b = $("#pBudget"); if (b) state.budget = Number(b.value) || state.budget || 0;
    var interestLabels = (window.INTERESTS || []).filter(function (i) { return state.interests.has(i.id); })
      .map(function (i) { return i.label; });
    var rows = [
      ["Route", (fromA ? airportLabel(fromA) : "—") + "  →  " + (dest ? destLabel(dest) : "—")],
      ["Dates", prettyDate(state.outDate) + " → " + prettyDate(state.backDate) + " (" + state.days + " days)"],
      ["Travelers", state.adults + " adult" + (state.adults > 1 ? "s" : "") +
        (state.children ? " + " + state.children + " child" + (state.children > 1 ? "ren" : "") : "") +
        " · " + state.rooms + " room" + (state.rooms > 1 ? "s" : "") +
        " (children included at full estimate in this demo)"],
      ["Budget", fmt(budgetUSD()) + (state.flex ? " · ±" + Math.round(state.flex * 100) + "% flexibility" : "")],
      ["Travel style", state.style.charAt(0).toUpperCase() + state.style.slice(1)],
      ["Interests", interestLabels.length ? interestLabels.join(", ") : "A mix of everything"]
    ];
    box.innerHTML = rows.map(function (r) {
      return '<div class="review-row"><strong>' + esc(r[0]) + "</strong><span>" + esc(r[1]) + "</span></div>";
    }).join("");
  }

  /* ---------------- Results ---------------- */
  function selectedFlight() { return state.flights.find(function (f) { return f.id === state.selectedFlightId; }) || state.flights[0] || null; }
  function selectedHotel() { return state.hotels.find(function (h) { return h.name === state.selectedHotelName; }) || state.hotels[0] || null; }

  function computeTotals() {
    var dest = findDest(state.dest);
    var flight = selectedFlight(), hotel = selectedHotel();
    var est = Engine.estimate({
      fromId: state.from,
      destId: dest.id,
      days: state.days,
      travelers: travelers(),
      rooms: state.rooms,
      style: state.style,
      flightPerPersonUSD: flight ? flight.priceUSD : undefined,
      hotelPerNightUSD: hotel ? hotel.pricePerNightUSD : undefined
    });
    state.est = est;
    var act = state.actOverride != null ? state.actOverride : est.actTotalUSD;
    var totals = {
      flights: est.flightTotalUSD,
      hotel: est.hotelTotalUSD,
      food: est.foodTotalUSD,
      activities: act,
      transport: est.transTotalUSD,
      other: est.otherUSD,
      total: est.flightTotalUSD + est.hotelTotalUSD + est.foodTotalUSD + act + est.transTotalUSD + est.otherUSD
    };
    state.totals = totals;
    return totals;
  }

  function renderOverview() {
    var dest = findDest(state.dest);
    var totals = state.totals, bUSD = budgetUSD();
    var remaining = bUSD - totals.total;
    var title = $("#rTitle"); if (title) title.textContent = destCity(dest) + ", " + dest.country;
    var meta = $("#rMeta");
    if (meta) meta.textContent = prettyDate(state.outDate) + " → " + prettyDate(state.backDate) + " · " +
      travelers() + " traveler" + (travelers() > 1 ? "s" : "") + " · " + state.style + " style";
    var days = $("#rDays"); if (days) days.textContent = state.days + " days · " + (state.days - 1) + " nights";
    var tot = $("#rTotal"); if (tot) tot.textContent = fmt(totals.total);
    var bud = $("#rBudget"); if (bud) bud.textContent = fmt(bUSD);
    var rem = $("#rRemaining");
    if (rem) {
      rem.textContent = fmt(remaining);
      rem.classList.toggle("over", remaining < 0);
      rem.classList.toggle("ok", remaining >= 0);
    }
  }

  function renderFlights() {
    var wrap = $("#flightList");
    if (!wrap) return;
    var t = travelers();
    wrap.innerHTML = state.flights.map(function (f) {
      var sel = selectedFlight() && f.id === selectedFlight().id;
      return '<article class="flight-card' + (sel ? " selected" : "") + '" data-flight="' + esc(f.id) + '" tabindex="0" role="button">' +
        '<div class="flight-main"><strong>' + esc(f.airline) + "</strong>" +
        '<span class="flight-route">' + esc(f.fromCode) + " → " + esc(f.toCode) + "</span>" +
        '<span class="flight-times">' + esc(f.depart) + " – " + esc(f.arrive) + " · " + f.durationHrs + "h · " +
        (f.stops === 0 ? "Non-stop" : f.stops + " stop" + (f.stops > 1 ? "s" : "")) + "</span></div>" +
        '<div class="flight-side">' + (f.tag ? '<span class="flight-tag">' + esc(f.tag) + "</span>" : "") +
        '<span class="flight-price">' + fmt(f.priceUSD) + " <small>/ person</small></span>" +
        '<span class="flight-total">' + fmt(f.priceUSD * t) + " total · " + (f.live ? '<span class="demo-tag live-tag">Live</span>' : '<span class="demo-tag">Demo</span>') + "</span></div>" +
        "</article>";
    }).join("");
    $$(".flight-card", wrap).forEach(function (card) {
      var pick = function () {
        state.selectedFlightId = card.dataset.flight;
        computeTotals(); renderFlights(); renderOverview(); renderBreakdown();
      };
      card.addEventListener("click", pick);
      card.addEventListener("keydown", function (e) { if (e.key === "Enter" || e.key === " ") { e.preventDefault(); pick(); } });
    });
  }

  function renderHotels() {
    var wrap = $("#hotelList");
    if (!wrap) return;
    var nights = state.days - 1;
    wrap.innerHTML = state.hotels.map(function (h) {
      var sel = selectedHotel() && h.name === selectedHotel().name;
      return '<article class="hotel-card' + (sel ? " selected" : "") + '" data-hotel="' + esc(h.name) + '" tabindex="0" role="button">' +
        (h.img ? '<img src="' + esc(h.img) + '" alt="' + esc(h.name) + '" loading="lazy">' : "") +
        '<div class="hotel-body"><strong>' + esc(h.name) + "</strong>" +
        '<span class="hotel-area">' + esc(h.area) + " · ★ " + h.rating + "</span>" +
        '<span class="hotel-amen">' + esc((h.amenities || []).join(" · ")) + "</span>" +
        '<span class="hotel-price">' + fmt(h.pricePerNightUSD) + " / night · " +
        fmt(h.pricePerNightUSD * nights * state.rooms) + " total · " + (h.live ? '<span class="demo-tag live-tag">Live</span>' : '<span class="demo-tag">Demo</span>') + "</span></div>" +
        "</article>";
    }).join("");
    $$(".hotel-card", wrap).forEach(function (card) {
      var pick = function () {
        state.selectedHotelName = card.dataset.hotel;
        computeTotals(); renderHotels(); renderOverview(); renderBreakdown();
      };
      card.addEventListener("click", pick);
      card.addEventListener("keydown", function (e) { if (e.key === "Enter" || e.key === " ") { e.preventDefault(); pick(); } });
    });
  }

  function remainingActTotalUSD() {
    var sum = 0;
    state.itinerary.forEach(function (day) {
      day.items.forEach(function (it) { sum += Number(it.costUSD) || 0; });
    });
    return sum * travelers();
  }

  function renderItinerary() {
    var wrap = $("#itinWrap");
    if (!wrap) return;
    wrap.innerHTML = state.itinerary.map(function (day) {
      var dateStr = prettyDate(addDaysISO(state.outDate, (day.day || 1) - 1));
      var items = day.items.map(function (it) {
        return '<div class="itin-item"><div class="itin-item-main">' +
          '<span class="itin-slot">' + esc(it.slot || "") + "</span>" +
          "<strong>" + esc(it.name) + "</strong>" +
          '<span class="itin-meta">' + (it.dur ? it.dur + " h · " : "") + esc(it.loc || "") + " · " +
          fmt(it.costUSD || 0) + " / person</span>" +
          (it.desc ? "<p>" + esc(it.desc) + "</p>" : "") +
          '</div><button type="button" class="itin-x" data-day="' + day.day + '" data-item="' + esc(it.id) +
          '" aria-label="Remove ' + esc(it.name) + '">×</button></div>';
      }).join("");
      return '<section class="itin-day"><h4>Day ' + String(day.day).padStart(2, "0") + " — " + esc(day.theme || "") +
        ' <small>' + esc(dateStr) + "</small></h4>" + (items || '<p class="itin-free">Free day — wander at your own pace.</p>') + "</section>";
    }).join("");
    $$(".itin-x", wrap).forEach(function (btn) {
      btn.addEventListener("click", function () {
        var day = state.itinerary.find(function (d) { return String(d.day) === String(btn.dataset.day); });
        if (!day) return;
        day.items = day.items.filter(function (it) { return String(it.id) !== String(btn.dataset.item); });
        state.actOverride = remainingActTotalUSD();
        computeTotals(); renderItinerary(); renderSuggestions(); renderOverview(); renderBreakdown();
        toast("Removed — activities total updated.");
      });
    });
  }

  function renderSuggestions() {
    var wrap = $("#suggestList");
    if (!wrap) return;
    var dest = findDest(state.dest);
    if (!dest || !dest.activities) { wrap.innerHTML = ""; return; }
    var inItin = {};
    state.itinerary.forEach(function (day) { day.items.forEach(function (it) { inItin[it.name] = true; }); });
    var pool = dest.activities.filter(function (a) { return !inItin[a.name]; }).slice(0, 6);
    wrap.innerHTML = pool.length ? pool.map(function (a, i) {
      return '<div class="suggest-item"><div><strong>' + esc(a.name) + "</strong>" +
        '<span>' + esc(a.dur || "") + (a.dur ? " h · " : "") + esc(a.loc || "") + " · " + fmt(a.costUSD || 0) + " / person</span>" +
        (a.desc ? "<p>" + esc(a.desc) + "</p>" : "") + "</div>" +
        '<button type="button" class="btn btn-small btn-ghost" data-add="' + i + '">+ Add</button></div>';
    }).join("") : '<p class="empty">Everything is already in your itinerary.</p>';
    $$("[data-add]", wrap).forEach(function (btn) {
      btn.addEventListener("click", function () {
        var a = pool[+btn.dataset.add];
        if (!a || !state.itinerary.length) return;
        var target = state.itinerary[Math.min(1, state.itinerary.length - 1)]; // day 2, or last day
        target.items.push({
          id: "add" + Date.now(), slot: "Afternoon", name: a.name, dur: a.dur,
          loc: a.loc, costUSD: a.costUSD || 0, desc: a.desc || "", cat: a.cat || ""
        });
        state.actOverride = remainingActTotalUSD();
        computeTotals(); renderItinerary(); renderSuggestions(); renderOverview(); renderBreakdown();
        toast("Added to Day " + target.day + ".");
      });
    });
  }

  function renderBreakdown() {
    var totals = state.totals;
    if (!totals) return;
    var rows = [
      ["Flights", totals.flights], ["Accommodation", totals.hotel], ["Food", totals.food],
      ["Activities", totals.activities], ["Transportation", totals.transport], ["Other", totals.other]
    ];
    var bar = $("#breakBar");
    if (bar) {
      bar.innerHTML = rows.map(function (r, i) {
        var pct = totals.total > 0 ? (r[1] / totals.total) * 100 : 0;
        return '<div class="break-seg" style="width:' + pct.toFixed(2) + "%;background:" + PALETTE[i % PALETTE.length] +
          '" title="' + esc(r[0]) + " " + pct.toFixed(0) + '%"></div>';
      }).join("");
    }
    var bUSD = budgetUSD();
    var remaining = bUSD - totals.total;
    var flexNote = "";
    if (remaining < 0 && state.flex > 0 && totals.total <= bUSD * (1 + state.flex)) {
      flexNote = '<p class="flex-note">Within your ±' + Math.round(state.flex * 100) + "% flexibility.</p>";
    } else if (remaining < 0) {
      flexNote = '<p class="flex-note over-note">Over budget by ' + fmt(-remaining) + " — try removing an activity or a cheaper flight.</p>";
    }
    var rowsEl = $("#breakRows");
    if (rowsEl) {
      rowsEl.innerHTML = rows.map(function (r, i) {
        var pct = totals.total > 0 ? Math.round((r[1] / totals.total) * 100) : 0;
        return '<div class="break-row"><span class="break-dot" style="background:' + PALETTE[i % PALETTE.length] + '"></span>' +
          "<span>" + esc(r[0]) + "</span><strong>" + fmt(r[1]) + "</strong><em>" + pct + "%</em></div>";
      }).join("") + flexNote;
    }
    var bB = $("#bBudget"); if (bB) bB.textContent = fmt(bUSD);
    var bT = $("#bTotal"); if (bT) bT.textContent = fmt(totals.total);
    var bR = $("#bRemaining");
    if (bR) {
      bR.textContent = fmt(remaining);
      bR.classList.toggle("over", remaining < 0);
      bR.classList.toggle("ok", remaining >= 0);
    }
  }

  /* -------- Live upgrade (Java backend via js/api.js) --------
     Demo results render instantly; if the local proxy reports live mode,
     real flights/hotels replace the demo entries and badges switch.    */
  function setTag(id, live, liveText) {
    var el = document.getElementById(id);
    if (!el) return;
    el.textContent = live ? liveText : "Demo data";
    el.classList.toggle("live-tag", !!live);
  }
  function upgradeWithLiveData(dest) {
    if (!window.YNLive || !dest) return;
    var origin = findAirport(state.from);
    var badgeEl = document.getElementById("resultsBadge");
    YNLive.checkHealth().then(function (live) {
      if (!live) {
        if (badgeEl) badgeEl.textContent = "Demo estimates — " + YNLive.offReason() + ".";
        if (YNLive.needsSignIn) toast("Sign in to unlock live flight and hotel prices.");
        return;
      }
      if (badgeEl) badgeEl.textContent = "● Fetching live prices from Duffel and LiteAPI… (can take up to a minute)";
      var jobs = [];
      var health = YNLive.health || {};
      if (!health.flightsLive) {
        YNLive.lastError.flights = { reason: "NOT_CONFIGURED", error: "live flights are off on this server" };
      } else if (!origin || !dest.iata) {
        YNLive.lastError.flights = { reason: "BAD_REQUEST", error: "no airport code for this departure city" };
      } else {
        jobs.push(YNLive.fetchFlights({
          originCode: origin.code, destCode: dest.iata, outDate: state.outDate,
          backDate: state.backDate, adults: state.adults, currency: state.currency, dest: dest
        }).then(function (flights) {
          if (flights && flights.length) {
            state.flights = flights;
            state.selectedFlightId = flights[0].id;
            state.liveFlights = true;
          }
        }));
      }
      if (!health.hotelsLive) {
        YNLive.lastError.hotels = { reason: "NOT_CONFIGURED", error: "live hotels are off on this server" };
      } else if (dest.city) {
        jobs.push(YNLive.fetchHotels({
          checkIn: state.outDate, checkOut: state.backDate,
          adults: state.adults, currency: state.currency, dest: dest,
          originCode: origin ? origin.code : ""
        }).then(function (hotels) {
          if (hotels && hotels.length) {
            state.hotels = hotels;
            var sorted = hotels.slice().sort(function (a, b) { return a.pricePerNightUSD - b.pricePerNightUSD; });
            state.selectedHotelName = sorted[Math.floor(sorted.length / 2)].name;
            state.liveHotels = true;
          }
        }));
      }
      return Promise.all(jobs);
    }).then(function () {
      if (!YNLive.available) return; // the not-live branch above already explained why
      var why = function (kind) {
        var e = YNLive.lastError[kind];
        return e && e.error ? e.error.replace(/\.$/, "") : "no live " + kind + " for this trip";
      };
      if (!state.liveFlights && !state.liveHotels) {
        if (badgeEl) badgeEl.textContent = "Demo estimates — live prices unavailable. Flights: " + why("flights") + ". Hotels: " + why("hotels") + ".";
        toast("Live prices unavailable — showing demo estimates.");
        return;
      }
      computeTotals();
      renderFlights(); renderHotels(); renderOverview(); renderBreakdown();
      setTag("flightsTag", state.liveFlights, "Live · Duffel");
      setTag("hotelsTag", state.liveHotels, "Live · LiteAPI");
      var badge = document.getElementById("resultsBadge");
      if (badge) {
        badge.textContent = state.liveFlights && state.liveHotels
          ? "● Live prices via Duffel · LiteAPI — flights and hotels below are real provider prices."
          : "● Partly live — " + (state.liveFlights
              ? "flights are live via Duffel; hotels are demo estimates (" + why("hotels") + ")."
              : "hotels are live via LiteAPI; flights are demo estimates (" + why("flights") + ").");
      }
      toast("Live prices loaded via the Java backend.");
    }).catch(function (e) {
      if (window.console) console.error("[live prices]", e);
      if (badgeEl) badgeEl.textContent = "Demo estimates — something went wrong loading live prices.";
    });
  }

  function buildResults() {
    var dest = findDest(state.dest);
    fixDates();
    state.flights = Engine.flights({
      fromId: state.from, destId: dest.id, outDate: state.outDate,
      backDate: state.backDate, travelers: travelers(), style: state.style
    });
    state.selectedFlightId = state.flights.length ? state.flights[0].id : null;
    var mult = (Engine.STYLE_MULT && Engine.STYLE_MULT[state.style]) || 1;
    state.hotels = (dest.hotels || []).map(function (h) {
      return {
        name: h.name, area: h.area, rating: h.rating, img: h.img, amenities: h.amenities || [],
        priceMult: h.priceMult || 1,
        pricePerNightUSD: dest.hotelNightUSD * (h.priceMult || 1) * mult
      };
    });
    var standard = state.hotels.slice().sort(function (a, b) {
      return Math.abs(a.priceMult - 1) - Math.abs(b.priceMult - 1);
    })[0];
    state.selectedHotelName = standard ? standard.name : null;
    state.itinerary = Engine.itinerary(dest.id, state.days, Array.from(state.interests));
    state.actOverride = null;
    computeTotals();
    renderOverview(); renderFlights(); renderHotels(); renderItinerary(); renderSuggestions(); renderBreakdown();
    var res = $("#results"), wiz = $("#wizard");
    if (wiz) wiz.hidden = true;
    if (res) { res.hidden = false; res.scrollIntoView({ behavior: "smooth", block: "start" }); }
    state.liveFlights = false; state.liveHotels = false;
    lastDest = dest;
    upgradeWithLiveData(dest);
  }

  /* Signing in while results are on screen upgrades them to live prices straight away. */
  var lastDest = null, knownUser = null, userKnown = false;
  document.addEventListener("yn:user", function (e) {
    var signedInNow = !!e.detail;
    if (userKnown && signedInNow && !knownUser && lastDest && !state.liveFlights && !state.liveHotels) {
      upgradeWithLiveData(lastDest);
    }
    knownUser = e.detail; userKnown = true;
  });

  function generate() {
    if (!validateStep(1)) { showStep(1); return; }
    fixDates();
    var b = $("#pBudget"); if (b) state.budget = Number(b.value) || state.budget || 0;
    if (!(state.budget > 0)) { showStep(3); setErr("Add a budget so we can shape the journey around it."); return; }
    var overlay = $("#loadingOverlay"), msg = $("#loadMsg");
    if (overlay) overlay.hidden = false;
    var i = 0;
    if (msg) msg.textContent = LOAD_MSGS[0];
    var iv = setInterval(function () {
      i = (i + 1) % LOAD_MSGS.length;
      if (msg) msg.textContent = LOAD_MSGS[i];
    }, 700);
    setTimeout(function () {
      clearInterval(iv);
      if (overlay) overlay.hidden = true;
      try { buildResults(); }
      catch (err) { toast("Something went wrong building your journey — please try again."); }
    }, 3000);
  }

  /* ---------------- Save ---------------- */
  function saveJourney() {
    var dest = findDest(state.dest);
    if (!dest || !state.totals) return;
    var flight = selectedFlight(), hotel = selectedHotel();
    var journey = {
      id: "j" + Date.now(),
      savedAt: new Date().toISOString(),
      destId: dest.id,
      city: destCity(dest),
      country: dest.country,
      fromId: state.from,
      outDate: state.outDate,
      backDate: state.backDate,
      days: state.days,
      travelers: travelers(),
      rooms: state.rooms,
      style: state.style,
      currency: state.currency,
      budget: Number(state.budget) || 0,
      budgetUSD: budgetUSD(),
      flightId: flight ? flight.id : null,
      hotelName: hotel ? hotel.name : null,
      itinerary: JSON.parse(JSON.stringify(state.itinerary)),
      totalsUSD: {
        flights: state.totals.flights, hotel: state.totals.hotel, food: state.totals.food,
        activities: state.totals.activities, transport: state.totals.transport,
        other: state.totals.other, total: state.totals.total
      },
      remainingUSD: budgetUSD() - state.totals.total
    };
    var saved = [];
    try { saved = JSON.parse(localStorage.getItem("yn_journeys") || "[]"); } catch (e) { saved = []; }
    if (!Array.isArray(saved)) saved = [];
    saved.push(journey);
    localStorage.setItem("yn_journeys", JSON.stringify(saved));
    toast("Saved to My Journeys");
    var btn = $("#saveJourneyBtn");
    if (btn) {
      var old = btn.textContent;
      btn.textContent = "Saved ✓"; btn.disabled = true;
      setTimeout(function () { btn.textContent = old; btn.disabled = false; }, 2000);
    }
  }

  /* ---------------- Prefill (prefs, handoff, URL) ---------------- */
  function applyPrefill(src) {
    if (!src) return;
    if (src.dest) {
      var d = findDest(src.dest) || resolveDestFromText(src.dest);
      if (d) { state.dest = d.id; if (destAC) destAC.setSelected(d); }
    }
    if (src.from) {
      var a = findAirport(src.from) || resolveAirportFromText(src.from);
      if (a) { state.from = a.id; if (fromAC) fromAC.setSelected(a); }
    }
    if (src.budget) {
      state.budget = Number(src.budget) || state.budget;
      var b = $("#pBudget"); if (b) b.value = state.budget;
    }
    if (src.currency && (window.CURRENCIES || {})[src.currency]) {
      state.currency = src.currency;
      var c = $("#pCurrency"); if (c) c.value = state.currency;
    }
    if (src.style) {
      state.style = src.style;
      $$("#styleCards .style-card").forEach(function (card) {
        card.classList.toggle("selected", card.dataset.style === state.style);
        card.classList.toggle("active", card.dataset.style === state.style);
      });
    }
    if (src.travelers) {
      state.adults = Math.min(9, Math.max(1, Number(src.travelers) || state.adults));
      var av = $("#adultsVal"); if (av) av.textContent = state.adults;
    }
    if (src.days) {
      var days = Math.min(30, Math.max(2, Number(src.days) || 7));
      state.outDate = toISO(new Date(Date.now() + 30 * 86400000));
      state.backDate = addDaysISO(state.outDate, days);
      state.days = days;
      var out = $("#pDateOut"), back = $("#pDateBack");
      if (out) out.value = state.outDate;
      if (back) back.value = state.backDate;
    }
    if (src.interests && src.interests.length) {
      state.interests = new Set(src.interests);
      syncInterestChips();
    }
  }
  function syncInterestChips() {
    $$("#interestChips .interest-chip, #interestChips [data-interest]").forEach(function (chip) {
      chip.classList.toggle("active", state.interests.has(chip.dataset.id || chip.dataset.interest));
    });
  }

  /* ---------------- Init ---------------- */
  function init() {
    // Currency options
    var curSel = $("#pCurrency");
    if (curSel) {
      if (!curSel.options.length) {
        curSel.innerHTML = Object.keys(window.CURRENCIES || { USD: 1 }).map(function (k) {
          return '<option value="' + k + '">' + k + "</option>";
        }).join("");
      }
      curSel.value = state.currency;
      curSel.addEventListener("change", function () { state.currency = curSel.value; });
    }
    var flexSel = $("#pFlex");
    if (flexSel) flexSel.addEventListener("change", function () { state.flex = parseFloat(flexSel.value) || 0; });
    var budgetInput = $("#pBudget");
    if (budgetInput) budgetInput.addEventListener("input", function () { state.budget = Number(budgetInput.value) || 0; });

    // Autocompletes
    fromAC = makeAutocomplete($("#pFrom"), $("#pFromList"),
      function () { return window.AIRPORTS || []; }, airportLabel,
      function (a) { state.from = a ? a.id : null; });
    destAC = makeAutocomplete($("#pDest"), $("#pDestList"),
      function () { return window.DESTINATIONS || []; }, destLabel,
      function (d) { state.dest = d ? d.id : null; });

    // Home airport prefill from prefs
    if (prefs.home) {
      var home = findAirport(prefs.home);
      if (home && fromAC) { state.from = home.id; fromAC.setSelected(home); }
    }

    // Dates default: out today+30, back today+37
    state.outDate = toISO(new Date(Date.now() + 30 * 86400000));
    state.backDate = toISO(new Date(Date.now() + 37 * 86400000));
    state.days = 7;
    var outEl = $("#pDateOut"), backEl = $("#pDateBack");
    if (outEl) { outEl.value = state.outDate; outEl.addEventListener("change", fixDates); }
    if (backEl) { backEl.value = state.backDate; backEl.addEventListener("change", fixDates); }
    var flexChk = $("#pFlexible");
    if (flexChk) flexChk.addEventListener("change", function () { /* flexible dates accepted in demo — no pricing change */ });

    // Steppers
    var limits = { adults: [1, 9, "adultsVal"], children: [0, 6, "childrenVal"], rooms: [1, 5, "roomsVal"] };
    $$("[data-step-btn]").forEach(function (btn) {
      btn.addEventListener("click", function () {
        var target = String(btn.dataset.target || "").replace(/Val$/, "");
        var conf = limits[target];
        if (!conf) return;
        var next = (state[target] || 0) + (Number(btn.dataset.delta) || 0);
        state[target] = Math.min(conf[1], Math.max(conf[0], next));
        var span = document.getElementById(conf[2]);
        if (span) span.textContent = state[target];
      });
    });

    // Style cards
    $$("#styleCards .style-card").forEach(function (card) {
      var on = card.dataset.style === state.style;
      card.classList.toggle("selected", on);
      card.classList.toggle("active", on);
      card.addEventListener("click", function () {
        state.style = card.dataset.style;
        $$("#styleCards .style-card").forEach(function (c) {
          c.classList.toggle("selected", c === card);
          c.classList.toggle("active", c === card);
        });
      });
    });

    // Interest chips
    var chipWrap = $("#interestChips");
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

    // Nav buttons
    var prev = $("#btnPrev"), next = $("#btnNext");
    if (prev) prev.addEventListener("click", function () { if (state.step > 1) showStep(state.step - 1); });
    if (next) next.addEventListener("click", function () {
      if (state.step === 5) { generate(); return; }
      if (!validateStep(state.step)) return;
      showStep(state.step + 1);
    });
    $$("#stepDots li[data-step]").forEach(function (li) {
      li.addEventListener("click", function () {
        var target = +li.dataset.step;
        if (target < state.step) showStep(target);
      });
    });

    var saveBtn = $("#saveJourneyBtn");
    if (saveBtn) saveBtn.addEventListener("click", saveJourney);
    var editBtn = $("#editBtn");
    if (editBtn) editBtn.addEventListener("click", function () {
      var res = $("#results"), wiz = $("#wizard");
      if (res) res.hidden = true;
      if (wiz) wiz.hidden = false;
      showStep(5);
    });

    // Prefill: handoff (from Explore) first, then URL params win.
    var autogen = false;
    try {
      var raw = localStorage.getItem("yn_handoff");
      if (raw) {
        var handoff = JSON.parse(raw);
        localStorage.removeItem("yn_handoff");
        applyPrefill(handoff);
        if (handoff.autogen) autogen = true;
      }
    } catch (e) { /* ignore malformed handoff */ }
    var params = {};
    new URLSearchParams(window.location.search).forEach(function (v, k) { params[k] = v; });
    if (Object.keys(params).length) {
      applyPrefill(params);
      if (params.autogen === "1" || params.autogen === "true") autogen = true;
    }
    if (flexSel && params.flex != null) { flexSel.value = params.flex; state.flex = parseFloat(params.flex) || 0; }

    showStep(1);
    if (autogen) {
      showStep(5);
      setTimeout(generate, 400);
    }
  }

  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", init);
  else init();
})();
