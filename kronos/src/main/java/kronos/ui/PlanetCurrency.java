package kronos.ui;

import java.util.Map;

public final class PlanetCurrency {
    public static final Map<String, String> PLANET_CURRENCIES = Map.of(
            "Mercury", "ME",
            "Venus", "VE",
            "Earth", "EA",
            "Mars", "MA",
            "Jupiter", "JU",
            "Saturn", "SA",
            "Uranus", "UR",
            "Neptune", "NE",
            "BlackHole", "BH"
    );

    private PlanetCurrency() {}

    public static String currencyId(String planet) {
        return PLANET_CURRENCIES.getOrDefault(planet, "CREDIT");
    }

    public static String display(String planet) {
        return currencyId(planet);
    }
}
