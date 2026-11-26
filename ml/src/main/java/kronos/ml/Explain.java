package kronos.ml;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Explain {
    private Explain() {}

    public static String text(String code, Map<String, Double> f) {
        return switch (code) {
            case "AMOUNT_SPIKE" -> String.format("amount is %.1fx this sender's usual", Math.exp(f.getOrDefault("amount_to_median", 0.0)));
            case "LARGE_AMOUNT" -> String.format("large amount (%.0f credits)", Math.expm1(f.getOrDefault("amount_log", 0.0)));
            case "ABOVE_PREVIOUS_MAX" -> String.format("%.1fx the largest transfer they ever sent", Math.exp(f.getOrDefault("amount_to_max", 0.0)));
            case "BALANCE_DRAIN" -> String.format("uses %.0f%% of the available balance", f.getOrDefault("amount_to_balance", 0.0) * 100);
            case "VELOCITY_10M" -> String.format("%d transfers in the last 10 minutes", f.getOrDefault("tx_10m", 0.0).intValue() + 1);
            case "VELOCITY_1H" -> String.format("%d transfers in the last hour", f.getOrDefault("tx_1h", 0.0).intValue() + 1);
            case "RAPID_REPEAT" -> String.format("sent again %.0fs after the previous transfer", Math.expm1(f.getOrDefault("secs_since_last_log", 0.0)));
            case "NEW_PAYEE" -> "first payment to this receiver";
            case "FAN_OUT" -> String.format("%d different receivers in the last hour", f.getOrDefault("distinct_receivers_1h", 0.0).intValue());
            case "NEW_RECEIVER_ACCOUNT" -> String.format("receiver account is %.1f days old", Math.expm1(f.getOrDefault("receiver_age_days_log", 0.0)));
            case "MULE_INFLOW" -> String.format("receiver collected money from %d senders in the last hour", f.getOrDefault("receiver_inflow_senders_1h", 0.0).intValue());
            case "ROUND_TRIP" -> "money is cycling back toward where it came from";
            case "PASS_THROUGH" -> "forwards money received in the last 30 minutes";
            case "ODD_HOUR" -> "unusual time of day for this sender";
            case "NEW_ACCOUNT" -> String.format("sender account is %.1f days old with little history", Math.expm1(f.getOrDefault("sender_age_days_log", 0.0)));
            case "BLACK_HOLE_PATH" -> "route passes close to the black hole";
            case "LONG_ROUTE" -> "unusually long route";
            case "VELOCITY_CAP" -> "rule: 8+ transfers in 10 minutes";
            case "AMOUNT_CAP" -> "rule: amount 20x+ the sender's usual";
            case "DRAIN_TO_NEW" -> "rule: over 90% of balance to a first-time receiver";
            default -> code;
        };
    }

    public static List<Map<String, Object>> reasons(Map<String, Double> f, List<String> ruleCodes) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (String code : ruleCodes) {
            out.add(reason(code, f, 1));
            if (out.size() >= 3) {
                return out;
            }
        }
        Map<String, Double> extra = new LinkedHashMap<>();
        push(extra, "AMOUNT_SPIKE", f.getOrDefault("amount_z", 0.0) - 2);
        push(extra, "VELOCITY_10M", f.getOrDefault("tx_10m", 0.0) - 3);
        push(extra, "NEW_PAYEE", f.getOrDefault("new_receiver", 0.0) - 0.5);
        push(extra, "BALANCE_DRAIN", f.getOrDefault("amount_to_balance", 0.0) - 0.7);
        push(extra, "BLACK_HOLE_PATH", f.getOrDefault("bh_risk", 0.0) - 0.6);
        push(extra, "ODD_HOUR", f.getOrDefault("hour_rarity", 0.0) - 0.7);
        extra.entrySet().stream()
                .sorted((a, b) -> Double.compare(b.getValue(), a.getValue()))
                .forEach(e -> {
                    if (out.size() < 3 && out.stream().noneMatch(r -> e.getKey().equals(r.get("code")))) {
                        out.add(reason(e.getKey(), f, Math.round(e.getValue() * 1000) / 1000.0));
                    }
                });
        return out;
    }

    private static void push(Map<String, Double> extra, String code, double v) {
        if (v > 0) {
            extra.put(code, v);
        }
    }

    private static Map<String, Object> reason(String code, Map<String, Double> f, double weight) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("code", code);
        row.put("text", text(code, f));
        row.put("weight", weight);
        return row;
    }
}
