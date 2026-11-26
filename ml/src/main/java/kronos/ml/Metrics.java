package kronos.ml;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

public final class Metrics {
    private Metrics() {}

    public static Map<String, Double> atThreshold(int[] y, double[] score, double thr) {
        int tp = 0;
        int fp = 0;
        int fn = 0;
        int flagged = 0;
        for (int i = 0; i < y.length; i++) {
            boolean pred = score[i] >= thr;
            if (pred) {
                flagged++;
            }
            if (pred && y[i] == 1) {
                tp++;
            } else if (pred) {
                fp++;
            } else if (y[i] == 1) {
                fn++;
            }
        }
        double precision = tp + fp == 0 ? 0 : (double) tp / (tp + fp);
        double recall = tp + fn == 0 ? 0 : (double) tp / (tp + fn);
        double f1 = precision + recall == 0 ? 0 : 2 * precision * recall / (precision + recall);
        Map<String, Double> out = new LinkedHashMap<>();
        out.put("precision", precision);
        out.put("recall", recall);
        out.put("f1", f1);
        out.put("alert_rate", y.length == 0 ? 0 : (double) flagged / y.length);
        return out;
    }

    public static Map<String, Double> atBudget(int[] y, double[] score, double rate) {
        double[] copy = Arrays.copyOf(score, score.length);
        Arrays.sort(copy);
        int idx = Math.min(copy.length - 1, Math.max(0, (int) Math.floor((1 - rate) * (copy.length - 1))));
        double thr = copy.length == 0 ? 1 : copy[idx];
        Map<String, Double> r = atThreshold(y, score, thr);
        Map<String, Double> out = new LinkedHashMap<>();
        out.put("precision", r.get("precision"));
        out.put("recall", r.get("recall"));
        return out;
    }

    public static Map<String, Double> businessCost(int[] y, double[] score, double[] amount, double thr, double reviewCost) {
        double missed = 0;
        double caught = 0;
        int alerts = 0;
        for (int i = 0; i < y.length; i++) {
            boolean flagged = score[i] >= thr;
            if (flagged) {
                alerts++;
            }
            if (y[i] == 1 && flagged) {
                caught += amount[i];
            } else if (y[i] == 1) {
                missed += amount[i];
            }
        }
        Map<String, Double> out = new LinkedHashMap<>();
        out.put("missed_fraud_amount", missed);
        out.put("caught_fraud_amount", caught);
        out.put("alerts", (double) alerts);
        out.put("review_cost", alerts * reviewCost);
        out.put("total_cost", missed + alerts * reviewCost);
        return out;
    }
}
