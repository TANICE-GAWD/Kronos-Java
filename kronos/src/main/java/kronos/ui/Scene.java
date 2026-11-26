package kronos.ui;

import java.util.Map;

public final class Scene {
    public static final double EVENT_HORIZON = 1.0;
    public static final double DISK_INNER = EVENT_HORIZON + 0.15;
    public static final double DISK_OUTER = 5.5;
    public static final double PHOTON_SPHERE = EVENT_HORIZON * 1.5;
    public static final double[] BLACK_HOLE = {0, 500, 0};

    public record Orbit(double distance, double speed, double radius) {}

    public static final Map<String, Orbit> ORBITS = Map.of(
            "mercury", new Orbit(39, 0.82, 2.5),
            "venus", new Orbit(72, 0.32, 4.5),
            "earth", new Orbit(100, 0.2, 5),
            "mars", new Orbit(152, 0.11, 3.5),
            "jupiter", new Orbit(520, 0.017, 12),
            "saturn", new Orbit(954, 0.0067, 10),
            "uranus", new Orbit(1919, 0.0024, 7),
            "neptune", new Orbit(3007, 0.0012, 7)
    );

    private Scene() {}

    public static double[] planet(String name) {
        Orbit o = ORBITS.get(name == null ? "" : name.toLowerCase());
        if (o == null) {
            return new double[] {0, 0, 0};
        }
        double a = (TimeSync.syncedSeconds() * o.speed()) % (2 * Math.PI);
        if (a < 0) {
            a += 2 * Math.PI;
        }
        return new double[] {o.distance() * Math.cos(a), 0, o.distance() * Math.sin(a)};
    }

    public static double heldPadY(String planet) {
        Orbit o = ORBITS.get(planet);
        double r = ((o == null ? 5 : o.radius()) * 2) + 6;
        return r * 0.6;
    }

    public static String packetColor(String band) {
        return RiskFormat.BAND_COLORS.getOrDefault(band == null ? "unscored" : band, "#7d8290");
    }
}
