package kronos;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.type.TypeReference;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantReadWriteLock;

final class Bands {
    static final String LOW = "low";
    static final String MEDIUM = "medium";
    static final String HIGH = "high";
    static final String UNSCORED = "unscored";
}

final class ScoreRequest {
    @JsonProperty("tx_id") public String txId;
    @JsonProperty("sender_id") public String senderId;
    @JsonProperty("receiver_id") public String receiverId;
    public double amount;
    public String currency;
    @JsonProperty("origin_planet") public String originPlanet;
    @JsonProperty("destination_planet") public String destinationPlanet;
    public String timestamp;
    @JsonProperty("sender_balance") public double senderBalance;
    @JsonProperty("sender_created_at") public String senderCreatedAt;
    @JsonProperty("receiver_created_at") public String receiverCreatedAt;
}

final class ScoreResult {
    @JsonProperty("tx_id") public String txId;
    public double score;
    @JsonProperty("model_score") public double modelScore;
    @JsonProperty("rule_score") public double ruleScore;
    public String band;
    public List<Reason> reasons;
    @JsonProperty("model_version") public String modelVersion;
    @JsonProperty("latency_ms") public double latencyMs;
}

final class BotUser {
    public String id;
    public String username;
    @JsonProperty("home_planet") public String homePlanet;
}

final class PlanItem {
    public int seq;
    @JsonProperty("sim_time") public String simTime;
    @JsonProperty("sender_id") public String senderId;
    @JsonProperty("sender_username") public String senderUsername;
    @JsonProperty("receiver_id") public String receiverId;
    @JsonProperty("receiver_username") public String receiverUsername;
    public double amount;
    @JsonProperty("is_fraud") public int isFraud;
    @JsonProperty("fraud_type") public String fraudType;
}

final class Plan {
    public String scenario;
    public String label;
    @JsonProperty("sim_start") public String simStart;
    @JsonProperty("sim_end") public String simEnd;
    public Map<String, Integer> counts;
    @JsonProperty("n_fraud") public int nFraud;
    public List<PlanItem> items = new ArrayList<>();
}

final class RiskClient {
    final String base;
    final Duration timeout;
    final HttpClient http = HttpClient.newHttpClient();

    RiskClient(String base, Duration timeout) {
        this.base = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
        this.timeout = timeout;
    }

    ScoreResult score(ScoreRequest req) {
        return Json.read(post("/score", req, timeout), ScoreResult.class);
    }

    Map<String, Object> model() {
        return Json.read(get("/model"), new TypeReference<>() {});
    }

    void reset() {
        post("/sim/reset", null, Duration.ofSeconds(5));
    }

    Map<String, Object> warmup(List<BotUser> users) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("users", users);
        return Json.read(post("/warmup", body, Duration.ofSeconds(60)), new TypeReference<>() {});
    }

    Plan plan(String scenario, int n, Double fraudRate) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("scenario", scenario);
        body.put("n", n);
        if (fraudRate != null) body.put("fraud_rate", fraudRate);
        return Json.read(post("/sim/plan", body, Duration.ofSeconds(30)), Plan.class);
    }

    private String post(String path, Object body, Duration timeout) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(base + path))
                    .timeout(timeout)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body == null ? "null" : Json.write(body)))
                    .build();
            return send(req);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private String get(String path) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(base + path))
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build();
            return send(req);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private String send(HttpRequest req) throws Exception {
        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() >= 300) {
            String msg = res.body() == null ? "" : res.body();
            if (msg.length() > 512) msg = msg.substring(0, 512);
            throw new RuntimeException("risk service " + req.uri().getPath() + ": " + res.statusCode() + " " + msg.trim());
        }
        return res.body();
    }
}

final class Case {
    @JsonProperty("tx_id") public UUID txId;
    @JsonProperty("sender_id") public UUID senderId;
    @JsonProperty("receiver_id") public UUID receiverId;
    public String sender;
    public String receiver;
    public double amount;
    public String currency;
    @JsonProperty("origin_planet") public String originPlanet;
    @JsonProperty("destination_planet") public String destinationPlanet;
    public double score;
    public String band;
    public List<Reason> reasons = new ArrayList<>();
    @JsonProperty("model_version") public String modelVersion;
    public String status;
    @JsonProperty("created_at") public Instant createdAt;
    @JsonProperty("sim_time")
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    public String simTime;
    public boolean simulated;
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    public String truth;
    @JsonIgnore public Packet packet;
}

final class MinuteCount {
    public long minute;
    public int high;
    public int medium;
}

final class Stats {
    public int scored;
    public int unscored;
    @JsonProperty("by_band") public Map<String, Integer> byBand = new LinkedHashMap<>();
    @JsonProperty("held_now") public int heldNow;
    public int released;
    public int blocked;
    public int frozen;
    @JsonProperty("avg_score") public double avgScore;
    public int[] histogram = new int[10];
    @JsonProperty("alerts_by_minute") public List<MinuteCount> alertsByMin = new ArrayList<>();
    public double tps;
    @JsonProperty("model_version") public String modelVersion;
}

final class Desk {
    static final int MAX_ALERTS = 60;
    static final int MAX_INDEX = 5000;
    static final int FREEZE_AFTER = 3;

    final Db db;
    final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    final Map<UUID, Case> held = new LinkedHashMap<>();
    final List<Case> alerts = new ArrayList<>();
    final Map<UUID, Case> index = new LinkedHashMap<>();
    final List<UUID> order = new ArrayList<>();
    final Stats stats = new Stats();
    double sumScore;
    final Map<UUID, Integer> blocks = new LinkedHashMap<>();
    final Map<UUID, Boolean> frozen = new LinkedHashMap<>();
    final List<Instant> recent = new ArrayList<>();

    Desk(Db db) {
        this.db = db;
        loadFrozen();
    }

    void loadFrozen() {
        if (db == null) return;
        try {
            List<UUID> ids = db.list("SELECT id FROM users WHERE is_frozen", rs -> rs.uuid("id"));
            for (UUID id : ids) frozen.put(id, true);
            stats.frozen = frozen.size();
        } catch (Exception ignored) {
        }
    }

    int loadHeld() {
        if (db == null) return 0;
        List<Case> rows = db.list("""
                SELECT t.id, t.sender_id, t.receiver_id, s.username AS sender, r.username AS receiver, t.amount,
                       t.origin_planet, t.destination_planet, t.created_at,
                       rs.score, rs.band, rs.reasons::text AS reasons, rs.model_version, rs.is_simulated,
                       rs.sender_wallet_id, rs.receiver_wallet_id, COALESCE(rs.payload_currency, '') AS payload_currency,
                       COALESCE(rs.sender_currency, '') AS sender_currency, COALESCE(rs.truth, '') AS truth
                FROM transactions t
                JOIN risk_scores rs ON rs.tx_id = t.id
                JOIN users s ON s.id = t.sender_id
                JOIN users r ON r.id = t.receiver_id
                WHERE t.status = 'held' AND rs.sender_wallet_id IS NOT NULL
                """, rs -> {
            Case c = new Case();
            c.status = "held";
            c.txId = rs.uuid("id");
            c.senderId = rs.uuid("sender_id");
            c.receiverId = rs.uuid("receiver_id");
            c.sender = rs.str("sender");
            c.receiver = rs.str("receiver");
            c.amount = rs.dbl("amount");
            c.originPlanet = rs.str("origin_planet");
            c.destinationPlanet = rs.str("destination_planet");
            c.createdAt = rs.time("created_at");
            c.score = rs.dbl("score");
            c.band = rs.str("band");
            c.modelVersion = rs.str("model_version");
            c.simulated = rs.bool("is_simulated");
            UUID sw = rs.uuid("sender_wallet_id");
            UUID rw = rs.uuid("receiver_wallet_id");
            String pc = rs.str("payload_currency");
            c.currency = rs.str("sender_currency");
            c.truth = rs.str("truth");
            List<Reason> reasons = Json.read(rs.str("reasons"), new TypeReference<>() {});
            if (reasons != null) c.reasons = reasons;
            Packet p = new Packet();
            p.id = c.txId;
            p.senderId = c.senderId;
            p.receiverId = c.receiverId;
            p.originPlanet = c.originPlanet;
            p.destinationPlanet = c.destinationPlanet;
            p.payload = new Payload();
            p.payload.amount = c.amount;
            p.payload.currencyId = pc;
            p.payload.senderWalletId = sw;
            p.payload.receiverWalletId = rw;
            p.status = Packet.ACTIVE;
            p.dilationFactor = 1;
            p.velocity = 50;
            p.riskScore = c.score;
            p.riskBand = c.band;
            p.reasons = c.reasons;
            c.packet = p;
            return c;
        });
        for (Case c : rows) {
            lock.writeLock().lock();
            try {
                held.put(c.txId, c);
                index.put(c.txId, c);
            } finally {
                lock.writeLock().unlock();
            }
        }
        lock.writeLock().lock();
        try {
            stats.heldNow = held.size();
        } finally {
            lock.writeLock().unlock();
        }
        return rows.size();
    }

    boolean isFrozen(UUID id) {
        lock.readLock().lock();
        try {
            return Boolean.TRUE.equals(frozen.get(id));
        } finally {
            lock.readLock().unlock();
        }
    }

    void record(Case c) {
        lock.writeLock().lock();
        try {
            Instant now = Instant.now();
            recent.add(now);
            recent.removeIf(t -> Duration.between(t, now).getSeconds() > 10);
            if (Bands.UNSCORED.equals(c.band)) {
                stats.unscored++;
                return;
            }
            stats.scored++;
            stats.byBand.merge(c.band, 1, Integer::sum);
            sumScore += c.score;
            stats.avgScore = sumScore / stats.scored;
            int bin = (int) (c.score * 10);
            if (bin > 9) bin = 9;
            if (bin < 0) bin = 0;
            stats.histogram[bin]++;
            if (c.modelVersion != null && !c.modelVersion.isEmpty()) stats.modelVersion = c.modelVersion;
            if (Bands.HIGH.equals(c.band) || Bands.MEDIUM.equals(c.band)) {
                long minute = now.getEpochSecond() / 60;
                if (stats.alertsByMin.isEmpty() || stats.alertsByMin.get(stats.alertsByMin.size() - 1).minute != minute) {
                    MinuteCount mc = new MinuteCount();
                    mc.minute = minute;
                    stats.alertsByMin.add(mc);
                    if (stats.alertsByMin.size() > 30) stats.alertsByMin.remove(0);
                }
                MinuteCount last = stats.alertsByMin.get(stats.alertsByMin.size() - 1);
                if (Bands.HIGH.equals(c.band)) last.high++;
                else last.medium++;
                alerts.add(c);
                if (alerts.size() > MAX_ALERTS) alerts.subList(0, alerts.size() - MAX_ALERTS).clear();
                index.put(c.txId, c);
                order.add(c.txId);
                if (order.size() > MAX_INDEX) {
                    UUID old = order.remove(0);
                    if (!held.containsKey(old)) index.remove(old);
                }
            }
            if (Bands.HIGH.equals(c.band)) {
                held.put(c.txId, c);
                stats.heldNow = held.size();
            }
        } finally {
            lock.writeLock().unlock();
        }
    }

    void clearSimulated() {
        lock.writeLock().lock();
        try {
            if (db != null) {
                db.exec("""
                        DELETE FROM transactions
                        WHERE id IN (SELECT tx_id FROM risk_scores WHERE is_simulated = TRUE)
                        """);
                db.exec("UPDATE users SET is_frozen = FALSE WHERE username LIKE 'bot\\_%'");
            }
            held.entrySet().removeIf(e -> e.getValue().simulated);
            alerts.removeIf(c -> c.simulated);
            order.removeIf(id -> {
                Case c = index.get(id);
                if (c != null && c.simulated) {
                    index.remove(id);
                    return true;
                }
                return c == null;
            });
            frozen.clear();
            loadFrozen();
            stats.scored = 0;
            stats.unscored = 0;
            stats.byBand = new LinkedHashMap<>();
            sumScore = 0;
            stats.avgScore = 0;
            stats.histogram = new int[10];
            stats.alertsByMin = new ArrayList<>();
            for (Case c : alerts) {
                stats.scored++;
                stats.byBand.merge(c.band, 1, Integer::sum);
                sumScore += c.score;
                int bin = (int) (c.score * 10);
                if (bin > 9) bin = 9;
                if (bin < 0) bin = 0;
                stats.histogram[bin]++;
            }
            if (stats.scored > 0) stats.avgScore = sumScore / stats.scored;
            stats.heldNow = held.size();
        } finally {
            lock.writeLock().unlock();
        }
    }

    Case get(UUID id) {
        lock.readLock().lock();
        try {
            Case c = held.get(id);
            return c != null ? c : index.get(id);
        } finally {
            lock.readLock().unlock();
        }
    }

    Case take(UUID id) {
        lock.writeLock().lock();
        try {
            Case c = held.remove(id);
            stats.heldNow = held.size();
            return c;
        } finally {
            lock.writeLock().unlock();
        }
    }

    void restore(Case c) {
        lock.writeLock().lock();
        try {
            held.put(c.txId, c);
            stats.heldNow = held.size();
        } finally {
            lock.writeLock().unlock();
        }
    }

    boolean decide(Case c, String decision, UUID reviewer, String note) {
        boolean frozenNow = false;
        lock.writeLock().lock();
        try {
            if ("release".equals(decision)) {
                c.status = "released";
                stats.released++;
            } else {
                c.status = "blocked";
                stats.blocked++;
                int n = blocks.merge(c.senderId, 1, Integer::sum);
                if (n >= FREEZE_AFTER && !Boolean.TRUE.equals(frozen.get(c.senderId))) {
                    frozen.put(c.senderId, true);
                    stats.frozen = frozen.size();
                    frozenNow = true;
                }
            }
        } finally {
            lock.writeLock().unlock();
        }
        if (db != null) {
            try {
                db.exec("INSERT INTO fraud_reviews (tx_id, reviewer_id, decision, note) VALUES (?, ?, ?, ?)",
                        c.txId, reviewer, decision, note);
                if (frozenNow) db.exec("UPDATE users SET is_frozen = TRUE WHERE id = ?", c.senderId);
            } catch (Exception e) {
                System.out.println("[Desk] save review " + c.txId + ": " + e.getMessage());
            }
        }
        return frozenNow;
    }

    void saveScore(Case c) {
        if (db == null) return;
        try {
            UUID sw = null;
            UUID rw = null;
            String pc = "";
            if (c.packet != null && c.packet.payload != null) {
                sw = c.packet.payload.senderWalletId;
                rw = c.packet.payload.receiverWalletId;
                pc = c.packet.payload.currencyId;
            }
            String reasons = Json.write(c.reasons == null ? List.of() : c.reasons);
            db.exec("""
                    INSERT INTO risk_scores (tx_id, score, band, reasons, model_version, is_simulated,
                                              sender_wallet_id, receiver_wallet_id, payload_currency, sender_currency, truth)
                    VALUES (?, ?, ?, ?::jsonb, ?, ?, ?, ?, ?, ?, NULLIF(?, ''))
                    ON CONFLICT (tx_id) DO NOTHING
                    """, c.txId, c.score, c.band, reasons, c.modelVersion == null ? "" : c.modelVersion, c.simulated,
                    sw, rw, pc, c.currency, c.truth == null ? "" : c.truth);
        } catch (Exception e) {
            System.out.println("[Desk] save score " + c.txId + ": " + e.getMessage());
        }
    }

    List<Case> heldCases() {
        lock.readLock().lock();
        try {
            List<Case> out = new ArrayList<>(held.values());
            out.sort(Comparator.comparingDouble((Case c) -> c.score).reversed()
                    .thenComparing(c -> c.createdAt == null ? Instant.EPOCH : c.createdAt)
                    .thenComparing(c -> c.txId.toString()));
            return out;
        } finally {
            lock.readLock().unlock();
        }
    }

    List<Case> alertList() {
        lock.readLock().lock();
        try {
            List<Case> out = new ArrayList<>();
            for (int i = alerts.size() - 1; i >= 0; i--) out.add(alerts.get(i));
            return out;
        } finally {
            lock.readLock().unlock();
        }
    }

    Stats stats() {
        lock.readLock().lock();
        try {
            Stats s = new Stats();
            s.scored = stats.scored;
            s.unscored = stats.unscored;
            s.byBand = new LinkedHashMap<>(stats.byBand);
            s.heldNow = stats.heldNow;
            s.released = stats.released;
            s.blocked = stats.blocked;
            s.frozen = stats.frozen;
            s.avgScore = stats.avgScore;
            s.histogram = stats.histogram.clone();
            s.alertsByMin = new ArrayList<>();
            for (MinuteCount m : stats.alertsByMin) {
                MinuteCount c = new MinuteCount();
                c.minute = m.minute;
                c.high = m.high;
                c.medium = m.medium;
                s.alertsByMin.add(c);
            }
            s.modelVersion = stats.modelVersion;
            Instant now = Instant.now();
            int n = 0;
            for (Instant t : recent) if (Duration.between(t, now).getSeconds() <= 10) n++;
            s.tps = n / 10.0;
            return s;
        } finally {
            lock.readLock().unlock();
        }
    }

    Snapshot snap() {
        List<Case> h = heldCases();
        List<Case> a = alertList();
        List<Object> heldOut = new ArrayList<>();
        List<Object> alertOut = new ArrayList<>();
        for (Case c : h) heldOut.add(c);
        for (Case c : a) alertOut.add(c);
        return new Snapshot(heldOut, alertOut, stats());
    }

    record Snapshot(List<Object> held, List<Object> alerts, Stats stats) {}
}
