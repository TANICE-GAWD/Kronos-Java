package kronos.ml;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class Features {
    public static final String[] NAMES = {
            "amount_log", "amount_z", "amount_to_median", "amount_to_max", "amount_to_balance",
            "tx_10m", "tx_1h", "tx_24h", "amount_1h_log", "secs_since_last_log",
            "new_receiver", "distinct_receivers_1h", "receiver_age_days_log",
            "receiver_inflow_senders_1h", "receiver_inflow_amount_1h_log",
            "round_trip_30m", "cycle_3hop_60m", "passthrough_ratio",
            "hour_sin", "hour_cos", "hour_rarity", "is_weekend",
            "sender_age_days_log", "sender_tx_count_log", "warmup",
            "distance_log", "flight_time_s", "bh_risk"
    };

    public static final double MU0 = 3.4;
    public static final double SD0 = 0.7;
    public static final double K0 = 3;
    public static final int WARMUP_TX = 5;

    private Features() {}

    public record Ev(double t, double amount, String who) {}

    public record Pair(String a, String b) {}

    public static final class Sender {
        int n;
        double mean;
        double m2;
        double maxAmount;
        Double lastT;
        final Set<String> receivers = new HashSet<>();
        final ArrayDeque<Ev> recent = new ArrayDeque<>();
        final int[] hours = new int[24];
    }

    public static final class State {
        public final Map<String, Sender> senders = new HashMap<>();
        public final Map<String, ArrayDeque<Ev>> inflow = new HashMap<>();
        public final Map<Pair, Double> pairLast = new HashMap<>();
        public final Map<String, ArrayDeque<Ev>> outRecent = new HashMap<>();
        public final Map<String, Double> created = new HashMap<>();
        public double maxT = Double.NEGATIVE_INFINITY;

        public void register(String userId, double createdAt) {
            created.put(userId, createdAt);
        }

        public Map<String, Double> compute(Map<String, Object> tx) {
            String sid = String.valueOf(tx.get("sender_id"));
            String rid = String.valueOf(tx.get("receiver_id"));
            double t = ((Number) tx.get("t")).doubleValue();
            double amt = ((Number) tx.get("amount")).doubleValue();
            Sender s = senders.getOrDefault(sid, new Sender());
            double[] ms = shrunk(s);
            double mean = ms[0];
            double sd = ms[1];
            double logAmt = Math.log1p(amt);
            double median = Math.exp(mean);

            int tx10 = 0;
            int tx1h = 0;
            double amount1h = 0;
            Set<String> distinct = new HashSet<>();
            distinct.add(rid);
            int recentN = 0;
            for (Ev r : s.recent) {
                if (r.t() < t - Constants.DAY || r.t() > t) {
                    continue;
                }
                recentN++;
                if (r.t() >= t - 10 * Constants.MIN) {
                    tx10++;
                }
                if (r.t() >= t - Constants.HOUR) {
                    tx1h++;
                    amount1h += r.amount();
                    distinct.add(r.who());
                }
            }

            ArrayDeque<Ev> in = inflow.get(rid);
            int rxSendersN = 0;
            double rxAmount = 0;
            if (in != null) {
                Set<String> rxSenders = new HashSet<>();
                for (Ev r : in) {
                    if (r.t() < t - Constants.HOUR || r.t() > t) {
                        continue;
                    }
                    rxSenders.add(r.who());
                    rxAmount += r.amount();
                }
                rxSendersN = rxSenders.size();
            }
            double gotAmt = 0;
            ArrayDeque<Ev> got = inflow.get(sid);
            if (got != null) {
                for (Ev r : got) {
                    if (r.t() >= t - 30 * Constants.MIN && r.t() <= t) {
                        gotAmt += r.amount();
                    }
                }
            }
            double passthrough = gotAmt > 0 ? Math.min(amt / gotAmt, 3) : 0;
            if (passthrough <= 0.5) {
                passthrough = 0;
            }

            Double back = pairLast.get(new Pair(rid, sid));
            double roundTrip = back != null && back >= t - 30 * Constants.MIN && back <= t ? 1 : 0;
            double cycle = 0;
            ArrayDeque<Ev> outs = outRecent.get(rid);
            if (outs != null) {
                for (Ev hop : outs) {
                    if (hop.t() < t - Constants.HOUR || hop.t() > t || hop.who().equals(sid)) {
                        continue;
                    }
                    Double lx = pairLast.get(new Pair(hop.who(), sid));
                    if (lx != null && lx >= hop.t() && lx <= t) {
                        cycle = 1;
                        break;
                    }
                }
            }

            ZonedDateTime ts = Instant.ofEpochSecond((long) t).atZone(ZoneOffset.UTC);
            double hour = ts.getHour() + ts.getMinute() / 60.0;
            int h = ts.getHour();
            double rarity = 0.5;
            if (s.n >= 3) {
                double sum = 0;
                for (int x : s.hours) {
                    sum += x;
                }
                rarity = 1 - (s.hours[h] + s.hours[(h + 23) % 24] * 0.5 + s.hours[(h + 1) % 24] * 0.5 + 0.1) / (sum + 2.4) * 12;
                rarity = Math.min(1, Math.max(0, rarity));
            }
            double sCreated = created.getOrDefault(sid, t);
            double rCreated = created.getOrDefault(rid, t);
            double balance = tx.get("sender_balance") instanceof Number n ? n.doubleValue() : 0;
            double minBh = tx.get("min_bh_dist") instanceof Number n ? n.doubleValue() : 1e3;
            double distance = tx.get("distance") instanceof Number n ? n.doubleValue() : 0;
            double travel = tx.get("travel_time_s") instanceof Number n ? n.doubleValue() : 0;

            Map<String, Double> f = new LinkedHashMap<>();
            f.put("amount_log", logAmt);
            f.put("amount_z", (Math.log(Math.max(amt, 1e-6)) - mean) / sd);
            f.put("amount_to_median", Math.log(Math.max(amt, 1e-6) / median));
            f.put("amount_to_max", Math.log(Math.max(amt, 1e-6) / Math.max(s.maxAmount, median)));
            f.put("amount_to_balance", balance > 0 ? Math.min(amt / balance, 1) : 1);
            f.put("tx_10m", (double) tx10);
            f.put("tx_1h", (double) tx1h);
            f.put("tx_24h", (double) recentN);
            f.put("amount_1h_log", Math.log1p(amount1h));
            f.put("secs_since_last_log", Math.log1p(s.lastT == null ? 30 * Constants.DAY : Math.min(Math.max(t - s.lastT, 0), 30 * Constants.DAY)));
            f.put("new_receiver", s.receivers.contains(rid) ? 0.0 : 1);
            f.put("distinct_receivers_1h", (double) distinct.size());
            f.put("receiver_age_days_log", Math.log1p(Math.max(t - rCreated, 0) / Constants.DAY));
            f.put("receiver_inflow_senders_1h", (double) rxSendersN);
            f.put("receiver_inflow_amount_1h_log", Math.log1p(rxAmount));
            f.put("round_trip_30m", roundTrip);
            f.put("cycle_3hop_60m", cycle);
            f.put("passthrough_ratio", passthrough);
            f.put("hour_sin", Math.sin(2 * Math.PI * hour / 24));
            f.put("hour_cos", Math.cos(2 * Math.PI * hour / 24));
            f.put("hour_rarity", rarity);
            f.put("is_weekend", ts.getDayOfWeek().getValue() >= 6 ? 1.0 : 0);
            f.put("sender_age_days_log", Math.log1p(Math.max(t - sCreated, 0) / Constants.DAY));
            f.put("sender_tx_count_log", Math.log1p(s.n));
            f.put("warmup", s.n < WARMUP_TX ? 1.0 : 0);
            f.put("distance_log", Math.log1p(distance));
            f.put("flight_time_s", travel);
            f.put("bh_risk", Math.min(1, Math.max(0, (Constants.STALL_R + 40 - minBh) / (Constants.STALL_R + 40))));
            return f;
        }

        public void update(Map<String, Object> tx) {
            String sid = String.valueOf(tx.get("sender_id"));
            String rid = String.valueOf(tx.get("receiver_id"));
            double t = ((Number) tx.get("t")).doubleValue();
            double amt = ((Number) tx.get("amount")).doubleValue();
            Sender s = senders.computeIfAbsent(sid, k -> new Sender());
            double x = Math.log(Math.max(amt, 1e-6));
            s.n++;
            double d = x - s.mean;
            s.mean += d / s.n;
            s.m2 += d * (x - s.mean);
            s.maxAmount = Math.max(s.maxAmount, amt);
            s.lastT = s.lastT == null ? t : Math.max(s.lastT, t);
            maxT = Math.max(maxT, t);
            s.receivers.add(rid);
            s.recent.add(new Ev(t, amt, rid));
            trim(s.recent, t, Constants.DAY);
            s.hours[Instant.ofEpochSecond((long) t).atZone(ZoneOffset.UTC).getHour()]++;
            ArrayDeque<Ev> q = inflow.computeIfAbsent(rid, k -> new ArrayDeque<>());
            q.add(new Ev(t, amt, sid));
            trim(q, t, Constants.HOUR);
            pairLast.put(new Pair(sid, rid), t);
            ArrayDeque<Ev> o = outRecent.computeIfAbsent(sid, k -> new ArrayDeque<>());
            o.add(new Ev(t, 0, rid));
            trim(o, t, Constants.HOUR);
        }

        public Map<String, Double> process(Map<String, Object> tx) {
            Map<String, Double> feats = compute(tx);
            update(tx);
            return feats;
        }

        private static double[] shrunk(Sender s) {
            double mean = (K0 * MU0 + s.n * s.mean) / (K0 + s.n);
            double varS = s.n > 1 ? s.m2 / (s.n - 1) : SD0 * SD0;
            int n1 = s.n > 1 ? s.n - 1 : 0;
            double var = (K0 * SD0 * SD0 + n1 * varS) / (K0 + n1);
            return new double[] {mean, Math.max(Math.sqrt(var), 0.15)};
        }

        private static void trim(ArrayDeque<Ev> dq, double t, double window) {
            while (!dq.isEmpty() && dq.peekFirst().t() < t - window) {
                dq.removeFirst();
            }
        }
    }
}
