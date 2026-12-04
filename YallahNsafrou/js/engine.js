/* Yallah Nsafro — engine.js (pure trip-estimation logic, no DOM)
 * This is the demo estimation layer. All prices are ILLUSTRATIVE DEMO DATA — no live APIs are called.
 * All money is handled in USD internally; convert only for display via Engine.convert + CURRENCIES.
 * To go live later: replace the internals of Engine.flightUSD / estimate / flights with calls to real
 * flight, hotel and FX APIs (e.g. fetched in the data layer), keeping the same return shapes. */
const Engine = (() => {
  const STYLE_MULT = { budget: 0.7, standard: 1.0, luxury: 1.8 };
  const r2 = n => Math.round(n * 100) / 100;
  const round5 = n => Math.round(n / 5) * 5;
  const roundHalf = n => Math.round(n * 2) / 2;
  const airport = id => AIRPORTS.find(a => a.id === id) || AIRPORTS[0];
  const dest = id => DESTINATIONS.find(d => d.id === id) || DESTINATIONS[0];
  const hash = s => { let h = 0; for (let i = 0; i < s.length; i++) h = ((h << 5) - h + s.charCodeAt(i)) | 0; return Math.abs(h); };

  function convert(usd, cur) { const c = CURRENCIES[cur || "USD"] || CURRENCIES.USD; return usd * c.rate; }

  function isDomestic(from, d) { return from.city === d.city; }

  function flightUSD(fromId, destId) {
    const from = airport(fromId), d = dest(destId);
    let v;
    if (isDomestic(from, d)) v = d.flightBaseUSD * 0.4;
    else if (from.continent === d.continent) v = d.flightBaseUSD * 0.6;
    else v = d.flightBaseUSD * from.factor;
    return round5(v);
  }

  function flightHours(fromId, dOrId) {
    const from = airport(fromId), d = typeof dOrId === "string" ? dest(dOrId) : dOrId;
    if (isDomestic(from, d)) return 1;
    if (from.continent === d.continent) return roundHalf(d.flightHours * 0.55);
    return roundHalf(d.flightHours * (0.9 + from.factor * 0.1));
  }

  function estimate(opts) {
    const { fromId, destId, days, travelers, rooms, style } = opts;
    const d = dest(destId);
    const mult = STYLE_MULT[style] || 1;
    const nights = Math.max(1, days - 1);
    const flightPerPersonUSD = opts.flightPerPersonUSD != null ? opts.flightPerPersonUSD : flightUSD(fromId, destId);
    const hotelPerNightUSD = opts.hotelPerNightUSD != null ? opts.hotelPerNightUSD : r2(d.hotelNightUSD * mult);
    const foodPerDayUSD = r2(d.dailyUSD * 0.38 * mult);
    const activitiesPerDayUSD = r2(d.dailyUSD * 0.37 * mult);
    const transportPerDayUSD = r2(d.dailyUSD * 0.25 * mult);
    const flightTotalUSD = r2(flightPerPersonUSD * travelers);
    const hotelTotalUSD = r2(hotelPerNightUSD * nights * rooms);
    const foodTotalUSD = r2(foodPerDayUSD * days * travelers);
    const activitiesTotalUSD = r2(activitiesPerDayUSD * days * travelers);
    const transportTotalUSD = r2(transportPerDayUSD * days * travelers);
    const subtotalUSD = r2(flightTotalUSD + hotelTotalUSD + foodTotalUSD + activitiesTotalUSD + transportTotalUSD);
    const otherUSD = r2(subtotalUSD * 0.05);
    const totalUSD = r2(flightTotalUSD + hotelTotalUSD + foodTotalUSD + activitiesTotalUSD + transportTotalUSD + otherUSD);
    return {
      destId, days, nights, travelers, rooms, style,
      flightPerPersonUSD, hotelPerNightUSD, foodPerDayUSD, activitiesPerDayUSD, transportPerDayUSD,
      flightTotalUSD, hotelTotalUSD, foodTotalUSD, activitiesTotalUSD, transportTotalUSD,
      subtotalUSD, otherUSD, totalUSD,
      // short aliases for convenience
      flightUSD: flightTotalUSD, hotelUSD: hotelTotalUSD, foodUSD: foodTotalUSD,
      activitiesUSD: activitiesTotalUSD, transportUSD: transportTotalUSD, other: otherUSD, total: totalUSD,
      // contract aliases used by plan.js / explore.js
      actTotalUSD: activitiesTotalUSD, transTotalUSD: transportTotalUSD,
      actPerDayUSD: activitiesPerDayUSD, transPerDayUSD: transportPerDayUSD
    };
  }

  function fmtTime(totalMins) {
    const m = ((Math.round(totalMins) % 1440) + 1440) % 1440;
    return String(Math.floor(m / 60)).padStart(2, "0") + ":" + String(m % 60).padStart(2, "0");
  }

  function flights(opts) {
    const { fromId, destId, outDate, travelers, style } = opts;
    const from = airport(fromId), d = dest(destId);
    const pool = ["Royal Air Maroc","Air France","Emirates","Qatar Airways","Turkish Airlines","Lufthansa","Iberia","KLM","Delta","ANA","Qantas","LATAM"];
    const h = hash(fromId + destId + (outDate || ""));
    const baseHrs = flightHours(fromId, d);
    const basePrice = flightUSD(fromId, destId);
    const variants = [
      { mult: 1.0, stops: 1, tag: "Most flexible", dh: 0.3, dep: 8 * 60 + 35 },
      { mult: 0.86, stops: 2, tag: "Best value", dh: 0.7, dep: 6 * 60 + 15 },
      { mult: 1.28, stops: 0, tag: "Fastest", dh: -0.7, dep: 11 * 60 + 45 }
    ];
    const out = variants.map((v, i) => {
      const durationHrs = Math.max(0.5, roundHalf(baseHrs + v.dh));
      return {
        id: "f" + (i + 1),
        airline: pool[(h + i * 3) % pool.length],
        fromCode: from.code, toCode: d.airportCode,
        depart: fmtTime(v.dep),
        arrive: fmtTime(v.dep + durationHrs * 60 + 60), // +1h plausible tz offset
        durationHrs, stops: v.stops,
        priceUSD: round5(basePrice * v.mult),
        pricePerPersonUSD: round5(basePrice * v.mult),
        travelers: travelers || 1, style: style || "standard",
        tag: v.tag
      };
    });
    out.sort((a, b) => a.priceUSD - b.priceUSD);
    out.forEach((f, i) => f.id = "f" + (i + 1));
    return out;
  }

  function itinerary(destId, days, interests) {
    const d = dest(destId);
    const wants = interests && interests.length ? interests : [];
    const preferred = d.activities.filter(a => wants.includes(a.cat));
    const rest = d.activities.filter(a => !wants.includes(a.cat));
    const pool = preferred.concat(rest);
    let cursor = 0;
    const used = new Set();
    const nextAct = () => {
      for (let k = 0; k < pool.length; k++) {
        const a = pool[(cursor + k) % pool.length];
        if (!used.has(a.name)) { used.add(a.name); cursor = (cursor + k + 1) % pool.length; return a; }
      }
      const a = pool[cursor % pool.length]; cursor++; return a; // pool exhausted (very long trip): cycle
    };
    const themes = ["Discovery","Deeper","Highlights","Off the beaten path","Local life","Grand finale"];
    const slots = ["Morning","Afternoon","Evening"];
    const mk = (n, k, slot, name, dur, loc, costUSD, desc, cat) =>
      ({ id: destId + "-d" + n + "-" + k, slot, name, dur, loc, costUSD, desc, cat });
    const result = [];
    for (let n = 1; n <= days; n++) {
      const items = [];
      if (n === 1 && days > 1) {
        items.push(mk(n, 1, "Arrival", "Airport transfer to hotel", 1, d.city + " airport (" + d.airportCode + ")", 20, "Pre-arranged transfer, meet & greet on arrival.", "arrival"));
        items.push(mk(n, 2, "Afternoon", "Hotel check-in & settle in", 1, d.city, 0, "Check in, freshen up and get your bearings.", "arrival"));
        const a = nextAct();
        items.push(mk(n, 3, "Afternoon", a.name, a.dur, a.loc, a.costUSD, a.desc, a.cat));
        const r = d.restaurants[0];
        items.push(mk(n, 4, "Evening", "Dinner at " + r.name, 1.5, d.city, r.price * 18, r.note, "food"));
        result.push({ day: n, theme: "Arrival", items });
      } else if (n === days && days > 1) {
        items.push(mk(n, 1, "Morning", "Breakfast & free morning", 2, d.city, 10, "Slow start, last-minute souvenirs and packing.", "relaxation"));
        if (days > 2) { const a = nextAct(); items.push(mk(n, 2, "Afternoon", a.name, a.dur, a.loc, a.costUSD, a.desc, a.cat)); }
        items.push(mk(n, items.length + 1, "Departure", "Airport transfer & departure", 1, d.city + " airport (" + d.airportCode + ")", 20, "Transfer to the airport for your flight home.", "arrival"));
        result.push({ day: n, theme: "Departure", items });
      } else {
        const theme = days === 1 ? "Highlights" : themes[(n - 2) % themes.length];
        for (let s = 0; s < 3; s++) {
          const a = nextAct();
          items.push(mk(n, s + 1, slots[s], a.name, a.dur, a.loc, a.costUSD, a.desc, a.cat));
        }
        const r = d.restaurants[(n - 1) % d.restaurants.length];
        items.push(mk(n, 4, "Evening", "Meal at " + r.name, 1.5, d.city, r.price * 18, r.note + " (" + r.cuisine + ")", "food"));
        result.push({ day: n, theme, items });
      }
    }
    return result;
  }

  function explore(opts) {
    const { fromId, budgetUSD, days, travelers, rooms, style } = opts;
    const flexPct = opts.flexPct || 0;
    const from = airport(fromId);
    const limit = budgetUSD * (1 + flexPct);
    const out = [];
    for (const d of DESTINATIONS) {
      if (d.city === from.city) continue;
      const est = estimate({ fromId, destId: d.id, days, travelers, rooms, style });
      const totalUSD = est.totalUSD;
      if (totalUSD > limit) continue;
      const remainingUSD = r2(budgetUSD - totalUSD);
      const usedPct = r2(totalUSD / budgetUSD * 100);
      let fit;
      if (usedPct <= 75) fit = "Comfortable fit";
      else if (usedPct <= 95) fit = "Fits your budget";
      else if (usedPct <= 100 + flexPct * 100) fit = "Tight fit";
      else fit = "Slightly over";
      out.push({ dest: d, est, totalUSD, remainingUSD, usedPct, fit });
    }
    // Sort by usedPct descending: closest (fullest) use of the budget first = best value for the money.
    out.sort((a, b) => b.usedPct - a.usedPct);
    return out;
  }

  return { STYLE_MULT, convert, flightUSD, flightHours, estimate, flights, itinerary, explore };
})();
