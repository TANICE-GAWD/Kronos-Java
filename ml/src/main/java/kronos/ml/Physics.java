package kronos.ml;

public final class Physics {
    public record Flight(double distance, double travelTimeS, double minBhDist, double minDilation, String outcome) {}

    private Physics() {}

    public static double[] planet(String name, double t) {
        double[] p = Constants.PLANETS.get(name.toLowerCase());
        if (p == null) {
            return new double[] {0, 0, 0};
        }
        double theta = (t * p[1] + p[2]) % (2 * Math.PI);
        if (theta < 0) {
            theta += 2 * Math.PI;
        }
        return new double[] {p[0] * Math.cos(theta), 0, p[0] * Math.sin(theta)};
    }

    public static Flight fly(String origin, String destination, double t) {
        double[] start = planet(origin, t);
        double lead = Math.min(dist(planet(destination, t), start) / Constants.SPEED_OF_LIGHT, 10);
        double[] target = planet(destination, t);
        for (int i = 0; i < 4; i++) {
            target = planet(destination, t + lead);
            lead = Math.min(dist(target, start) / Constants.SPEED_OF_LIGHT, 10);
        }
        target = planet(destination, t + lead);
        double distance = dist(target, start);
        double minBh = segmentMin(start, target, Constants.BLACK_HOLE);
        boolean destroyed = minBh <= Constants.PULL_R;
        double depth = clamp((Constants.STALL_R - minBh) / (Constants.STALL_R - Constants.PULL_R), 0, 1);
        double minDil = minBh < Constants.STALL_R ? 1 - depth * (1 - Constants.TIME_DIL) : 1;
        double avgSpeed = Constants.SPEED_OF_LIGHT * (1 - 0.35 * (1 - minDil));
        return new Flight(distance, distance / avgSpeed, minBh, minDil, destroyed ? "destroyed" : "settled");
    }

    static double dist(double[] a, double[] b) {
        double s = 0;
        for (int i = 0; i < 3; i++) {
            double d = a[i] - b[i];
            s += d * d;
        }
        return Math.sqrt(s);
    }

    private static double segmentMin(double[] a, double[] b, double[] p) {
        double[] ab = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
        double denom = Math.max(ab[0] * ab[0] + ab[1] * ab[1] + ab[2] * ab[2], 1e-9);
        double u = clamp(((p[0] - a[0]) * ab[0] + (p[1] - a[1]) * ab[1] + (p[2] - a[2]) * ab[2]) / denom, 0, 1);
        double[] closest = {a[0] + ab[0] * u, a[1] + ab[1] * u, a[2] + ab[2] * u};
        return dist(closest, p);
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
