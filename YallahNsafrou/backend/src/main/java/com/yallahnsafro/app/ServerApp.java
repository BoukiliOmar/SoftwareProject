package com.yallahnsafro.app;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.yallahnsafro.auth.AuthException;
import com.yallahnsafro.auth.AuthService;
import com.yallahnsafro.auth.InMemoryAuthStore;
import com.yallahnsafro.auth.PasswordHasher;
import com.yallahnsafro.auth.Permission;
import com.yallahnsafro.auth.User;
import com.yallahnsafro.cache.InMemoryProviderCache;
import com.yallahnsafro.cache.ProviderCache;
import com.yallahnsafro.db.Database;
import com.yallahnsafro.db.JdbcAuthStore;
import com.yallahnsafro.db.JdbcProviderCache;
import com.yallahnsafro.web.AuthApi;
import com.yallahnsafro.web.WebSecurity;
import com.yallahnsafro.model.FlightOption;
import com.yallahnsafro.model.HotelOption;
import com.yallahnsafro.model.PriceInfo;
import com.yallahnsafro.provider.FlightProvider;
import com.yallahnsafro.provider.HotelProvider;
import com.yallahnsafro.provider.HttpTransport;
import com.yallahnsafro.provider.JdkHttpTransport;
import com.yallahnsafro.provider.ProviderException;
import com.yallahnsafro.provider.SearchCriteria;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The web entry point: ONE process that serves the frontend (static files from the
 * project root) and the JSON API the frontend calls:
 *
 *   GET /api/health   → { live, flightsLive, hotelsLive, flightsStatus, hotelsStatus, signedIn,
 *                         backend:"java", providers:{…} }
 *   GET /api/flights?origin=CMN&destination=CDG&departureDate=YYYY-MM-DD
 *                    &returnDate=YYYY-MM-DD&adults=1&currency=USD&destCity=Paris&destCountry=FR
 *   GET /api/hotels?city=Paris&countryCode=FR&origin=CMN&destination=CDG
 *                    &checkIn=YYYY-MM-DD&checkOut=YYYY-MM-DD&adults=1&currency=USD[&lat=..&lng=..]
 *
 * Live data comes from the providers built by {@link ProviderConfig}:
 * Duffel for flights, LiteAPI for hotels. Keys are read from the environment
 * (or backend/.env — see backend/.env.example for exactly where they go) and
 * NEVER reach the browser: the frontend only talks to these endpoints.
 *
 * Contract with the frontend (js/api.js): when a provider is not configured,
 * fails, or returns nothing, the endpoint answers HTTP 200 with
 * { live:false, reason:"KEY_REJECTED|TIMEOUT|NO_RESULTS|…", error:"…" } and the UI
 * falls back to its clearly-labeled demo data AND shows the error text. The raw
 * provider message is added as "detail" only in development or for ADMIN users.
 * When it answers { live:true, … }, prices are real provider prices.
 *
 * Run it with:  cd backend && mvn exec:java     (or: mvn test first)
 */
public class ServerApp {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HH:mm");

    /** How long fetched provider results are reused. Duffel offers expire quickly, hotel rates less so. */
    static final Duration FLIGHT_CACHE_TTL = Duration.ofMinutes(10);
    static final Duration HOTEL_CACHE_TTL = Duration.ofMinutes(30);

    private final Path frontendRoot;
    private final FlightProvider flights; // null = not configured
    private final HotelProvider hotels;   // null = not configured
    private final AuthService auth;
    private final AuthApi authApi;
    private final WebSecurity web;
    private final ProviderCache cache;
    private final Clock clock;
    /** Show raw provider error text ("detail") to everyone — development only. ADMINs always see it. */
    private volatile boolean exposeDetails = false;
    /** Result of the startup key check: not_configured, checking, ok, key_rejected, unverified. */
    private volatile String flightsStatus;
    private volatile String hotelsStatus;

    public ServerApp(Path frontendRoot, FlightProvider flights, HotelProvider hotels,
                     AuthService auth, WebSecurity web, ProviderCache cache, Clock clock) {
        this.frontendRoot = frontendRoot.toAbsolutePath().normalize();
        this.flights = flights;
        this.hotels = hotels;
        this.auth = auth;
        this.web = web;
        this.cache = cache;
        this.clock = clock;
        this.authApi = new AuthApi(auth, web, clock);
        this.flightsStatus = flights == null ? "not_configured" : "checking";
        this.hotelsStatus = hotels == null ? "not_configured" : "checking";
    }

    void setExposeDetails(boolean expose) { this.exposeDetails = expose; }

    /**
     * Calls each configured provider once with a cheap request, so a wrong key is reported in the
     * console at startup instead of silently producing demo data later. Runs in the background.
     */
    void checkProviderKeys() {
        if (flights != null) flightsStatus = keyCheck("Flights (Duffel)", "DUFFEL_ACCESS_TOKEN", flights::checkKey);
        if (hotels != null) hotelsStatus = keyCheck("Hotels (LiteAPI)", "LITEAPI_API_KEY", hotels::checkKey);
    }

    private interface KeyCheck { void run() throws ProviderException; }

    private static String keyCheck(String label, String envName, KeyCheck check) {
        try {
            check.run();
            System.out.println(label + ": key accepted — LIVE prices on.");
            return "ok";
        } catch (ProviderException e) {
            if (e.reason() == ProviderException.Reason.KEY_REJECTED) {
                System.err.println(label + ": the provider REJECTED " + envName + " (" + e.getMessage()
                        + "). Live prices are OFF for this category — fix the key in backend/.env and restart.");
                return "key_rejected";
            }
            System.err.println(label + ": could not verify the key (" + e.reason() + ": " + e.getMessage()
                    + "). Live search stays on and will retry on each search.");
            return "unverified";
        }
    }

    boolean flightsUsable() { return flights != null && !"key_rejected".equals(flightsStatus); }
    boolean hotelsUsable() { return hotels != null && !"key_rejected".equals(hotelsStatus); }

    public static void main(String[] args) throws IOException {
        Map<String, String> env = loadEnv();
        Path userDir = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        Path backendDir = userDir.getFileName() != null && userDir.getFileName().toString().equals("backend")
                ? userDir : userDir.resolve("backend");
        Path frontendRoot = env.containsKey("FRONTEND_DIR") ? Path.of(env.get("FRONTEND_DIR"))
                : (backendDir.equals(userDir) ? userDir.getParent() : userDir);

        HttpTransport http = ProviderConfig.httpTransport();
        Clock clock = Clock.systemUTC();
        boolean production = "production".equalsIgnoreCase(env.getOrDefault("APP_ENV", "").trim());

        // ── storage: PostgreSQL when DATABASE_URL is set, otherwise memory (development only) ──
        Database db = Database.fromEnv(env);
        if (db == null && production)
            throw new IllegalStateException("APP_ENV=production requires DATABASE_URL (see backend/.env.example).");
        com.yallahnsafro.auth.UserRepository users;
        com.yallahnsafro.auth.SessionRepository sessions;
        com.yallahnsafro.auth.AuditLog audit;
        ProviderCache cache;
        if (db != null) {
            JdbcAuthStore store = new JdbcAuthStore(db.dataSource());
            users = store; sessions = store; audit = store;
            cache = new JdbcProviderCache(db.dataSource());
        } else {
            InMemoryAuthStore store = new InMemoryAuthStore();
            users = store; sessions = store; audit = store;
            cache = new InMemoryProviderCache();
        }
        WebSecurity.Config webCfg = WebSecurity.Config.fromEnv(env);
        if (production && !webCfg.secureCookies())
            throw new IllegalStateException("COOKIE_SECURE=false is not allowed with APP_ENV=production.");
        AuthService auth = new AuthService(users, sessions, audit, new PasswordHasher(), clock);
        if (auth.bootstrapAdmin(env.get("ADMIN_EMAIL")))
            System.out.println("ADMIN_EMAIL: " + env.get("ADMIN_EMAIL") + " is now an ADMIN.");

        ServerApp app = new ServerApp(frontendRoot,
                ProviderConfig.flightProvider(env, http, clock),
                ProviderConfig.hotelProvider(env, http, clock),
                auth, new WebSecurity(webCfg), cache, clock);
        app.setExposeDetails(!production);

        // Housekeeping: drop expired sessions and cache rows every hour.
        var housekeeping = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "housekeeping");
            t.setDaemon(true);
            return t;
        });
        housekeeping.scheduleAtFixedRate(() -> {
            try { auth.purgeExpiredSessions(); cache.purgeExpired(clock.instant()); }
            catch (RuntimeException e) { System.err.println("[housekeeping] " + e.getMessage()); }
        }, 1, 60, java.util.concurrent.TimeUnit.MINUTES);

        int port = parseInt(env.getOrDefault("PORT", "8000"), 8000);
        String bind = env.getOrDefault("BIND_ADDRESS", production ? "0.0.0.0" : "127.0.0.1");
        HttpServer server = HttpServer.create(new InetSocketAddress(bind, port), 0);
        server.createContext("/api/", app::handleApi);
        server.createContext("/", app::handleStatic);
        server.setExecutor(java.util.concurrent.Executors.newFixedThreadPool(32));
        server.start();
        System.out.println("Yallah Nsafro (Java backend + frontend) running at http://localhost:" + port);
        System.out.println("Frontend folder: " + frontendRoot);
        System.out.println("Flights (Duffel):  " + ProviderConfig.keyStatus(env, ProviderConfig.DUFFEL_ENV));
        System.out.println("Hotels (LiteAPI):  " + ProviderConfig.keyStatus(env, ProviderConfig.LITEAPI_ENV));
        System.out.println("Database:          " + (db != null ? "PostgreSQL (DATABASE_URL)" : "IN MEMORY — accounts are lost on restart. Set DATABASE_URL (see backend/.env.example)."));
        System.out.println("Cookies:           " + (webCfg.secureCookies() ? "Secure (HTTPS or localhost)" : "NOT Secure — COOKIE_SECURE=false, local testing only"));
        System.out.println("Live prices need a signed-in account: create one on the site, then plan a trip.");
        Thread keyCheck = new Thread(app::checkProviderKeys, "provider-key-check");
        keyCheck.setDaemon(true);
        keyCheck.start();
    }

    /* ---------- env: backend/.env file first, real environment wins ---------- */
    private static Map<String, String> loadEnv() {
        Map<String, String> env = new HashMap<>();
        Path userDir = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        Path dotEnv = userDir.resolve(".env");
        if (!Files.exists(dotEnv)) dotEnv = userDir.resolve("backend").resolve(".env");
        try {
            for (String line : Files.readAllLines(dotEnv, StandardCharsets.UTF_8)) {
                String t = line.trim();
                if (t.isEmpty() || t.startsWith("#")) continue;
                int i = t.indexOf('=');
                if (i < 1) continue;
                String v = t.substring(i + 1).trim();
                if ((v.startsWith("\"") && v.endsWith("\"")) || (v.startsWith("'") && v.endsWith("'"))) v = v.substring(1, v.length() - 1);
                env.put(t.substring(0, i).trim(), v);
            }
        } catch (IOException ignored) { /* no .env file — live mode simply stays off */ }
        env.putAll(System.getenv());
        return env;
    }

    /* ---------- API ---------- */
    /**
     * Every API request passes through here: security headers → CSRF check for state-changing methods →
     * session lookup → route. Live searches need the SEARCH_LIVE permission (any logged-in account), so
     * anonymous visitors and other websites cannot spend our Duffel / LiteAPI quota.
     */
    void handleApi(HttpExchange ex) throws IOException {
        web.applyHeaders(ex);
        User user = null;
        try {
            String method = ex.getRequestMethod().toUpperCase(java.util.Locale.ROOT);
            String path = ex.getRequestURI().getPath();
            boolean readOnly = method.equals("GET") || method.equals("HEAD");
            if (!readOnly) web.checkSameOrigin(ex);
            user = auth.authenticate(web.sessionToken(ex)).orElse(null);
            Map<String, String> q = queryParams(ex.getRequestURI().getRawQuery());
            switch (path) {
                case "/api/health" -> { requireGet(method); sendJson(ex, health(user)); }
                case "/api/flights" -> {
                    requireGet(method);
                    AuthService.require(user, Permission.SEARCH_LIVE);
                    final User u = user;
                    sendJson(ex, cached("flights", "duffel", q, FLIGHT_CACHE_TTL, () -> flights(q, u)));
                }
                case "/api/hotels" -> {
                    requireGet(method);
                    AuthService.require(user, Permission.SEARCH_LIVE);
                    final User u = user;
                    sendJson(ex, cached("hotels", "liteapi", q, HOTEL_CACHE_TTL, () -> hotels(q, u)));
                }
                default -> {
                    if (!authApi.handle(ex, method, path, user)) {
                        ObjectNode n = notLive("Unknown API endpoint.");
                        WebSecurity.sendJson(ex, 404, n);
                    }
                }
            }
        } catch (AuthException e) {
            ObjectNode n = notLive(e.getMessage());
            if (e.status() == 401) n.put("authRequired", true);
            if (e.status() == 401 && user == null && web.sessionToken(ex) != null) web.clearSessionCookie(ex); // stale cookie
            WebSecurity.sendJson(ex, e.status(), n);
        } catch (RuntimeException e) {
            // Never leak internals (SQL, stack traces) to the browser.
            System.err.println("[api] " + ex.getRequestMethod() + " " + ex.getRequestURI().getPath() + " failed: " + e);
            WebSecurity.sendJson(ex, 500, notLive("Something went wrong on our side. Please try again."));
        }
    }

    private static void requireGet(String method) {
        if (!method.equals("GET") && !method.equals("HEAD")) throw new AuthException(405, "Method not allowed.");
    }

    /**
     * Serves a live search from the provider_cache table when an identical search ran recently; otherwise
     * calls the provider and stores a successful (live) answer. Failures are never cached.
     */
    private ObjectNode cached(String kind, String provider, Map<String, String> q, Duration ttl,
                              java.util.function.Supplier<ObjectNode> fetch) {
        ObjectNode request = JSON.createObjectNode();
        new java.util.TreeMap<>(q).forEach((k, v) -> request.put(k, v.trim()));
        String key = PasswordHasher.sha256Hex(kind + "|" + request);
        java.time.Instant now = clock.instant();
        var hit = cache.get(key, now);
        if (hit.isPresent()) {
            try {
                ObjectNode n = (ObjectNode) JSON.readTree(hit.get());
                n.put("cached", true);
                return n;
            } catch (IOException | ClassCastException ignored) { /* corrupt row — refetch */ }
        }
        ObjectNode fresh = fetch.get();
        if (fresh.path("live").asBoolean(false)) {
            fresh.put("fetchedAt", now.toString());
            cache.put(key, provider, kind, request.toString(), fresh.toString(), now, now.plus(ttl));
        }
        return fresh;
    }

    private ObjectNode health(User user) {
        ObjectNode n = JSON.createObjectNode();
        n.put("live", flightsUsable() || hotelsUsable());
        n.put("flightsLive", flightsUsable());
        n.put("hotelsLive", hotelsUsable());
        n.put("flightsStatus", flightsStatus);
        n.put("hotelsStatus", hotelsStatus);
        n.put("signedIn", user != null);
        n.put("backend", "java");
        ObjectNode p = n.putObject("providers");
        p.put("flights", "Duffel");
        p.put("hotels", "LiteAPI");
        return n;
    }

    ObjectNode flights(Map<String, String> q, User user) {
        if (flights == null) return notLive("NOT_CONFIGURED", "Live flight prices are not set up on this server (DUFFEL_ACCESS_TOKEN in backend/.env).");
        if (!flightsUsable()) return notLive("KEY_REJECTED", "Duffel rejected the server's DUFFEL_ACCESS_TOKEN — fix it in backend/.env and restart.");
        try {
            SearchCriteria c = criteria(q, q.getOrDefault("departureDate", ""), q.get("returnDate"));
            List<FlightOption> results = flights.searchFlights(c);
            if (results.isEmpty()) return notLive("NO_RESULTS", "Duffel found no live flights for this trip.");
            ArrayNode arr = JSON.createArrayNode();
            for (FlightOption f : results) {
                PriceInfo price = f.getPrice();
                if (price == null) continue;
                BigDecimal total = price.getAmount();
                if ("PER_PERSON".equals(price.getUnit().name())) total = total.multiply(BigDecimal.valueOf(c.travelers()));
                ObjectNode n = arr.addObject();
                n.put("airline", f.getAirline() != null ? f.getAirline() : f.getName());
                n.put("from", f.getOrigin());
                n.put("to", f.getDestination());
                n.put("departTime", f.getDepartureAt() != null ? f.getDepartureAt().format(HHMM) : "");
                n.put("arriveTime", f.getArrivalAt() != null ? f.getArrivalAt().format(HHMM) : "");
                n.put("duration", minutesToText(f.durationMinutes()));
                n.put("stops", f.getStops());
                n.put("price", total.doubleValue()); // total for ALL travelers — js/api.js divides per person
                n.put("currency", price.getCurrency());
                n.put("label", price.displayLabel());
            }
            if (arr.isEmpty()) return notLive("NO_RESULTS", "No priced flight offers for this route and these dates.");
            ObjectNode n = JSON.createObjectNode();
            n.put("live", true);
            n.put("source", "duffel");
            n.set("flights", arr);
            return n;
        } catch (ProviderException e) {
            return providerFailure("Duffel", "flights", e, user);
        } catch (IllegalArgumentException | java.time.DateTimeException e) {
            return notLive("BAD_REQUEST", "Can't search flights: " + e.getMessage());
        }
    }

    ObjectNode hotels(Map<String, String> q, User user) {
        if (hotels == null) return notLive("NOT_CONFIGURED", "Live hotel prices are not set up on this server (LITEAPI_API_KEY in backend/.env).");
        if (!hotelsUsable()) return notLive("KEY_REJECTED", "LiteAPI rejected the server's LITEAPI_API_KEY — fix it in backend/.env and restart.");
        try {
            Map<String, String> qq = new HashMap<>(q);
            qq.putIfAbsent("destCity", q.getOrDefault("city", ""));
            qq.putIfAbsent("destCountry", q.getOrDefault("countryCode", ""));
            SearchCriteria c = criteria(qq, q.getOrDefault("checkIn", ""), q.get("checkOut"));
            List<HotelOption> results = hotels.searchHotels(c);
            if (results.isEmpty()) return notLive("NO_RESULTS", "LiteAPI found no live hotels for this trip.");
            int nights = c.nights();
            ArrayNode arr = JSON.createArrayNode();
            for (HotelOption h : results) {
                PriceInfo price = h.getPrice();
                if (price == null) continue;
                double perNight = price.getAmount().doubleValue();
                ObjectNode n = arr.addObject();
                n.put("name", h.getName());
                n.put("area", h.getLocation() != null ? h.getLocation() : c.destinationCity());
                if (h.getStarRating() != null) n.put("rating", h.getStarRating().doubleValue()); else n.putNull("rating");
                n.put("pricePerNight", Math.round(perNight * 100.0) / 100.0);
                n.put("total", Math.round(perNight * nights * 100.0) / 100.0);
                n.set("amenities", JSON.createArrayNode()); // LiteAPI rates carry no amenities here; UI merges local ones
                n.putNull("img");                            // UI keeps the local dataset photo for this destination
                n.put("label", price.displayLabel());
            }
            if (arr.isEmpty()) return notLive("NO_RESULTS", "No priced hotel offers for these dates.");
            ObjectNode n = JSON.createObjectNode();
            n.put("live", true);
            n.put("source", "liteapi");
            n.set("hotels", arr);
            return n;
        } catch (ProviderException e) {
            return providerFailure("LiteAPI", "hotels", e, user);
        } catch (IllegalArgumentException | java.time.DateTimeException e) {
            return notLive("BAD_REQUEST", "Can't search hotels: " + e.getMessage());
        }
    }

    /**
     * Turns a provider failure into a short message the user can act on. The raw provider text is
     * always logged on the server, and sent as "detail" only in development or to ADMIN users.
     */
    private ObjectNode providerFailure(String provider, String what, ProviderException e, User user) {
        System.err.println("[" + provider + "] " + what + " search failed (" + e.reason() + "): " + e.getMessage());
        String message = switch (e.reason()) {
            case KEY_REJECTED -> provider + " rejected the server's API key — live " + what + " are off until it is fixed in backend/.env.";
            case RATE_LIMITED -> provider + " is limiting requests right now (free quota). Try again in a minute.";
            case TIMEOUT -> provider + " took too long to answer. Try again.";
            case UNREACHABLE -> "The server could not reach " + provider + " (network or firewall).";
            case BAD_REQUEST -> provider + " could not search this trip (check the airports and dates).";
            case NO_RESULTS -> provider + " found no live " + what + " for this trip.";
            case OTHER -> provider + " had a problem answering. Try again.";
        };
        if (e.reason() == ProviderException.Reason.KEY_REJECTED) {
            if ("flights".equals(what)) flightsStatus = "key_rejected"; else hotelsStatus = "key_rejected";
        }
        ObjectNode n = notLive(e.reason().name(), message);
        if (exposeDetails || (user != null && user.can(Permission.AUDIT_READ))) n.put("detail", String.valueOf(e.getMessage()));
        return n;
    }

    /** Builds SearchCriteria from the shared query params of /api/flights and /api/hotels. */
    private static SearchCriteria criteria(Map<String, String> q, String start, String end) {
        String origin = q.getOrDefault("origin", "");
        String destination = q.getOrDefault("destination", "");
        String city = q.getOrDefault("destCity", "");
        String country = q.getOrDefault("destCountry", "");
        if (city.isBlank()) city = destination;
        LocalDate startDate = LocalDate.parse(start);
        LocalDate endDate = (end == null || end.isBlank()) ? startDate : LocalDate.parse(end);
        int adults = Math.max(1, parseInt(q.getOrDefault("adults", "1"), 1));
        String currency = q.getOrDefault("currency", "USD");
        String nationality = q.getOrDefault("nationality", country);
        Double lat = parseCoordinate(q.get("lat")), lng = parseCoordinate(q.get("lng"));
        if (lat == null || lng == null) { lat = null; lng = null; }
        return new SearchCriteria(origin, destination, city, country, startDate, endDate, adults, currency, nationality, lat, lng);
    }

    private static Double parseCoordinate(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            double d = Double.parseDouble(s.trim());
            return Double.isFinite(d) ? d : null;
        } catch (NumberFormatException e) { return null; }
    }

    private static ObjectNode notLive(String error) { return notLive("OTHER", error); }

    private static ObjectNode notLive(String reason, String error) {
        ObjectNode n = JSON.createObjectNode();
        n.put("live", false);
        n.put("reason", reason);
        n.put("error", error);
        return n;
    }

    private static String minutesToText(int min) {
        if (min <= 0) return "";
        int h = min / 60, m = min % 60;
        return ((h > 0 ? h + "h " : "") + (m > 0 ? m + "m" : "")).trim();
    }

    private static int parseInt(String s, int fallback) {
        try { return Integer.parseInt(s.trim()); } catch (RuntimeException e) { return fallback; }
    }

    private static Map<String, String> queryParams(String rawQuery) {
        Map<String, String> out = new HashMap<>();
        if (rawQuery == null) return out;
        for (String pair : rawQuery.split("&")) {
            int i = pair.indexOf('=');
            if (i < 1) continue;
            out.put(URLDecoder.decode(pair.substring(0, i), StandardCharsets.UTF_8),
                    URLDecoder.decode(pair.substring(i + 1), StandardCharsets.UTF_8));
        }
        return out;
    }

    private void sendJson(HttpExchange ex, ObjectNode body) throws IOException {
        byte[] bytes = JSON.writeValueAsBytes(body);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(bytes); }
    }

    /* ---------- static frontend files ---------- */
    private static final Map<String, String> MIME = Map.ofEntries(
            Map.entry(".html", "text/html; charset=utf-8"), Map.entry(".css", "text/css; charset=utf-8"),
            Map.entry(".js", "text/javascript; charset=utf-8"), Map.entry(".json", "application/json"),
            Map.entry(".png", "image/png"), Map.entry(".jpg", "image/jpeg"), Map.entry(".svg", "image/svg+xml"),
            Map.entry(".ico", "image/x-icon"), Map.entry(".md", "text/markdown; charset=utf-8"));

    void handleStatic(HttpExchange ex) throws IOException {
        web.applyHeaders(ex);
        String method = ex.getRequestMethod().toUpperCase(java.util.Locale.ROOT);
        if (!method.equals("GET") && !method.equals("HEAD")) {
            ex.sendResponseHeaders(405, -1);
            return;
        }
        String rel = ex.getRequestURI().getPath();
        if (rel.equals("/")) rel = "/index.html";
        Path file = frontendRoot.resolve("." + rel).normalize();
        // Never serve the backend folder (holds .env with the API keys), dotfiles (.env, .git) or docs.
        boolean hidden = false;
        for (Path part : frontendRoot.relativize(file.startsWith(frontendRoot) ? file : frontendRoot)) {
            if (part.toString().startsWith(".")) hidden = true;
        }
        if (!file.startsWith(frontendRoot) || file.startsWith(frontendRoot.resolve("backend")) || hidden
                || file.getFileName() == null || file.getFileName().toString().endsWith(".md")) {
            ex.sendResponseHeaders(403, -1);
            return;
        }
        if (!Files.isRegularFile(file)) {
            byte[] msg = "Not found".getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
            ex.sendResponseHeaders(404, msg.length);
            try (OutputStream os = ex.getResponseBody()) { os.write(msg); }
            return;
        }
        String name = file.getFileName().toString();
        int dot = name.lastIndexOf('.');
        String type = MIME.getOrDefault(dot >= 0 ? name.substring(dot).toLowerCase() : "", "application/octet-stream");
        byte[] data = Files.readAllBytes(file);
        ex.getResponseHeaders().set("Content-Type", type);
        ex.sendResponseHeaders(200, data.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(data); }
    }
}
