package kronos;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

public final class App {
    public static void main(String[] args) {
        try {
            run();
        } catch (Exception e) {
            e.printStackTrace();
            System.exit(1);
        }
    }

    static void run() throws Exception {
        Env.load();
        String databaseUrl = Env.get("DATABASE_URL");
        if (databaseUrl == null || databaseUrl.isBlank()) {
            System.out.println("DATABASE_URL environment variable is not set");
            System.exit(1);
        }
        String jwt = Env.get("JWT_SECRET");
        if (jwt == null || jwt.isBlank()) {
            jwt = "your-secret-key-change-in-production";
            System.out.println("Warning: JWT_SECRET not set, using insecure default");
        }
        Db db = Db.open(databaseUrl);
        Runtime.getRuntime().addShutdownHook(new Thread(db::close));
        System.out.println("Database connected successfully");
        Users users = new Users(db);
        Wallets wallets = new Wallets(db);
        TxRepo txs = new TxRepo(db);
        Schema.init(db);
        Seed.currencies(db);
        AuthService auth = new AuthService(users, wallets, jwt);
        Schema.risk(db);
        Desk desk = new Desk(db);
        int held = desk.loadHeld();
        if (held > 0) System.out.println("Reloaded " + held + " held transfers into the review queue");
        RiskClient risk = null;
        String riskUrl = Env.get("RISK_SERVICE_URL");
        if (riskUrl != null && !riskUrl.isBlank()) {
            Duration timeout = goDuration(Env.get("RISK_TIMEOUT"), Duration.ofMillis(300));
            risk = new RiskClient(riskUrl, timeout);
            System.out.println("Fraud Shield enabled: risk service " + riskUrl + " (timeout " + timeout + ", fail-open)");
        } else {
            System.out.println("Warning: RISK_SERVICE_URL not set, transfers are not scored");
        }
        ensureAnalyst(auth, users);
        Ledger ledger = new Ledger();
        Ledger.seed(ledger);
        System.out.println("Ledger initialized");
        Hub hub = new Hub(wallets, txs, users);
        Scheduler scheduler = new Scheduler(new Point(0, 0, 100), ledger, txs);
        TransferService transfers = new TransferService(scheduler, ledger, users, wallets, txs, desk, db);
        transfers.scorer = risk;
        Simulator sim = new Simulator(risk, transfers, auth, users, db);
        hub.setFraud(desk, sim::status);
        hub.start();
        Thread.ofVirtual().start(scheduler::start);
        Thread.ofVirtual().start(() -> pump(scheduler, hub));
        Thread.ofVirtual().start(() -> idle(scheduler, hub));
        var app = Api.create(auth, users, wallets, txs, ledger, transfers, desk, risk, sim, hub, scheduler);
        System.out.println();
        System.out.println("  Kronos Backend API Server Starting on :8080");
        System.out.println("   Database: Connected to PostgreSQL");
        System.out.println("   Auth: JWT-based authentication enabled");
        System.out.println("   Routes: Public (/api/register, /api/login) + Protected + WebSocket");
        System.out.println();
        app.start(8080);
    }

    static void pump(Scheduler scheduler, Hub hub) {
        StateUpdate latest = null;
        long next = System.currentTimeMillis() + 200;
        while (true) {
            try {
                long wait = Math.max(1, next - System.currentTimeMillis());
                StateUpdate s = scheduler.updates.poll(wait, TimeUnit.MILLISECONDS);
                if (s != null) {
                    latest = s;
                    StateUpdate more;
                    while ((more = scheduler.updates.poll()) != null) latest = more;
                }
                if (System.currentTimeMillis() >= next) {
                    if (latest != null) {
                        hub.broadcast(latest);
                        latest = null;
                    }
                    next = System.currentTimeMillis() + 200;
                }
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    static void idle(Scheduler scheduler, Hub hub) {
        while (true) {
            try {
                Thread.sleep(700);
            } catch (InterruptedException e) {
                return;
            }
            if (scheduler.state().isEmpty()) {
                StateUpdate u = new StateUpdate();
                u.timestamp = System.currentTimeMillis();
                hub.broadcast(u);
            }
        }
    }

    static void ensureAnalyst(AuthService auth, Users users) {
        if (users.byUsername("analyst") != null) return;
        String pw = Env.get("ANALYST_PASSWORD");
        if (pw == null || pw.isBlank()) pw = "analyst";
        try {
            auth.register("analyst", pw, "Earth");
            System.out.println("Demo analyst account created (username: analyst)");
        } catch (Exception e) {
            System.out.println("Warning: could not create analyst account: " + e.getMessage());
        }
    }

    static Duration goDuration(String s, Duration def) {
        if (s == null || s.isBlank()) return def;
        s = s.trim();
        try {
            if (s.endsWith("ms")) return Duration.ofMillis(Long.parseLong(s.substring(0, s.length() - 2).trim()));
            if (s.endsWith("us")) return Duration.ofNanos(Long.parseLong(s.substring(0, s.length() - 2).trim()) * 1000L);
            if (s.endsWith("ns")) return Duration.ofNanos(Long.parseLong(s.substring(0, s.length() - 2).trim()));
            if (s.endsWith("h")) return Duration.ofSeconds((long) (Double.parseDouble(s.substring(0, s.length() - 1).trim()) * 3600));
            if (s.endsWith("m")) return Duration.ofSeconds((long) (Double.parseDouble(s.substring(0, s.length() - 1).trim()) * 60));
            if (s.endsWith("s")) return Duration.ofMillis((long) (Double.parseDouble(s.substring(0, s.length() - 1).trim()) * 1000));
            return Duration.ofMillis(Long.parseLong(s));
        } catch (Exception e) {
            return def;
        }
    }

    static final class Env {
        static final Map<String, String> file = new HashMap<>();

        static void load() {
            Path p = Path.of(".env");
            if (!Files.exists(p)) {
                System.out.println("Warning: .env file not found, using system environment variables");
                return;
            }
            try {
                for (String line : Files.readAllLines(p)) {
                    String t = line.trim();
                    if (t.isEmpty() || t.startsWith("#") || !t.contains("=")) continue;
                    int i = t.indexOf('=');
                    String k = t.substring(0, i).trim();
                    String v = t.substring(i + 1).trim();
                    if (v.length() >= 2 && ((v.startsWith("\"") && v.endsWith("\"")) || (v.startsWith("'") && v.endsWith("'")))) {
                        v = v.substring(1, v.length() - 1);
                    }
                    file.put(k, v);
                }
            } catch (Exception e) {
                System.out.println("Warning: could not read .env: " + e.getMessage());
            }
        }

        static String get(String k) {
            String env = System.getenv(k);
            if (env != null && !env.isEmpty()) return env;
            return file.get(k);
        }
    }
}
