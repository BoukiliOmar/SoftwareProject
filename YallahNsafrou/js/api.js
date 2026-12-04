/* ═══ Yallah Nsafro — live data client (Java backend) ═══
   Talks ONLY to our own Java backend (backend/, ServerApp): /api/health,
   /api/flights, /api/hotels. The backend calls Duffel (flights) and
   LiteAPI (hotels) with keys that live ONLY in backend/.env — no API
   keys exist in the frontend.

   Contract: every function resolves to null on ANY problem (server down,
   no keys configured, provider error, timeout) so callers fall back to
   the demo Engine data — and the reason is kept in YNLive.lastError
   (flights / hotels) so the page can SAY why prices are not live.
   On success it returns data already normalized into the exact shapes
   the UI uses for demo flights/hotels, with money converted back to USD
   (the engine's internal unit).                                      */
(function () {
  "use strict";
  // The server waits up to 35 s per provider call (Duffel asks airlines for up to 20 s;
  // LiteAPI may need two lookups), so the browser must wait longer than that.
  const TIMEOUT_MS = 75000;

  /* Country name (as used in js/data.js) → ISO-3166 alpha-2 code the backend needs */
  const COUNTRY_CODES = {
    "Morocco": "MA", "France": "FR", "Portugal": "PT", "Spain": "ES", "Italy": "IT",
    "Greece": "GR", "Iceland": "IS", "Japan": "JP", "Indonesia": "ID", "Thailand": "TH",
    "United Arab Emirates": "AE", "UAE": "AE", "Maldives": "MV", "Egypt": "EG",
    "South Africa": "ZA", "United States": "US", "United Kingdom": "GB", "Germany": "DE",
    "Canada": "CA", "Mexico": "MX", "Brazil": "BR", "Argentina": "AR", "Australia": "AU",
    "New Zealand": "NZ", "Nigeria": "NG", "India": "IN", "Singapore": "SG", "Türkiye": "TR", "Turkey": "TR"
  };
  function countryCode(dest) {
    return (dest && COUNTRY_CODES[dest.country]) || "";
  }

  function withTimeout(ms) {
    const c = new AbortController();
    const t = setTimeout(() => c.abort(), ms);
    return { signal: c.signal, done: () => clearTimeout(t) };
  }
  /* → { status, body } — status 0 = no answer (server not running / timeout). Never throws. */
  async function request(url) {
    const t = withTimeout(TIMEOUT_MS);
    try {
      const r = await fetch(url, { signal: t.signal, credentials: "same-origin", headers: { Accept: "application/json" } });
      let body = null;
      try { body = await r.json(); } catch { body = null; }
      return { status: r.status, body };
    } catch (e) {
      return { status: 0, body: null, timedOut: e && e.name === "AbortError" };
    }
    finally { t.done(); }
  }
  async function getJSON(url) {
    const r = await request(url);
    return r.status >= 200 && r.status < 300 ? r.body : null;
  }

  /* Remembers why a live search did not give prices, in words the page can show. */
  function fail(kind, res, data) {
    let reason = "OTHER", error = "Live " + kind + " are unavailable right now.";
    if (res.status === 0) {
      reason = res.timedOut ? "TIMEOUT" : "UNREACHABLE";
      error = res.timedOut ? "The live " + kind + " search took too long."
        : "The Java server is not reachable — start it with: cd backend && mvn exec:java";
    } else if (res.status === 401) {
      reason = "SIGN_IN"; error = "Sign in to see live " + kind + " prices.";
      YNLive.needsSignIn = true; YNLive.available = false;
    } else if (data && data.error) {
      reason = data.reason || "OTHER"; error = data.error;
    } else if (data && data.live && (!Array.isArray(data[kind]) || !data[kind].length)) {
      reason = "NO_RESULTS"; error = "No live " + kind + " found for this trip.";
    }
    YNLive.lastError[kind] = { reason, error, detail: data && data.detail ? String(data.detail) : "" };
    if (YNLive.lastError[kind].detail && window.console) console.warn("[live " + kind + "] " + reason + ": " + YNLive.lastError[kind].detail);
    return null;
  }
  function rate(cur) {
    return (typeof CURRENCIES !== "undefined" && CURRENCIES[cur] && CURRENCIES[cur].rate) || 1;
  }
  function durationTextToHours(text) { // "3h 35m" → 3.58
    if (!text) return 0;
    const h = /(\d+(?:\.\d+)?)h/.exec(text), m = /(\d+)m/.exec(text);
    return Math.round(((h ? +h[1] : 0) + (m ? +m[1] / 60 : 0)) * 100) / 100;
  }

  const YNLive = {
    available: null, // null = unknown, true/false after health check
    needsSignIn: false, // live mode is configured but this visitor is not logged in
    health: null,       // last /api/health answer (null = server not reachable)
    lastError: { flights: null, hotels: null },

    /* Live prices are only served to signed-in accounts (they spend our provider quota),
       so "available" means: backend has keys AND this browser has a valid session. */
    async checkHealth() {
      const h = await getJSON("/api/health");
      YNLive.health = h;
      YNLive.lastError = { flights: null, hotels: null };
      YNLive.needsSignIn = Boolean(h && h.live && !h.signedIn);
      YNLive.available = Boolean(h && h.live && h.signedIn);
      return YNLive.available;
    },

    /* One sentence: why live prices are off (after checkHealth() returned false). */
    offReason() {
      const h = YNLive.health;
      if (!h) return "the Java server is not running (open the site through it: cd backend && mvn exec:java, then http://localhost:8000)";
      if (YNLive.needsSignIn) return "sign in to see live Duffel and LiteAPI prices";
      const st = [h.flightsStatus, h.hotelsStatus];
      if (st.indexOf("key_rejected") >= 0) return "a provider rejected the server's API key (see the server console and backend/.env)";
      return "live prices are not set up on this server (add DUFFEL_ACCESS_TOKEN and LITEAPI_API_KEY to backend/.env)";
    },

    /* → [{id, airline, fromCode, toCode, depart, arrive, durationHrs,
          stops, priceUSD (per person), tag, live:true}] | null        */
    async fetchFlights({ originCode, destCode, outDate, backDate, adults, currency, dest }) {
      const qs = new URLSearchParams({
        origin: originCode, destination: destCode, departureDate: outDate,
        adults: String(adults || 1), currency: currency || "USD",
        destCity: dest ? dest.city : "", destCountry: countryCode(dest)
      });
      if (backDate) qs.set("returnDate", backDate);
      const res = await request("/api/flights?" + qs.toString());
      const data = res.body;
      if (res.status !== 200 || !data || !data.live || !Array.isArray(data.flights) || !data.flights.length) return fail("flights", res, data);
      const cur = (data.flights[0].currency || currency || "USD").toUpperCase();
      const r = rate(cur), n = Math.max(1, adults || 1);
      return data.flights.map((f, i) => ({
        id: "live-f" + (i + 1),
        airline: f.airline,
        fromCode: f.from, toCode: f.to,
        depart: f.departTime, arrive: f.arriveTime,
        durationHrs: durationTextToHours(f.duration),
        stops: f.stops,
        priceUSD: Math.round((f.price / r / n) * 100) / 100,
        tag: i === 0 ? "Live · Best price" : "Live fare",
        live: true
      }));
    },

    /* → [{name, area, rating, pricePerNightUSD, img, amenities, live:true}] | null */
    async fetchHotels({ checkIn, checkOut, adults, currency, dest, originCode }) {
      if (!dest) return null;
      const qs = new URLSearchParams({
        city: dest.city, countryCode: countryCode(dest),
        origin: originCode || "", destination: dest.iata || "",
        destCity: dest.city, destCountry: countryCode(dest),
        checkIn, checkOut,
        adults: String(adults || 1), currency: currency || "USD"
      });
      // Destination centre: LiteAPI searches around it when the name is a region, not a city (Bali, Santorini…).
      if (typeof dest.lat === "number" && typeof dest.lng === "number") {
        qs.set("lat", String(dest.lat)); qs.set("lng", String(dest.lng));
      }
      const res = await request("/api/hotels?" + qs.toString());
      const data = res.body;
      if (res.status !== 200 || !data || !data.live || !Array.isArray(data.hotels) || !data.hotels.length) return fail("hotels", res, data);
      const r = rate(currency || "USD");
      const fallbackAmenities = (dest && dest.hotels && dest.hotels[0] && dest.hotels[0].amenities)
        || ["Free Wi-Fi", "Breakfast options", "Air conditioning"];
      return data.hotels.map((h) => ({
        name: h.name,
        area: h.area || (dest ? dest.city : ""),
        rating: h.rating || (dest ? dest.rating : 4.5),
        pricePerNightUSD: Math.round((h.pricePerNight / r) * 100) / 100,
        img: h.img || (dest ? dest.img : ""),
        amenities: (h.amenities && h.amenities.length) ? h.amenities : fallbackAmenities,
        live: true
      }));
    },

    /* Badge HTML for results sections. mode: "live" | "demo" | "mixed" */
    badge(mode, what) {
      if (mode === "live") return `<span class="demo-tag live-tag">● Live prices via Duffel · LiteAPI</span>`;
      if (mode === "mixed") return `<span class="demo-tag live-tag">● ${what || "Partly live"} — rest is demo data</span>`;
      return `<span class="demo-tag">Demo data — illustrative estimates</span>`;
    }
  };

  window.YNLive = YNLive;
})();
