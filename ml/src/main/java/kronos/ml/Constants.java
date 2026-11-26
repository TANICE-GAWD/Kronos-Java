package kronos.ml;

import java.util.LinkedHashMap;
import java.util.Map;

public final class Constants {
    public static final double SPEED_OF_LIGHT = 50.0;
    public static final double PULL_R = 40.0;
    public static final double STALL_R = PULL_R + 20;
    public static final double TIME_DIL = 0.3;
    public static final double ARRIVAL = 2.0;
    public static final double[] BLACK_HOLE = {0, 0, 100};
    public static final double REGISTRATION_GRANT = 1000.0;
    public static final double DAY = 86400.0;
    public static final double HOUR = 3600.0;
    public static final double MIN = 60.0;

    public static final Map<String, double[]> PLANETS = new LinkedHashMap<>();
    public static final Map<String, String> PLANET_CURRENCY = new LinkedHashMap<>();
    public static final Map<String, Double> HOME_PLANET_WEIGHTS = new LinkedHashMap<>();

    static {
        PLANETS.put("mercury", new double[] {39, 0.82, 0});
        PLANETS.put("venus", new double[] {72, 0.32, 0});
        PLANETS.put("earth", new double[] {100, 0.20, 0});
        PLANETS.put("mars", new double[] {152, 0.11, 0});
        PLANETS.put("jupiter", new double[] {520, 0.017, 0});
        PLANETS.put("saturn", new double[] {954, 0.0067, 0});
        PLANETS.put("uranus", new double[] {1919, 0.0024, 0});
        PLANETS.put("neptune", new double[] {3007, 0.0012, 0});
        PLANET_CURRENCY.put("mercury", "MERCURY");
        PLANET_CURRENCY.put("venus", "VENUS");
        PLANET_CURRENCY.put("earth", "EARTH");
        PLANET_CURRENCY.put("mars", "MARS");
        PLANET_CURRENCY.put("jupiter", "JUPITER");
        PLANET_CURRENCY.put("saturn", "SATURN");
        HOME_PLANET_WEIGHTS.put("earth", 0.30);
        HOME_PLANET_WEIGHTS.put("mars", 0.20);
        HOME_PLANET_WEIGHTS.put("venus", 0.16);
        HOME_PLANET_WEIGHTS.put("mercury", 0.12);
        HOME_PLANET_WEIGHTS.put("jupiter", 0.12);
        HOME_PLANET_WEIGHTS.put("saturn", 0.10);
    }

    private Constants() {}
}
