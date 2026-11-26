package kronos.ml;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

public final class Patterns {
    public static final Map<String, Double> AVG_ROWS = new LinkedHashMap<>();

    static {
        AVG_ROWS.put("micro_drain", 37.0);
        AVG_ROWS.put("whale", 1.0);
        AVG_ROWS.put("odd_hour_spike", 5.5);
        AVG_ROWS.put("layering", 3.5);
        AVG_ROWS.put("mule_fan_in", 16.0);
        AVG_ROWS.put("new_account_burst", 10.0);
    }

    public record Row(double t, int sender, int receiver, double amount, String type) {}

    private Patterns() {}

    public static Map<String, Integer> instancesForRate(int nNormal, double fraudRate, Map<String, Double> weights) {
        Map<String, Integer> out = new LinkedHashMap<>();
        if (fraudRate <= 0) {
            weights.keySet().forEach(k -> out.put(k, 0));
            return out;
        }
        double target = fraudRate / (1 - fraudRate) * nNormal;
        double totalW = weights.values().stream().mapToDouble(Double::doubleValue).sum();
        for (var e : weights.entrySet()) {
            out.put(e.getKey(), Math.max(1, (int) Math.round(target * e.getValue() / totalW / AVG_ROWS.get(e.getKey()))));
        }
        return out;
    }

    public static List<Row> inject(Profiles p, Random rng, double t0, double t1, Map<String, Integer> counts, double size) {
        List<Row> rows = new ArrayList<>();
        for (var e : counts.entrySet()) {
            for (int i = 0; i < e.getValue(); i++) {
                rows.addAll(generate(e.getKey(), p, rng, t0, t1, size));
            }
        }
        return rows;
    }

    public static List<Row> generate(String name, Profiles p, Random rng, double t0, double t1, double size) {
        return switch (name) {
            case "micro_drain" -> microDrain(p, rng, t0, t1, size);
            case "whale" -> whale(p, rng, t0, t1);
            case "odd_hour_spike" -> oddHour(p, rng, t0, t1);
            case "layering" -> layering(p, rng, t0, t1);
            case "mule_fan_in" -> mule(p, rng, t0, t1, size);
            case "new_account_burst" -> burst(p, rng, t0, t1, size);
            default -> List.of();
        };
    }

    private static int sized(Random rng, int lo, int hi, double size) {
        return Math.max(3, (int) Math.round((lo + rng.nextInt(Math.max(1, hi - lo))) * size));
    }

    private static List<Integer> established(Profiles p, double t) {
        List<Integer> ids = new ArrayList<>();
        for (int i = 0; i < p.size(); i++) {
            if ("normal".equals(p.role[i]) && p.createdAt[i] < t - 5 * Constants.DAY) {
                ids.add(i);
            }
        }
        return ids;
    }

    private static int[] strangers(Profiles p, Random rng, int user, int k, double t) {
        List<Integer> pool = established(p, t);
        pool.removeIf(id -> id == user || contains(p.contacts[user], id));
        int[] arr = pool.stream().mapToInt(Integer::intValue).toArray();
        return Profiles.pickUsers(rng, arr, p.homePlanet, user, k);
    }

    private static boolean contains(int[] values, int id) {
        if (values == null) {
            return false;
        }
        for (int v : values) {
            if (v == id) {
                return true;
            }
        }
        return false;
    }

    private static Integer claimFresh(Profiles p, Random rng, double createdAt) {
        for (int i = 0; i < p.size(); i++) {
            if ("fresh".equals(p.role[i]) && Double.isNaN(p.createdAt[i])) {
                p.createdAt[i] = createdAt;
                p.role[i] = "fraud_account";
                return i;
            }
        }
        return null;
    }

    private static List<Row> microDrain(Profiles p, Random rng, double t0, double t1, double size) {
        List<Integer> victims = established(p, t0);
        if (victims.isEmpty()) {
            return List.of();
        }
        int v = victims.get(rng.nextInt(victims.size()));
        double start = t0 + rng.nextDouble() * Math.max(t1 - t0 - Constants.HOUR, 1);
        int n = sized(rng, 15, 61, size);
        int[] receivers = strangers(p, rng, v, sized(rng, 5, 21, size), start);
        if (receivers.length == 0) {
            return List.of();
        }
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double t = start + rng.nextDouble() * 10 * Constants.MIN;
            double amount = Math.round(p.medianAmount[v] * (0.15 + rng.nextDouble() * 0.45) * 100) / 100.0;
            rows.add(new Row(t, v, receivers[rng.nextInt(receivers.length)], amount, "micro_drain"));
        }
        return rows;
    }

    private static List<Row> whale(Profiles p, Random rng, double t0, double t1) {
        List<Integer> victims = established(p, t0);
        if (victims.isEmpty()) {
            return List.of();
        }
        int v = victims.get(rng.nextInt(victims.size()));
        double t = t0 + rng.nextDouble() * Math.max(t1 - t0, 1);
        int[] receivers = strangers(p, rng, v, 1, t);
        if (receivers.length == 0) {
            return List.of();
        }
        double amount = Math.round(p.medianAmount[v] * (10 + rng.nextDouble() * 40) * 100) / 100.0;
        return List.of(new Row(t, v, receivers[0], amount, "whale"));
    }

    private static List<Row> oddHour(Profiles p, Random rng, double t0, double t1) {
        List<Integer> daytime = new ArrayList<>();
        for (int id : established(p, t0)) {
            if (p.activeCenter[id] >= 11 && p.activeCenter[id] <= 17) {
                daytime.add(id);
            }
        }
        if (daytime.isEmpty()) {
            return List.of();
        }
        int v = daytime.get(rng.nextInt(daytime.size()));
        int days = Math.max((int) ((t1 - t0) / Constants.DAY), 1);
        double start = t0 + rng.nextInt(days) * Constants.DAY + (2 + rng.nextDouble() * 2.4) * Constants.HOUR;
        int n = 3 + rng.nextInt(6);
        int[] receivers = strangers(p, rng, v, n, start);
        if (receivers.length == 0) {
            return List.of();
        }
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            int r = receivers[rng.nextInt(receivers.length)];
            double amount = Math.round(p.medianAmount[v] * (1 + rng.nextDouble() * 2) * 100) / 100.0;
            rows.add(new Row(start + rng.nextDouble() * 40 * Constants.MIN, v, r, amount, "odd_hour_spike"));
        }
        return rows;
    }

    private static List<Row> layering(Profiles p, Random rng, double t0, double t1) {
        List<Integer> pool = established(p, t0);
        int ringSize = rng.nextBoolean() ? 3 : 4;
        if (pool.size() < ringSize) {
            return List.of();
        }
        int[] ring = new int[ringSize];
        for (int i = 0; i < ringSize; i++) {
            ring[i] = pool.remove(rng.nextInt(pool.size()));
        }
        double t = t0 + rng.nextDouble() * Math.max(t1 - t0 - Constants.HOUR, 1);
        double amount = p.medianAmount[ring[0]] * (3 + rng.nextDouble() * 5);
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < ringSize; i++) {
            rows.add(new Row(t, ring[i], ring[(i + 1) % ringSize], Math.round(amount * 100) / 100.0, "layering"));
            t += (1 + rng.nextDouble() * 9) * Constants.MIN;
            amount *= 1 - (0.01 + rng.nextDouble() * 0.02);
        }
        return rows;
    }

    private static List<Row> mule(Profiles p, Random rng, double t0, double t1, double size) {
        double t = t0 + rng.nextDouble() * Math.max(t1 - t0 - 3 * Constants.HOUR, 1);
        Integer mule = claimFresh(p, rng, t - (0.5 + rng.nextDouble() * 35.5) * Constants.HOUR);
        if (mule == null) {
            return List.of();
        }
        List<Integer> senders = established(p, t);
        int k = Math.min(sized(rng, 8, 21, size), senders.size());
        List<Row> rows = new ArrayList<>();
        double total = 0;
        double last = t;
        for (int i = 0; i < k; i++) {
            int s = senders.remove(rng.nextInt(senders.size()));
            double tt = t + rng.nextDouble() * Constants.HOUR;
            last = Math.max(last, tt);
            double amount = Math.round(p.medianAmount[s] * (1 + rng.nextDouble() * 1.5) * 100) / 100.0;
            total += amount;
            rows.add(new Row(tt, s, mule, amount, "mule_fan_in"));
        }
        int outs = 1 + rng.nextInt(3);
        int[] cash = strangers(p, rng, mule, outs, t);
        for (int i = 0; i < cash.length; i++) {
            rows.add(new Row(last + (5 + i) * Constants.MIN, mule, cash[i], Math.round(total * 0.95 / cash.length * 100) / 100.0, "mule_fan_in"));
        }
        return rows;
    }

    private static List<Row> burst(Profiles p, Random rng, double t0, double t1, double size) {
        double t = t0 + rng.nextDouble() * Math.max(t1 - t0 - Constants.HOUR, 1);
        Integer u = claimFresh(p, rng, t - (1 + rng.nextDouble() * 9) * Constants.MIN);
        if (u == null) {
            return List.of();
        }
        int n = sized(rng, 5, 16, size);
        int[] receivers = strangers(p, rng, u, n, t);
        if (receivers.length == 0) {
            return List.of();
        }
        double base = 30;
        int seen = 0;
        double sum = 0;
        for (int i = 0; i < p.size(); i++) {
            if ("normal".equals(p.role[i])) {
                sum += p.medianAmount[i];
                seen++;
            }
        }
        if (seen > 0) {
            base = sum / seen;
        }
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            rows.add(new Row(t + rng.nextDouble() * Constants.HOUR, u, receivers[rng.nextInt(receivers.length)], Math.round(base * (2 + rng.nextDouble() * 3) * 100) / 100.0, "new_account_burst"));
        }
        return rows;
    }
}
