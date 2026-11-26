package kronos.ml;

import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Service {
    private static final Scorer SCORER = new Scorer();

    private Service() {}

    public static void main(String[] args) throws IOException {
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8000"));
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/health", ex -> {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("status", "ok");
            body.put("model_version", SCORER.version);
            body.put("scored", SCORER.scored);
            send(ex, 200, Json.write(body));
        });
        server.createContext("/model", ex -> send(ex, 200, "{\"version\":\"" + SCORER.version + "\",\"language\":\"Java\"}"));
        server.createContext("/scenarios", ex -> send(ex, 200, Json.write(new LinkedHashMap<>(Scorer.SCENARIOS))));
        server.createContext("/score", ex -> {
            String raw = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if ("/score/batch".equals(ex.getRequestURI().getPath())) {
                send(ex, 200, Json.write(batch(raw)));
            } else {
                send(ex, 200, Json.write(SCORER.score(one(raw))));
            }
        });
        server.createContext("/sim/plan", ex -> {
            String raw = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String scenario = str(raw, "scenario");
            Double n = num(raw, "n");
            Double rate = num(raw, "fraud_rate");
            Double seed = num(raw, "seed");
            try {
                send(ex, 200, Json.write(SCORER.plan(scenario == null ? "mixed_attack" : scenario, n == null ? 100 : n.intValue(), rate, seed == null ? System.currentTimeMillis() : seed.longValue())));
            } catch (IllegalStateException e) {
                send(ex, 409, "{\"error\":\"" + e.getMessage() + "\"}");
            }
        });
        server.createContext("/sim/reset", ex -> {
            SCORER.reset();
            send(ex, 200, "{\"status\":\"ok\"}");
        });
        server.createContext("/warmup", ex -> {
            String raw = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            List<String> ids = all(raw, "id");
            List<String> names = all(raw, "username");
            List<String> homes = all(raw, "home_planet");
            if (ids.size() < 20) {
                send(ex, 400, "{\"error\":\"need at least 20 bot users\"}");
                return;
            }
            SCORER.profiles = Profiles.make(new java.util.Random(7), ids.size(), System.currentTimeMillis() / 1000.0, 30, ids, names, homes);
            SCORER.simClock = System.currentTimeMillis() / 1000.0;
            send(ex, 200, "{\"bots\":" + ids.size() + ",\"dormant\":0}");
        });
        server.start();
    }

    private static List<Map<String, Object>> batch(String raw) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (String part : raw.split("\\},\\s*\\{")) {
            out.add(SCORER.score(one(part)));
        }
        return out;
    }

    private static Map<String, Object> one(String raw) {
        Map<String, Object> req = new LinkedHashMap<>();
        putStr(req, raw, "tx_id");
        putStr(req, raw, "sender_id");
        putStr(req, raw, "receiver_id");
        putStr(req, raw, "currency");
        putStr(req, raw, "origin_planet");
        putStr(req, raw, "destination_planet");
        putStr(req, raw, "timestamp");
        putStr(req, raw, "sender_created_at");
        putStr(req, raw, "receiver_created_at");
        Double amount = num(raw, "amount");
        Double balance = num(raw, "sender_balance");
        req.put("amount", amount == null ? 0 : amount);
        if (balance != null) {
            req.put("sender_balance", balance);
        }
        return req;
    }

    private static void putStr(Map<String, Object> req, String raw, String key) {
        String v = str(raw, key);
        if (v != null) {
            req.put(key, v);
        }
    }

    static String str(String json, String key) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
        return m.find() ? m.group(1) : null;
    }

    static Double num(String json, String key) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*(-?[0-9.]+)").matcher(json);
        return m.find() ? Double.parseDouble(m.group(1)) : null;
    }

    static List<String> all(String json, String key) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
        List<String> out = new ArrayList<>();
        while (m.find()) {
            out.add(m.group(1));
        }
        return out;
    }

    private static void send(com.sun.net.httpserver.HttpExchange ex, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }
}
