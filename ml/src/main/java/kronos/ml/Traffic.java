package kronos.ml;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public final class Traffic {
    public record Event(double t, int sender, int receiver, double amount, int fraud, String type) {}

    private Traffic() {}

    public static List<Event> normal(Profiles p, Random rng, double t0, double t1, double rateScale) {
        int nDays = Math.max(1, (int) Math.ceil((t1 - t0) / Constants.DAY));
        double[] mult = new double[nDays];
        for (int d = 0; d < nDays; d++) {
            var day = Instant.ofEpochSecond((long) (t0 + d * Constants.DAY)).atZone(ZoneOffset.UTC);
            mult[d] = 1;
            if (day.getDayOfWeek().getValue() >= 6) {
                mult[d] *= 1.3;
            }
            int dom = day.getDayOfMonth();
            if (dom == 1 || dom == 2 || dom == 15 || dom == 16) {
                mult[d] *= 1.5;
            }
        }
        List<Event> out = new ArrayList<>();
        for (int u = 0; u < p.size(); u++) {
            if (!"normal".equals(p.role[u]) || Double.isNaN(p.createdAt[u])) {
                continue;
            }
            for (int d = 0; d < nDays; d++) {
                double dayStart = t0 + d * Constants.DAY;
                if (p.createdAt[u] > dayStart + Constants.DAY) {
                    continue;
                }
                int n = poisson(rng, p.ratePerDay[u] * mult[d] * rateScale);
                for (int i = 0; i < n; i++) {
                    double hour = Math.min(23.5, Math.max(6, p.activeCenter[u] + rng.nextGaussian() * p.activeSpread[u]));
                    double t = dayStart + hour * Constants.HOUR + rng.nextDouble() * 60;
                    if (t < Math.max(p.createdAt[u], t0) || t >= t1) {
                        continue;
                    }
                    double amount = Math.max(0.5, Math.exp(Math.log(p.medianAmount[u]) + rng.nextGaussian() * p.amountSigma[u]));
                    amount = Math.round(amount * 100) / 100.0;
                    int receiver;
                    if (p.contacts[u].length > 0 && rng.nextDouble() >= 0.12) {
                        receiver = p.contacts[u][Profiles.weighted(rng, p.contactWeights[u])];
                    } else {
                        int[] pool = new int[p.size()];
                        for (int j = 0; j < pool.length; j++) {
                            pool[j] = j;
                        }
                        int[] picked = Profiles.pickUsers(rng, pool, p.homePlanet, u, 1);
                        if (picked.length == 0) {
                            continue;
                        }
                        receiver = picked[0];
                    }
                    out.add(new Event(t, u, receiver, amount, 0, "none"));
                }
            }
        }
        return out;
    }

    static int poisson(Random rng, double lam) {
        if (lam <= 0) {
            return 0;
        }
        if (lam > 30) {
            return Math.max(0, (int) Math.round(lam + rng.nextGaussian() * Math.sqrt(lam)));
        }
        double L = Math.exp(-lam);
        int k = 0;
        double p = 1;
        do {
            k++;
            p *= rng.nextDouble();
        } while (p > L);
        return k - 1;
    }
}
