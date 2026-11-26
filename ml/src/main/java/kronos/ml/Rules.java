package kronos.ml;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class Rules {
    public record Hit(double score, List<String> codes) {}

    private static final double LN20 = Math.log(20);

    private Rules() {}

    public static Hit score(Map<String, Double> f) {
        List<String> codes = new ArrayList<>();
        double score = 0;
        if (f.getOrDefault("tx_10m", 0.0) >= 7) {
            codes.add("VELOCITY_CAP");
            score = 1;
        }
        if (f.getOrDefault("amount_to_median", 0.0) >= LN20) {
            codes.add("AMOUNT_CAP");
            score = Math.max(score, 0.95);
        }
        if (f.getOrDefault("amount_to_balance", 0.0) >= 0.9
                && f.getOrDefault("new_receiver", 0.0) == 1
                && f.getOrDefault("amount_log", 0.0) >= Math.log1p(100)) {
            codes.add("DRAIN_TO_NEW");
            score = Math.max(score, 0.9);
        }
        return new Hit(score, codes);
    }
}
