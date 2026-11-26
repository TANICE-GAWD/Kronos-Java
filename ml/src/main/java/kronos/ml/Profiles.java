package kronos.ml;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

public final class Profiles {
    public final String[] userId;
    public final String[] username;
    public final String[] homePlanet;
    public final double[] createdAt;
    public final String[] activity;
    public final double[] ratePerDay;
    public final double[] medianAmount;
    public final double[] amountSigma;
    public final double[] activeCenter;
    public final double[] activeSpread;
    public final int[][] contacts;
    public final double[][] contactWeights;
    public final String[] role;

    public Profiles(String[] userId, String[] username, String[] homePlanet, double[] createdAt, String[] activity,
                    double[] ratePerDay, double[] medianAmount, double[] amountSigma, double[] activeCenter,
                    double[] activeSpread, int[][] contacts, double[][] contactWeights, String[] role) {
        this.userId = userId;
        this.username = username;
        this.homePlanet = homePlanet;
        this.createdAt = createdAt;
        this.activity = activity;
        this.ratePerDay = ratePerDay;
        this.medianAmount = medianAmount;
        this.amountSigma = amountSigma;
        this.activeCenter = activeCenter;
        this.activeSpread = activeSpread;
        this.contacts = contacts;
        this.contactWeights = contactWeights;
        this.role = role;
    }

    public int size() {
        return userId.length;
    }

    public static Profiles make(Random rng, int nUsers, double tStart, int days, List<String> ids, List<String> names, List<String> homes) {
        int total = nUsers;
        String[] planets = Constants.HOME_PLANET_WEIGHTS.keySet().toArray(String[]::new);
        double[] weights = new double[planets.length];
        double wsum = 0;
        for (int i = 0; i < planets.length; i++) {
            weights[i] = Constants.HOME_PLANET_WEIGHTS.get(planets[i]);
            wsum += weights[i];
        }
        String[] home = new String[total];
        String[] activity = new String[total];
        double[] rate = new double[total];
        double[] median = new double[total];
        double[] sigma = new double[total];
        double[] center = new double[total];
        double[] spread = new double[total];
        double[] created = new double[total];
        String[] role = new String[total];
        String[] userId = new String[total];
        String[] username = new String[total];
        String[] levels = {"light", "regular", "heavy"};
        double[] shares = {0.50, 0.35, 0.15};
        double[] means = {0.25, 1.0, 3.0};
        for (int i = 0; i < total; i++) {
            home[i] = homes != null ? homes.get(i).toLowerCase() : pick(rng, planets, weights, wsum);
            int level = pickIndex(rng, shares, 1);
            activity[i] = levels[level];
            rate[i] = means[level] * Math.exp(rng.nextGaussian() * 0.25);
            median[i] = Math.exp(Math.log(30) + rng.nextGaussian() * 0.6);
            sigma[i] = 0.35 + rng.nextDouble() * 0.25;
            center[i] = Math.min(19, Math.max(9, 14 + rng.nextGaussian() * 2.5));
            spread[i] = 2 + rng.nextDouble() * 1.5;
            boolean late = rng.nextDouble() < 0.08;
            created[i] = late
                    ? tStart + rng.nextDouble() * Math.max(days - 10, 1) * Constants.DAY
                    : tStart - (30 + rng.nextDouble() * 370) * Constants.DAY;
            role[i] = "normal";
            userId[i] = ids != null ? ids.get(i) : UUID.randomUUID().toString();
            username[i] = names != null ? names.get(i) : String.format("user_%04d", i);
        }
        int[] eligible = new int[nUsers];
        for (int i = 0; i < nUsers; i++) {
            eligible[i] = i;
        }
        int[][] contacts = new int[total][];
        double[][] contactWeights = new double[total][];
        for (int i = 0; i < total; i++) {
            int k = 3 + rng.nextInt(13);
            int[] chosen = pickUsers(rng, eligible, home, i, k);
            double[] w = new double[chosen.length];
            double s = 0;
            for (int j = 0; j < chosen.length; j++) {
                w[j] = 1.0 / Math.pow(j + 1, 1.1);
                s += w[j];
            }
            for (int j = 0; j < w.length; j++) {
                w[j] = s == 0 ? 0 : w[j] / s;
            }
            contacts[i] = chosen;
            contactWeights[i] = w;
        }
        return new Profiles(userId, username, home, created, activity, rate, median, sigma, center, spread, contacts, contactWeights, role);
    }

    public static int[] pickUsers(Random rng, int[] pool, String[] home, int anchor, int k) {
        List<Integer> same = new ArrayList<>();
        List<Integer> other = new ArrayList<>();
        for (int id : pool) {
            if (id == anchor) {
                continue;
            }
            if (home[id].equals(home[anchor])) {
                same.add(id);
            } else {
                other.add(id);
            }
        }
        if ((same.isEmpty() && other.isEmpty()) || k <= 0) {
            return new int[0];
        }
        int nSame = Math.min(same.size(), binomial(rng, k, 0.35));
        int nOther = Math.min(other.size(), k - nSame);
        int[] out = new int[nSame + nOther];
        for (int i = 0; i < nSame; i++) {
            out[i] = same.remove(rng.nextInt(same.size()));
        }
        for (int i = 0; i < nOther; i++) {
            out[nSame + i] = other.remove(rng.nextInt(other.size()));
        }
        return out;
    }

    static int binomial(Random rng, int n, double p) {
        int c = 0;
        for (int i = 0; i < n; i++) {
            if (rng.nextDouble() < p) {
                c++;
            }
        }
        return c;
    }

    static String pick(Random rng, String[] values, double[] weights, double sum) {
        double x = rng.nextDouble() * sum;
        double acc = 0;
        for (int i = 0; i < values.length; i++) {
            acc += weights[i];
            if (x <= acc) {
                return values[i];
            }
        }
        return values[values.length - 1];
    }

    static int pickIndex(Random rng, double[] weights, double sum) {
        double x = rng.nextDouble() * sum;
        double acc = 0;
        for (int i = 0; i < weights.length; i++) {
            acc += weights[i];
            if (x <= acc) {
                return i;
            }
        }
        return weights.length - 1;
    }

    public static int weighted(Random rng, double[] weights) {
        return pickIndex(rng, weights, sum(weights));
    }

    public static double sum(double[] values) {
        double s = 0;
        for (double v : values) {
            s += v;
        }
        return s;
    }

    public Map<String, Object> row(int i) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("user_id", userId[i]);
        row.put("username", username[i]);
        row.put("home_planet", homePlanet[i]);
        row.put("created_at", createdAt[i]);
        row.put("role", role[i]);
        return row;
    }
}
