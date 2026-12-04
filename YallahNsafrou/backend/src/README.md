# Yallah Nsafro — Java backend

The domain model, trip planner, budget calculator and live-data providers for Yallah Nsafro.
Java 17+, built with Maven.

## Run

```bash
cd backend
mvn test          # 81 unit tests
mvn exec:java     # THE WEB SERVER (app/ServerApp): serves the frontend (project root)
                  # + /api/health, /api/flights, /api/hotels, /api/auth/*, /api/admin/*
                  # on http://localhost:8000
```

The frontend is linked to this backend: `js/api.js` calls the three endpoints above;
results first render from the frontend's demo engine, then live Duffel/LiteAPI results
replace them when keys are configured. (`app/App.java` is the older command-line demo —
it plans a 4-day Rabat -> Paris trip in the terminal; ServerApp is the default entry point.)

Without API keys, everything uses **sample/demo data**: every price is labeled `Sample`
(backend) or "Demo data" (frontend). With keys, flights and hotels are live
and labeled `Live · <provider> · <time>`.

## Live data providers (replacing Amadeus)

The Amadeus Self-Service APIs were shut down on 17 July 2026, so the project now uses the two providers below.
There is no open-source API with live flight or hotel prices — fares and room rates only come from airlines,
GDSs and hotel wholesalers — so the realistic choice is providers with a **free, self-serve sandbox**. Kiwi.com
Tequila is invitation-only and Skyscanner needs a partner agreement. Open *data* sets (OpenFlights/OurAirports
for airports, OpenStreetMap for hotel locations) have no prices or availability.

| Category | Provider | Why | Key |
|---|---|---|---|
| Flights | **Duffel** (`api.duffel.com`) | Self-serve sign-up and a free test mode; returns real offer structures. Searching is free; Duffel charges per booking, and the MVP books nothing. | `DUFFEL_ACCESS_TOKEN` |
| Hotels | **LiteAPI** by Nuitee (`api.liteapi.travel`) | Free sandbox key, no credit card needed; city search + rates for millions of hotels. | `LITEAPI_API_KEY` |
| Restaurants and activities | Google Places API (New), *not wired yet* | Already chosen in the feasibility report; free monthly quota. | — |
| Anything unavailable | Built-in sample data | FR10 / NFR7: the app still produces a full plan, labeled `Sample`. | none |

### Getting the keys

1. **Duffel**: create an account at duffel.com, open the dashboard in *test mode*, and create an access token
   (it starts with `duffel_test_`). Test mode returns test airline data and costs nothing.
2. **LiteAPI**: create an account at liteapi.travel and copy the *sandbox* API key from the dashboard.
3. Put them in **`backend/.env`** — copy `.env.example` to `.env` in this folder and paste the
values there (the file explains each key). Exporting them as environment variables also works.
**Never commit them or put them in frontend code** (NFR4). In code, they are read in
`app/ProviderConfig.java` (constants `DUFFEL_ENV` / `LITEAPI_ENV`) via `app/ServerApp.java`:

```bash
cp .env.example .env   # then edit .env and paste your two keys
mvn exec:java
```

If a key is missing or a provider fails (timeout, error, no results), that category falls back to sample data and the
API says why: `/api/flights` and `/api/hotels` answer `{ "live": false, "reason": "…", "error": "…" }`, and the Plan page
shows the `error` text. `reason` is one of `NOT_CONFIGURED`, `KEY_REJECTED`, `RATE_LIMITED`, `TIMEOUT`, `UNREACHABLE`,
`BAD_REQUEST`, `NO_RESULTS`, `OTHER`. The provider's raw error is always logged in the server console, and is sent to the
browser as `detail` only in development (not with `APP_ENV=production`) or to ADMIN accounts.

**Startup key check.** Values still holding the `.env.example` placeholder text are ignored (that category stays on demo
data, and the console says so). Real-looking keys are checked once at startup with a free call (Duffel
`GET /air/airlines?limit=1`, LiteAPI `GET /data/currencies`). A rejected key switches that category off and
`/api/health` reports `"flightsStatus": "key_rejected"` (or `hotelsStatus`); a network problem only logs a warning.

**Timeouts.** Each provider call may take up to 35 s (`ProviderConfig.HTTP_TIMEOUT`); Duffel is asked to wait for airlines
for at most 20 s (`supplier_timeout`). The browser waits up to 75 s.

### How the providers are called

- **Duffel**: `POST https://api.duffel.com/air/offer_requests?return_offers=true&supplier_timeout=20000`, headers `Authorization: Bearer <token>`,
  `Duffel-Version: v2`, `Accept-Encoding: gzip`. The request asks for one round trip with one adult passenger per traveler.
  The total is divided by the number of travelers to get a per-person price.
- **LiteAPI**: `GET /v3.0/data/hotels?countryCode=FR&cityName=Paris` gives hotel ids and names (labels in brackets are
  dropped: "Malé (Maldives)" → "Malé"). When the name is a region rather than a city (Bali, Santorini) and nothing comes
  back, it searches 15 km around the destination centre instead (`latitude`/`longitude`/`radius`; the coordinates come from
  `js/data.js`). Hotel searches need no airport codes. Then
  `POST /v3.0/hotels/rates` returns the prices (header `X-API-Key`). Rooms are counted as two adults per room. The cheapest
  room per hotel is kept and converted to a price per night for the whole group.

The parsing of both providers is unit-tested against recorded JSON in `src/test/resources/fixtures`, built from the
providers' official SDK type definitions. **These have not yet been run against the real APIs with real keys.** Do that first
when you get your keys.

Duffel returns prices in the airline's currency. When it differs from the trip currency, `BudgetCalculator` converts
the price with approximate fixed rates (`FixedRateCurrencyConverter`) and labels the result `Estimate` instead of `Live`.

## Database — PostgreSQL (free on Neon)

Accounts, sessions, the security audit trail and the data fetched from Duffel / LiteAPI are stored in
**PostgreSQL**. Recommended free host: **Neon** (1 GB per project, no credit card, scales to zero when idle and
does not pause your project). **Supabase** also works (500 MB, but free projects pause after a week without
traffic). Any PostgreSQL 14+ works, including a local one.

1. Create a Neon project → **Connect** → copy the connection string.
2. Paste it into `backend/.env` as `DATABASE_URL=postgresql://…?sslmode=require`.
3. Start the server. Tables are created automatically from `src/main/resources/db/schema.sql`.

| Table | Contents |
|---|---|
| `app_users` | email, display name, **password hash** (never the password), role, enabled, failed-login counter, lock time |
| `user_sessions` | **SHA-256 of the session token** (never the token itself), owner, expiry, IP, user-agent |
| `audit_events` | sign-ups, logins, failed logins, locks, role changes, enable/disable |
| `provider_cache` | normalized Duffel / LiteAPI responses (JSONB) — flights kept 10 min, hotels 30 min |

Without `DATABASE_URL` the server keeps everything in memory (fine for a quick local try; accounts vanish on
restart, and the startup log says so). `APP_ENV=production` refuses to start without a database.

## Accounts, security and roles

**Who can do what** (checked on the server for every request — hiding buttons in the UI is only cosmetic):

| Role | Can | How you get it |
|---|---|---|
| `TRAVELER` | live flight/hotel search, own account (password, logout) | every sign-up |
| `SUPPORT` | + see the account list, unlock locked accounts | an ADMIN assigns it |
| `ADMIN` | + enable/disable accounts, assign roles, read the audit trail | `ADMIN_EMAIL` at startup, or another ADMIN |

Endpoints check *permissions* (`auth/Permission.java`), and roles are just sets of permissions
(`auth/Role.java`), so adding a role later is a one-line change. An admin can't demote or disable themselves,
so there is always at least one admin.

**First admin:** sign up on the site, put that email in `ADMIN_EMAIL` in `backend/.env`, restart. Then manage
everyone else from **admin.html** (linked from the account menu for SUPPORT/ADMIN).

**What protects the site**

- *Passwords*: PBKDF2-HMAC-SHA256, 600,000 iterations, random 16-byte salt per password (the OWASP setting
  for this algorithm; built into Java, no extra crypto library). Minimum 12 characters, common passwords and
  passwords containing the email are refused. Hashes record their cost, so they are upgraded automatically
  at login if the cost is raised later.
- *Sessions*: 256-bit random token in a cookie that is `HttpOnly` (JavaScript, and so XSS, can't read it),
  `SameSite=Strict` (other sites can't make the browser send it), `Secure` + `__Host-` prefix (HTTPS only).
  Only its SHA-256 is in the database. Expires after 12 h idle and 7 days at most; logout deletes it
  server-side; a password change or a disabled account logs out every device.
- *Brute force*: 20 login attempts / 15 min per IP, 10 per email, 5 sign-ups / hour per IP; the account locks
  for 15 min after 8 wrong passwords in a row (SUPPORT/ADMIN can unlock).
- *No account enumeration*: wrong password, unknown email, locked or disabled account all get the same
  message and take the same time.
- *CSRF*: every POST must come from our own origin (`Origin` header checked, or `PUBLIC_ORIGIN` in production)
  and be JSON; no CORS headers are sent, so other websites can't call or read the API.
- *Headers*: strict Content-Security-Policy (scripts only from this site), `X-Frame-Options: DENY`,
  `nosniff`, `Referrer-Policy`, HSTS when HTTPS.
- *Quota protection*: `/api/flights` and `/api/hotels` require a signed-in account, so anonymous visitors and
  bots can't spend the Duffel / LiteAPI quota. Results are cached in `provider_cache`.
- *SQL injection*: every query uses bind parameters. *Errors*: internals (SQL, stack traces) never reach the
  browser. *Files*: `backend/`, dotfiles and `.md` files are never served.
- The server listens on `127.0.0.1` in development; set `APP_ENV=production` (or `BIND_ADDRESS`) to expose it.

**Going to production** — serve it over HTTPS (any PaaS or a reverse proxy such as Caddy/nginx), and set
`APP_ENV=production`, `PUBLIC_ORIGIN=https://your-domain`, `DATABASE_URL`, and `TRUST_PROXY=true` if behind a
proxy. Not done yet: email verification and password reset by email (needs an email provider), and
two-factor login for ADMIN accounts — both recommended before a public launch.

## Package layout

```
com.yallahnsafro
├── model        TripPlan, TravelPreferences, Itinerary, ItineraryDay, ItineraryItem, BudgetEstimate,
│                PriceInfo (+ PriceProvenance, PricingUnit), TravelOption and its 4 subclasses, OpeningHours
├── provider     FlightProvider, HotelProvider, PlacesProvider interfaces
│                DuffelFlightProvider, LiteApiHotelProvider, SampleDataProvider, SearchCriteria, HTTP transport
├── service      SearchEngine (live + fallback), ItineraryPlanner (rule-based), BudgetCalculator, CurrencyConverter
├── repository   TripPlanRepository, InMemoryTripPlanRepository
├── auth         AuthService (sign-up, login, sessions, admin actions), Role, Permission, User, Session,
│                PasswordHasher, CredentialPolicy, LoginThrottle, repositories + InMemoryAuthStore
├── db           Database (PostgreSQL pool + schema), JdbcAuthStore, JdbcProviderCache
├── cache        ProviderCache (Duffel/LiteAPI results), InMemoryProviderCache
├── web          WebSecurity (headers, cookies, CSRF), AuthApi (/api/auth/*, /api/admin/*)
└── app          ServerApp (web server: frontend + REST API, the default entry point),
│                App (CLI demo), ProviderConfig (reads keys from environment / backend/.env)
```

## Fixes compared with the first version

- `RestaurantOption.isOpenAt` returned `false` whenever opening hours were set. Hours are now parsed
  (`"12:00-15:00,19:00-23:00"`, also ranges past midnight).
- The planner put one option per day in turn (flight on day 1, hotel on day 2, ...). It now creates a real schedule:
  flight + hotel check-in + dinner on day 1, activities and meals on full days, and the return flight on the last day.
  Activities matching the traveler's interests come first, and nothing repeats before every option has been used.
- The budget ignored the number of travelers and hotel nights. Prices now have a unit (`PER_PERSON`, `PER_NIGHT`,
  `PER_GROUP`). The round-trip fare is counted once.
- `PriceInfo.hasValidLabel()` was always true, and `retrievedAt` was set to the creation time. Live prices now require
  their provider and retrieval time. Price ranges were added, and `PriceInfo` is immutable.
- Getters no longer expose the internal lists (`getItems().clear()` used to work).
- Reordering works (`ItineraryDay.moveItem`); positions stay `0..n-1` after add, insert, move and remove (FR4).
- Trip validation gives clear messages (FR11): blank cities, same departure and destination, dates, travelers, 60-day limit,
  and start date in the past. `TripPlan.ofDuration` supports "dates or duration" (FR1).
- Editing the trip or the preferences clears the old itinerary and budget.
- Duplicate `address` fields were removed from the option subclasses (they use `TravelOption.location`).
- A user-entered price on an itinerary item overrides the option's price. It must be labeled `User-entered`.
- Provider links must be `http(s)` URLs (FR8). Each option gets a link to check or book it outside the app.

## Still to do

- Run Duffel and LiteAPI once with real test keys and adjust the parsing if the real responses differ from the fixtures.
- Add a `GooglePlacesProvider` for restaurants and activities.
- Store saved journeys per account in the database (FR7) — they are still in the browser's localStorage.
- Email verification, password reset by email, and two-factor login for ADMIN accounts.
- Replace the fixed currency rates with a live FX source.
