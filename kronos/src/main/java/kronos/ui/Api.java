package kronos.ui;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

public final class Api {
    public static final String OPEN_CASE = "kronos:open-case";
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    public String base;
    public String token;
    public String userId;
    public String username;
    public String homePlanet;
    public String openCaseId;

    public Api(String base) {
        this.base = base;
    }

    public Map<String, String> login(String name, String password) throws Exception {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Username is required");
        }
        if (password == null || password.isEmpty()) {
            throw new IllegalArgumentException("Password is required");
        }
        String body = post("/api/login", "{\"username\":\"" + esc(name.trim()) + "\",\"password\":\"" + esc(password) + "\"}", false);
        token = field(body, "token");
        userId = field(body, "user_id");
        username = field(body, "username");
        homePlanet = field(body, "home_planet");
        return session();
    }

    public void register(String name, String password, String planet) throws Exception {
        if (name == null || name.trim().length() < 3) {
            throw new IllegalArgumentException("Username must be at least 3 characters");
        }
        if (password == null || password.length() < 8) {
            throw new IllegalArgumentException("Password must be at least 8 characters");
        }
        post("/api/register", "{\"username\":\"" + esc(name.trim()) + "\",\"password\":\"" + esc(password) + "\",\"home_planet\":\"" + esc(planet) + "\"}", false);
    }

    public String search(String query) throws Exception {
        return get("/api/users/search?q=" + URLEncoder.encode(query, StandardCharsets.UTF_8));
    }

    public String transfer(String receiverUsername, double amount, String planet) throws Exception {
        if (receiverUsername == null || receiverUsername.isBlank()) {
            throw new IllegalArgumentException("Please select a recipient");
        }
        if (amount <= 0) {
            throw new IllegalArgumentException("Please enter a valid amount");
        }
        return post("/api/transfer", "{\"receiver_username\":\"" + esc(receiverUsername) + "\",\"amount\":" + amount + ",\"currency_id\":\"" + PlanetCurrency.currencyId(planet) + "\"}", true);
    }

    public String history() throws Exception {
        return get("/api/user/me/transactions");
    }

    public String me() throws Exception {
        return get("/api/me");
    }

    public boolean analyst() throws Exception {
        return me().contains("\"is_analyst\":true");
    }

    public String queue() throws Exception { return get("/api/fraud/queue"); }
    public String stats() throws Exception { return get("/api/fraud/stats"); }
    public String model() throws Exception { return get("/api/fraud/model"); }
    public String caseDetail(String txId) throws Exception { return get("/api/fraud/case/" + txId); }
    public String release(String txId, String note) throws Exception { return post("/api/fraud/" + txId + "/release", "{\"note\":\"" + esc(note) + "\"}", true); }
    public String block(String txId, String note) throws Exception { return post("/api/fraud/" + txId + "/block", "{\"note\":\"" + esc(note) + "\"}", true); }
    public String simSeed(int n) throws Exception { return post("/api/sim/seed", "{\"n\":" + n + "}", true); }
    public String simStart(String body) throws Exception { return post("/api/sim/start", body, true); }
    public String simStop() throws Exception { return post("/api/sim/stop", "", true); }
    public String simStatus() throws Exception { return get("/api/sim/status"); }

    public void openCase(String txId) {
        openCaseId = txId;
    }

    public Map<String, String> session() {
        Map<String, String> row = new LinkedHashMap<>();
        row.put("token", token);
        row.put("user_id", userId);
        row.put("username", username);
        row.put("home_planet", homePlanet);
        return row;
    }

    private String get(String path) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + path)).GET();
        auth(b);
        return send(b);
    }

    private String post(String path, String json, boolean withAuth) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json));
        if (withAuth) {
            auth(b);
        }
        return send(b);
    }

    private void auth(HttpRequest.Builder b) {
        if (token != null && !token.isBlank()) {
            b.header("Authorization", "Bearer " + token);
        }
    }

    private String send(HttpRequest.Builder b) throws Exception {
        HttpResponse<String> res = HTTP.send(b.build(), HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() >= 400) {
            String err = field(res.body(), "error");
            throw new IllegalStateException(err == null ? "Request failed (" + res.statusCode() + ")" : err);
        }
        return res.body();
    }

    static String field(String json, String key) {
        if (json == null) {
            return null;
        }
        var m = java.util.regex.Pattern.compile("\"" + key + "\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
        return m.find() ? m.group(1) : null;
    }

    private static String esc(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
