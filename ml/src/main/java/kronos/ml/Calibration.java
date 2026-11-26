package kronos.ml;

public final class Calibration {
    public static final double MEDIUM_AT = 0.5;
    public static final double HIGH_AT = 0.8;

    private Calibration() {}

    public static String band(double score) {
        if (score >= HIGH_AT) {
            return "high";
        }
        if (score >= MEDIUM_AT) {
            return "medium";
        }
        return "low";
    }

    public static double modelScore(MapRaw raw) {
        double z = raw.amountZ();
        double s = 1 / (1 + Math.exp(-z));
        if (raw.velocity() >= 4) {
            s = Math.max(s, 0.55);
        }
        return Math.min(1, Math.max(0, s));
    }

    public record MapRaw(double amountZ, double velocity) {}
}
