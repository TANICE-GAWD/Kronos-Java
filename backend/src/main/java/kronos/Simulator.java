package kronos;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantReadWriteLock;

final class PatternScore {
    public int total;
    public int caught;
}

final class SimStatus {
    public String state;
    public String message;
    public int bots;
    public String scenario;
    public String label;
    public int total;
    public int done;
    public int failed;
    @JsonProperty("fraud_planned") public int fraudPlanned;
    public Map<String, Integer> bands = new LinkedHashMap<>();
    public int caught;
    public int watched;
    public int missed;
    @JsonProperty("false_alarms") public int falseAlarms;
    @JsonProperty("by_pattern") public Map<String, PatternScore> byPattern = new LinkedHashMap<>();
    @JsonProperty("started_at") public Instant startedAt;
    @JsonProperty("duration_s") public int durationS;
    @JsonProperty("sim_clock") public String simClock;
}

final class StartRequest {
    public String scenario;
    public Integer n;
    @JsonProperty("fraud_rate") public Double fraudRate;
    @JsonProperty("duration_s") public Integer durationS;
    public Integer workers;
}

final class Simulator {
    static final String BOT_PASSWORD = "kronos-bot-2026";
    static final double BOT_BALANCE = 5000;
    static final int DEFAULT_BOTS = 100;
    static final String[] BOT_PLANETS = {"Earth", "Earth", "Earth", "Mars", "Mars", "Venus", "Venus", "Mercury", "Jupiter", "Saturn"};

    final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    SimStatus st = fresh();
    volatile boolean stop;
    final RiskClient client;
    final TransferService exec;
    final AuthService reg;
    final Users users;
    final Db db;
    final Map<String, UUID> bots = new LinkedHashMap<>();
    boolean warmed;

    Simulator(RiskClient client, TransferService exec, AuthService reg, Users users, Db db) {
        this.client = client;
        this.exec = exec;
        this.reg = reg;
        this.users = users;
        this.db = db;
    }

    static SimStatus fresh() {
        SimStatus s = new SimStatus();
        s.state = "idle";
        s.bands = new LinkedHashMap<>();
        s.byPattern = new LinkedHashMap<>();
        return s;
    }

    void resetWarmed() {
        lock.writeLock().lock();
        try {
            warmed = false;
            int botsN = st.bots;
            st = fresh();
            st.bots = botsN;
        } finally {
            lock.writeLock().unlock();
        }
        if (client != null) client.reset();
    }

    void set(java.util.function.Consumer<SimStatus> f) {
        lock.writeLock().lock();
        try {
            f.accept(st);
        } finally {
            lock.writeLock().unlock();
        }
    }

    SimStatus status() {
        lock.readLock().lock();
        try {
            SimStatus c = new SimStatus();
            c.state = st.state;
            c.message = st.message;
            c.bots = st.bots;
            c.scenario = st.scenario;
            c.label = st.label;
            c.total = st.total;
            c.done = st.done;
            c.failed = st.failed;
            c.fraudPlanned = st.fraudPlanned;
            c.bands = new LinkedHashMap<>(st.bands);
            c.caught = st.caught;
            c.watched = st.watched;
            c.missed = st.missed;
            c.falseAlarms = st.falseAlarms;
            c.byPattern = new LinkedHashMap<>();
            for (var e : st.byPattern.entrySet()) {
                PatternScore p = new PatternScore();
                p.total = e.getValue().total;
                p.caught = e.getValue().caught;
                c.byPattern.put(e.getKey(), p);
            }
            c.startedAt = st.startedAt;
            c.durationS = st.durationS;
            c.simClock = st.simClock;
            return c;
        } finally {
            lock.readLock().unlock();
        }
    }

    boolean busy() {
        String s = status().state;
        return "seeding".equals(s) || "warming".equals(s) || "planning".equals(s) || "running".equals(s);
    }

    void seed(int n) {
        if (busy()) throw new IllegalStateException("simulation busy");
        if (client == null) throw new IllegalStateException("risk service not configured (RISK_SERVICE_URL)");
        set(st -> {
            st.state = "seeding";
            st.message = "mapping " + n + " active accounts";
        });
        Thread.ofVirtual().start(() -> {
            try {
                seedNow(n);
            } catch (Exception e) {
                set(st -> {
                    st.state = "error";
                    st.message = e.getMessage();
                });
                return;
            }
            set(st -> {
                st.state = "warming";
                st.message = "mapping 30-day transaction histories";
            });
            try {
                warm();
            } catch (Exception e) {
                set(st -> {
                    st.state = "error";
                    st.message = "warmup: " + e.getMessage();
                });
                return;
            }
            set(st -> {
                st.state = "idle";
                st.message = bots.size() + " active accounts mapped";
            });
        });
    }

    void seedNow(int n) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(4);
        AtomicReference<Exception> first = new AtomicReference<>();
        for (int i = 1; i <= n; i++) {
            String name = BotNames.get(i);
            String planet = BOT_PLANETS[i % BOT_PLANETS.length];
            int done = i;
            pool.submit(() -> {
                try {
                    if (users.byUsername(name) != null) return;
                    reg.register(name, BOT_PASSWORD, planet);
                } catch (Exception e) {
                    first.compareAndSet(null, e);
                }
            });
            if (i % 25 == 0) set(st -> st.message = "mapped " + done + " / " + n + " active accounts");
        }
        pool.shutdown();
        pool.awaitTermination(2, TimeUnit.HOURS);
        if (first.get() != null) System.out.println("[Sim] some bots failed to register: " + first.get().getMessage());
        if (db != null) {
            db.exec("""
                    UPDATE wallets w SET available_balance = GREATEST(w.available_balance, ?)
                    FROM users u WHERE u.id = w.user_id AND u.username != 'analyst'
                    """, BOT_BALANCE);
            db.exec("UPDATE users SET is_frozen = FALSE WHERE username != 'analyst'");
        }
    }

    List<BotUser> loadBots() {
        List<User> all = users.all();
        List<BotUser> out = new ArrayList<>();
        lock.writeLock().lock();
        try {
            for (User u : all) {
                if (!"analyst".equals(u.username)) {
                    bots.put(u.username, u.id);
                    BotUser b = new BotUser();
                    b.id = u.id.toString();
                    b.username = u.username;
                    b.homePlanet = u.homePlanet == null ? "" : u.homePlanet.toLowerCase();
                    out.add(b);
                }
            }
            st.bots = out.size();
        } finally {
            lock.writeLock().unlock();
        }
        out.sort(Comparator.comparing(b -> b.username));
        return out;
    }

    void warm() {
        List<BotUser> bots = loadBots();
        if (bots.size() < 20) throw new IllegalStateException("only " + bots.size() + " bots; seed at least 20");
        client.warmup(bots);
        lock.writeLock().lock();
        try {
            warmed = true;
        } finally {
            lock.writeLock().unlock();
        }
    }

    void start(StartRequest req) {
        if (busy()) throw new IllegalStateException("simulation busy");
        if (client == null) throw new IllegalStateException("risk service not configured (RISK_SERVICE_URL)");
        if (req.scenario == null || req.scenario.isBlank()) req.scenario = "mixed_attack";
        if (req.n == null || req.n <= 0) req.n = 50;
        if (req.durationS == null || req.durationS <= 0) req.durationS = 180;
        if (req.workers == null || req.workers <= 0) req.workers = 4;
        stop = false;
        int botCount;
        lock.writeLock().lock();
        try {
            warmed = false;
            botCount = st.bots;
            st = fresh();
            st.state = "planning";
            st.message = "planning scenario";
            st.scenario = req.scenario;
            st.bots = botCount;
            st.durationS = req.durationS;
        } finally {
            lock.writeLock().unlock();
        }
        Thread.ofVirtual().start(() -> {
            try {
                client.reset();
            } catch (Exception e) {
                System.out.println("[Sim] failed to reset risk service: " + e.getMessage());
            }
            set(st -> {
                st.state = "warming";
                st.message = "mapping 30-day transaction histories";
            });
            try {
                warm();
            } catch (Exception e) {
                set(st -> {
                    st.state = "error";
                    st.message = "warmup: " + e.getMessage();
                });
                return;
            }
            Plan plan;
            try {
                plan = client.plan(req.scenario, req.n, req.fraudRate);
            } catch (Exception e) {
                if (e.getMessage() != null && e.getMessage().contains("warm")) {
                    set(st -> {
                        st.state = "warming";
                        st.message = "risk service restarted, re-syncing transaction histories";
                    });
                    try {
                        warm();
                        plan = client.plan(req.scenario, req.n, req.fraudRate);
                    } catch (Exception e2) {
                        set(st -> {
                            st.state = "error";
                            st.message = "plan: " + e2.getMessage();
                        });
                        return;
                    }
                } else {
                    set(st -> {
                        st.state = "error";
                        st.message = "plan: " + e.getMessage();
                    });
                    return;
                }
            }
            run(plan, req);
        });
    }

    void stop() {
        stop = true;
    }

    void run(Plan plan, StartRequest req) {
        List<PlanItem> items = plan.items == null ? List.of() : plan.items;
        set(st -> {
            st.state = "running";
            st.label = plan.label;
            st.total = items.size();
            st.fraudPlanned = plan.nFraud;
            st.message = plan.label + ": " + items.size() + " transfers, " + plan.nFraud + " fraudulent";
            st.startedAt = Instant.now();
            for (PlanItem it : items) {
                if (it.isFraud == 1) {
                    st.byPattern.computeIfAbsent(it.fraudType, k -> new PatternScore()).total++;
                }
            }
        });
        if (items.isEmpty()) {
            set(st -> st.state = "done");
            return;
        }
        Instant first = parseTime(items.get(0).simTime);
        Instant last = parseTime(items.get(items.size() - 1).simTime);
        double span = Duration.between(first, last).toMillis() / 1000.0;
        if (span <= 0) span = 1;
        double realSpan = req.durationS;
        long start = System.currentTimeMillis();
        var jobs = new java.util.concurrent.LinkedBlockingQueue<PlanItem>();
        int workers = req.workers;
        List<Thread> threads = new ArrayList<>();
        for (int w = 0; w < workers; w++) {
            Thread t = Thread.ofVirtual().start(() -> {
                while (true) {
                    PlanItem it;
                    try {
                        it = jobs.poll(200, TimeUnit.MILLISECONDS);
                    } catch (InterruptedException e) {
                        return;
                    }
                    if (it == null) {
                        if (stop) return;
                        continue;
                    }
                    if (it.senderId == null && "END".equals(it.fraudType)) return;
                    execute(it);
                }
            });
            threads.add(t);
        }
        for (PlanItem it : items) {
            Instant t = parseTime(it.simTime);
            double frac = Duration.between(first, t).toMillis() / 1000.0 / span;
            long due = start + (long) (frac * realSpan * 1000);
            while (!stop && System.currentTimeMillis() < due) {
                try {
                    Thread.sleep(Math.min(50, Math.max(1, due - System.currentTimeMillis())));
                } catch (InterruptedException e) {
                    stop = true;
                }
            }
            if (stop) break;
            set(st -> st.simClock = it.simTime);
            jobs.add(it);
        }
        for (int w = 0; w < workers; w++) {
            PlanItem end = new PlanItem();
            end.fraudType = "END";
            jobs.add(end);
        }
        for (Thread t : threads) {
            try {
                t.join();
            } catch (InterruptedException ignored) {
            }
        }
        set(st -> {
            if (stop) {
                st.state = "stopped";
                st.message = "stopped by analyst";
            } else {
                st.state = "done";
                st.message = st.label + " finished: caught " + st.caught + " of " + st.fraudPlanned + " fraudulent transfers, " + st.falseAlarms + " false alarms";
            }
        });
    }

    void execute(PlanItem it) {
        if (stop) return;
        UUID senderId;
        try {
            senderId = UUID.fromString(it.senderId);
        } catch (Exception e) {
            return;
        }
        Instant simTime = parseTime(it.simTime);
        String truth = it.isFraud == 1 ? it.fraudType : "";
        String band;
        Exception err;
        try {
            band = exec.executeSim(senderId, it.receiverUsername, it.amount, simTime, truth);
            err = null;
        } catch (Exception e) {
            band = null;
            err = e;
        }
        String finalBand = band;
        Exception finalErr = err;
        set(st -> {
            st.done++;
            if (finalErr != null) {
                st.failed++;
                return;
            }
            st.bands.merge(finalBand, 1, Integer::sum);
            boolean fraud = it.isFraud == 1;
            if (fraud && Bands.HIGH.equals(finalBand)) {
                st.caught++;
                PatternScore ps = st.byPattern.get(it.fraudType);
                if (ps != null) ps.caught++;
            } else if (fraud && Bands.MEDIUM.equals(finalBand)) {
                st.watched++;
            } else if (fraud) {
                st.missed++;
            } else if (Bands.HIGH.equals(finalBand)) {
                st.falseAlarms++;
            }
        });
    }

    static Instant parseTime(String s) {
        if (s == null || s.isBlank()) return Instant.now();
        try {
            return Instant.parse(s);
        } catch (Exception ignored) {
        }
        try {
            return OffsetDateTime.parse(s).toInstant();
        } catch (Exception ignored) {
        }
        return LocalDateTime.parse(s).toInstant(ZoneOffset.UTC);
    }
}
