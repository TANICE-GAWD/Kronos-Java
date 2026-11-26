package kronos.ml;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

public final class Scorer {
    public static final Map<String, Map<String, Object>> SCENARIOS = new LinkedHashMap<>();

    static {
        scenario("normal_day", "Normal day", 24, 0.0);
        scenario("account_takeover", "Account takeover", 3, null);
        scenario("laundering_ring", "Laundering ring", 3, null);
        scenario("mixed_attack", "Mixed attack", 12, null);
    }

    public final Features.State state = new Features.State();
    public int scored;
    public Profiles profiles;
    public Double simClock;
    public final String version = "java-1";

    private static void scenario(String id, String label, int hours, Double fraudRate) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("label", label);
        row.put("hours", hours);
        row.put("fraud_rate", fraudRate);
        SCENARIOS.put(id, row);
    }

    public void reset() {
        state.senders.clear();
        state.inflow.clear();
        state.pairLast.clear();
        state.outRecent.clear();
        state.created.clear();
        state.maxT = Double.NEGATIVE_INFINITY;
        profiles = null;
        simClock = null;
        scored = 0;
    }

    public Map<String, Object> score(Map<String, Object> req) {
        long start = System.nanoTime();
        Map<String, Object> tx = new LinkedHashMap<>();
        tx.put("sender_id", String.valueOf(req.get("sender_id")));
        tx.put("receiver_id", String.valueOf(req.get("receiver_id")));
        tx.put("amount", num(req.get("amount")));
        tx.put("t", toUnix(req.get("timestamp")));
        tx.put("sender_balance", req.get("sender_balance") == null ? 0.0 : num(req.get("sender_balance")));
        String origin = req.get("origin_planet") == null ? "earth" : String.valueOf(req.get("origin_planet"));
        String dest = req.get("destination_planet") == null ? "earth" : String.valueOf(req.get("destination_planet"));
        if (req.get("sender_created_at") != null && !state.created.containsKey(tx.get("sender_id"))) {
            state.register(String.valueOf(tx.get("sender_id")), toUnix(req.get("sender_created_at")));
        }
        if (req.get("receiver_created_at") != null && !state.created.containsKey(tx.get("receiver_id"))) {
            state.register(String.valueOf(tx.get("receiver_id")), toUnix(req.get("receiver_created_at")));
        }
        Physics.Flight flight = Physics.fly(origin, dest, (double) tx.get("t"));
        tx.put("distance", flight.distance());
        tx.put("travel_time_s", flight.travelTimeS());
        tx.put("min_bh_dist", flight.minBhDist());
        tx.put("min_dilation", flight.minDilation());
        Map<String, Double> feats = state.compute(tx);
        Rules.Hit rule = Rules.score(feats);
        double model = Calibration.modelScore(new Calibration.MapRaw(feats.get("amount_z"), feats.get("tx_10m")));
        double score = Math.max(model, rule.score());
        state.update(tx);
        scored++;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("tx_id", req.get("tx_id"));
        out.put("score", round4(score));
        out.put("model_score", round4(model));
        out.put("rule_score", rule.score());
        out.put("band", Calibration.band(score));
        out.put("reasons", Explain.reasons(feats, rule.codes()));
        out.put("outcome", flight.outcome());
        out.put("model_version", version);
        out.put("latency_ms", Math.round((System.nanoTime() - start) / 1_000_000.0 * 100) / 100.0);
        return out;
    }

    public Map<String, Object> plan(String scenario, int n, Double fraudRate, long seed) {
        if (profiles == null) {
            throw new IllegalStateException("bots are not warmed up");
        }
        Map<String, Object> sc = SCENARIOS.getOrDefault(scenario, SCENARIOS.get("mixed_attack"));
        Random rng = new Random(seed);
        double perHour = 0;
        int normals = 0;
        for (int i = 0; i < profiles.size(); i++) {
            if ("normal".equals(profiles.role[i])) {
                perHour += profiles.ratePerDay[i] / 24;
                normals++;
            }
        }
        int hours = (int) sc.get("hours");
        double window = Math.min(Math.max(hours, n / Math.max(perHour, 1e-9)), 7 * 24);
        double t0 = Math.max(simClock == null ? 0 : simClock, Double.isFinite(state.maxT) ? state.maxT : 0) + Constants.HOUR;
        double t1 = t0 + window * Constants.HOUR;
        double fr = fraudRate != null ? fraudRate : (sc.get("fraud_rate") instanceof Number num ? num.doubleValue() : 0.02);
        Map<String, Double> weights = new LinkedHashMap<>();
        Patterns.AVG_ROWS.keySet().forEach(k -> weights.put(k, switch (k) {
            case "micro_drain" -> 0.22;
            case "whale" -> 0.14;
            case "odd_hour_spike" -> 0.18;
            case "layering" -> 0.18;
            case "mule_fan_in" -> 0.16;
            default -> 0.12;
        }));
        Map<String, Integer> counts = fr <= 0 ? Map.of() : Patterns.instancesForRate(Math.max(normals, 1), fr, weights);
        List<Patterns.Row> fraud = Patterns.inject(profiles, rng, t0, t1, counts, 0.4);
        List<Traffic.Event> normal = Traffic.normal(profiles, rng, t0, t1, 1);
        List<Map<String, Object>> items = new ArrayList<>();
        int seq = 0;
        int nFraud = 0;
        for (Patterns.Row row : fraud) {
            if (items.size() >= n) {
                break;
            }
            items.add(item(seq++, row.t(), row.sender(), row.receiver(), row.amount(), 1, row.type()));
            nFraud++;
        }
        for (Traffic.Event ev : normal) {
            if (items.size() >= n) {
                break;
            }
            items.add(item(seq++, ev.t(), ev.sender(), ev.receiver(), ev.amount(), 0, "none"));
        }
        simClock = t1;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("scenario", scenario);
        out.put("label", sc.get("label"));
        out.put("n_fraud", nFraud);
        out.put("items", items);
        return out;
    }

    private Map<String, Object> item(int seq, double t, int s, int r, double amount, int fraud, String type) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("seq", seq);
        row.put("sim_time", Instant.ofEpochSecond((long) t).toString());
        row.put("sender_id", profiles.userId[s]);
        row.put("sender_username", profiles.username[s]);
        row.put("receiver_id", profiles.userId[r]);
        row.put("receiver_username", profiles.username[r]);
        row.put("amount", Math.round(amount * 100) / 100.0);
        row.put("is_fraud", fraud);
        row.put("fraud_type", type);
        return row;
    }

    public static double toUnix(Object ts) {
        if (ts == null || "".equals(ts)) {
            return System.currentTimeMillis() / 1000.0;
        }
        if (ts instanceof Number n) {
            return n.doubleValue();
        }
        return Instant.parse(String.valueOf(ts)).getEpochSecond();
    }

    private static double num(Object v) {
        return v instanceof Number n ? n.doubleValue() : Double.parseDouble(String.valueOf(v));
    }

    private static double round4(double v) {
        return Math.round(v * 10000) / 10000.0;
    }
}
