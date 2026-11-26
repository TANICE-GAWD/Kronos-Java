package kronos.ml;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

public final class Notebooks {
    private Notebooks() {}

    public static Map<String, Object> eda(int users, int days, long seed) {
        Profiles p = Profiles.make(new Random(seed), users, 1_767_225_600, days, null, null, null);
        List<Traffic.Event> events = Traffic.normal(p, new Random(seed), 1_767_225_600, 1_767_225_600 + days * Constants.DAY, 1);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("users", p.size());
        out.put("transfers", events.size());
        out.put("planets", Constants.PLANETS.keySet());
        return out;
    }

    public static List<Map<String, Double>> features(List<Map<String, Object>> txs) {
        Features.State state = new Features.State();
        List<Map<String, Double>> rows = new ArrayList<>();
        for (Map<String, Object> tx : txs) {
            Physics.Flight flight = Physics.fly(String.valueOf(tx.getOrDefault("origin_planet", "earth")), String.valueOf(tx.getOrDefault("destination_planet", "mars")), ((Number) tx.get("t")).doubleValue());
            tx.put("distance", flight.distance());
            tx.put("travel_time_s", flight.travelTimeS());
            tx.put("min_bh_dist", flight.minBhDist());
            rows.add(state.process(tx));
        }
        return rows;
    }

    public static double[] trainScores(List<Map<String, Double>> rows) {
        double[] scores = new double[rows.size()];
        for (int i = 0; i < rows.size(); i++) {
            Map<String, Double> f = rows.get(i);
            scores[i] = Math.max(Rules.score(f).score(), Calibration.modelScore(new Calibration.MapRaw(f.get("amount_z"), f.get("tx_10m"))));
        }
        return scores;
    }

    public static Map<String, Double> evaluate(int[] y, double[] score, double[] amount) {
        Map<String, Double> out = new LinkedHashMap<>();
        out.putAll(Metrics.atThreshold(y, score, Calibration.HIGH_AT));
        out.putAll(Metrics.businessCost(y, score, amount, Calibration.HIGH_AT, 15));
        return out;
    }

    public static List<Map<String, Object>> explain(Map<String, Double> feats) {
        return Explain.reasons(feats, Rules.score(feats).codes());
    }

    public static void main(String[] args) {
        Map<String, Object> summary = eda(40, 7, 42);
        List<Map<String, Object>> txs = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            Map<String, Object> tx = new LinkedHashMap<>();
            tx.put("sender_id", "u" + (i % 5));
            tx.put("receiver_id", "u" + ((i + 1) % 5));
            tx.put("amount", i == 8 ? 9000 : 25 + i);
            tx.put("t", 1_767_225_600 + i * 400.0);
            tx.put("sender_balance", 1000);
            tx.put("origin_planet", "earth");
            tx.put("destination_planet", i % 2 == 0 ? "mars" : "saturn");
            txs.add(tx);
        }
        List<Map<String, Double>> feats = features(txs);
        double[] scores = trainScores(feats);
        int[] y = new int[scores.length];
        double[] amount = new double[scores.length];
        y[8] = 1;
        for (int i = 0; i < amount.length; i++) {
            amount[i] = ((Number) txs.get(i).get("amount")).doubleValue();
        }
        System.out.println(summary);
        System.out.println(evaluate(y, scores, amount));
        System.out.println(explain(feats.get(8)));
    }
}
