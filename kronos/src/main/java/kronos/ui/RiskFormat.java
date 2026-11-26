package kronos.ui;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class RiskFormat {
    public static final Map<String, String> BAND_COLORS = Map.of(
            "low", "#6fae8b",
            "medium", "#d29b3a",
            "high", "#d8505c",
            "unscored", "#7d8290"
    );
    public static final Map<String, String> STATUS_LABELS = Map.of(
            "held", "Held",
            "watch", "Watching",
            "launched", "Sent",
            "released", "Released",
            "blocked", "Blocked"
    );
    public static final Map<String, String> PATTERN_LABELS = Map.of(
            "micro_drain", "Micro-draining",
            "whale", "Whale transfer",
            "odd_hour_spike", "Odd-hour spike",
            "layering", "Layering ring",
            "mule_fan_in", "Mule fan-in",
            "new_account_burst", "New-account burst"
    );
    public static final List<Map<String, String>> SCENARIOS = List.of(
            Map.of("id", "mixed_attack", "label", "Mixed attack", "hint", "All six fraud patterns mixed into normal traffic."),
            Map.of("id", "account_takeover", "label", "Account takeover", "hint", "One bot drains its account, plus two oversized transfers."),
            Map.of("id", "laundering_ring", "label", "Laundering ring", "hint", "Money moved in loops, plus one mule account collecting payments."),
            Map.of("id", "normal_day", "label", "Normal day", "hint", "No fraud at all. Shows how often normal transfers get held.")
    );

    private RiskFormat() {}

    public static String amount(Double v) {
        if (v == null) {
            return "-";
        }
        return String.format("%,.2f", v);
    }

    public static String score(Double v) {
        return v == null ? "-" : String.format("%.2f", v);
    }

    public static String timeAgo(String iso) {
        if (iso == null || iso.isBlank()) {
            return "";
        }
        long s = Math.max(0, (System.currentTimeMillis() - Instant.parse(iso).toEpochMilli()) / 1000);
        if (s < 60) {
            return s + "s ago";
        }
        if (s < 3600) {
            return Math.round(s / 60.0) + "m ago";
        }
        return Math.round(s / 3600.0) + "h ago";
    }
}
