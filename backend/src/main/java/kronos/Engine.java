package kronos;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.locks.ReentrantLock;

final class Physics {
    static final double SPEED_OF_LIGHT = 50.0;
    static final double PULL_R = 40.0;
    static final double TIME_DIL = 0.3;
    static final double ARRIVAL = 2.0;

    static final class Planet {
        final String name;
        final double distance;
        final double speed;
        final double initialAngle;

        Planet(String name, double distance, double speed, double initialAngle) {
            this.name = name;
            this.distance = distance;
            this.speed = speed;
            this.initialAngle = initialAngle;
        }
    }

    static final Map<String, Planet> PLANETS = Map.of(
            "mercury", new Planet("mercury", 39, 0.82, 0),
            "venus", new Planet("venus", 72, 0.32, 0),
            "earth", new Planet("earth", 100, 0.20, 0),
            "mars", new Planet("mars", 152, 0.11, 0),
            "jupiter", new Planet("jupiter", 520, 0.017, 0),
            "saturn", new Planet("saturn", 954, 0.0067, 0),
            "uranus", new Planet("uranus", 1919, 0.0024, 0),
            "neptune", new Planet("neptune", 3007, 0.0012, 0)
    );

    static Planet planet(String name) {
        if (name == null) return null;
        return PLANETS.get(name.toLowerCase());
    }

    static Point orbit(Planet p, Instant t) {
        double seconds = t.getEpochSecond() + t.getNano() / 1e9;
        double angle = (seconds * p.speed + p.initialAngle) % (2 * Math.PI);
        if (angle < 0) angle += 2 * Math.PI;
        return new Point(p.distance * Math.cos(angle), 0, p.distance * Math.sin(angle));
    }

    static Point position(String name, Instant t) {
        Planet p = planet(name);
        return p == null ? null : orbit(p, t);
    }

    static Point predict(String name, Instant t, double leadSeconds) {
        Planet p = planet(name);
        if (p == null) return null;
        if (leadSeconds <= 0) return orbit(p, t);
        return orbit(p, t.plusNanos((long) (leadSeconds * 1_000_000_000L)));
    }

    static Point[] direction(Packet p, Point target) {
        double dist = Packet.distance(p.currentPos, target);
        if (dist == 0) return new Point[]{new Point(), null};
        return new Point[]{new Point(
                (target.x - p.currentPos.x) / dist,
                (target.y - p.currentPos.y) / dist,
                (target.z - p.currentPos.z) / dist
        ), new Point(dist, 0, 0)};
    }

    static void updatePos(Packet p, Point target, double deltaTime) {
        Point[] d = direction(p, target);
        double dist = d[1] == null ? 0 : d[1].x;
        if (dist == 0) return;
        if (dist <= ARRIVAL) {
            p.currentPos = target.copy();
            return;
        }
        double move = p.velocity * p.dilationFactor * deltaTime;
        if (move >= dist) {
            p.currentPos = target.copy();
            return;
        }
        p.currentPos.x += d[0].x * move;
        p.currentPos.y += d[0].y * move;
        p.currentPos.z += d[0].z * move;
    }

    static Point intercept(String name, Instant now, Point currentPos, double speed) {
        if (speed <= 0) return null;
        Point currentTarget = position(name, now);
        if (currentTarget == null) return null;
        double lead = Packet.distance(currentPos, currentTarget) / speed;
        if (lead < 0) lead = 0;
        if (lead > 10) lead = 10;
        Point predicted = currentTarget;
        for (int i = 0; i < 4; i++) {
            Point future = predict(name, now, lead);
            if (future == null) return null;
            predicted = future;
            double next = Packet.distance(currentPos, predicted) / speed;
            if (next > 10) next = 10;
            if (Math.abs(next - lead) < 0.05) break;
            lead = (next + lead) / 2.0;
        }
        return predicted;
    }

    static void run(Packet p, Point blackHole, double deltaTime) {
        if (Packet.DESTROYED.equals(p.status) || Packet.SETTLED.equals(p.status)) return;
        Instant now = Instant.now();
        Point live = position(p.destinationPlanet, now);
        if (live == null) return;
        Point target = live;
        Point predicted = intercept(p.destinationPlanet, now, p.currentPos, p.velocity * p.dilationFactor);
        if (predicted != null) target = predicted;
        updatePos(p, target, deltaTime);
        gravity(p, blackHole);
        arrival(p, live);
    }

    static void gravity(Packet p, Point blackHole) {
        double dist = Packet.distance(p.currentPos, blackHole);
        if (dist <= PULL_R) {
            p.status = Packet.DESTROYED;
            return;
        }
        if (dist < PULL_R + 20) {
            p.status = Packet.STALLED;
            if (p.dilationFactor > TIME_DIL) p.dilationFactor -= 0.05;
        } else {
            p.status = Packet.ACTIVE;
            p.dilationFactor = 1.0;
        }
    }

    static void arrival(Packet p, Point target) {
        if (Packet.distance(p.currentPos, target) <= ARRIVAL) {
            p.currentPos = target.copy();
            p.status = Packet.SETTLED;
        }
    }
}

final class Scheduler {
    final Map<UUID, Packet> packets = new LinkedHashMap<>();
    final ReentrantLock lock = new ReentrantLock();
    final Point blackHole;
    final ArrayBlockingQueue<StateUpdate> updates = new ArrayBlockingQueue<>(16);
    final Ledger ledger;
    final TxRepo txs;
    volatile boolean running = true;

    Scheduler(Point blackHole, Ledger ledger, TxRepo txs) {
        this.blackHole = blackHole;
        this.ledger = ledger;
        this.txs = txs;
    }

    void start() {
        long last = System.nanoTime();
        while (running) {
            try {
                Thread.sleep(16);
            } catch (InterruptedException e) {
                return;
            }
            double dt = (System.nanoTime() - last) / 1e9;
            last = System.nanoTime();
            lock.lock();
            try {
                List<UUID> remove = new ArrayList<>();
                for (var e : packets.entrySet()) {
                    Packet p = e.getValue();
                    Physics.run(p, blackHole, dt);
                    if (Packet.SETTLED.equals(p.status)) {
                        try {
                            settle(p);
                            remove.add(e.getKey());
                        } catch (Exception ex) {
                            System.out.println("[Scheduler] Settlement error for packet " + e.getKey() + ": " + ex.getMessage());
                        }
                    } else if (Packet.DESTROYED.equals(p.status)) {
                        try {
                            voidPacket(p);
                            remove.add(e.getKey());
                        } catch (Exception ex) {
                            System.out.println("[Scheduler] Void error for packet " + e.getKey() + ": " + ex.getMessage());
                        }
                    }
                }
                if (!packets.isEmpty()) {
                    StateUpdate u = new StateUpdate();
                    u.timestamp = System.currentTimeMillis();
                    for (var e : packets.entrySet()) u.packets.put(e.getKey(), e.getValue().copy());
                    updates.offer(u);
                }
                for (UUID id : remove) {
                    Packet p = packets.get(id);
                    System.out.println("[Scheduler] Removing packet " + id + " with status " + (p == null ? "" : p.status));
                    packets.remove(id);
                }
            } finally {
                lock.unlock();
            }
        }
    }

    void settle(Packet p) {
        if (p.senderId == null || p.receiverId == null) {
            System.out.println("[Settlement] Packet " + p.id + " missing sender or receiver ID, skipping DB settlement");
            try {
                ledger.settle(p.id);
            } catch (Exception e) {
                System.out.println("[Settlement] Ledger settle error: " + e.getMessage());
            }
            return;
        }
        txs.settle(p.id, p.payload.senderWalletId, p.payload.receiverWalletId, p.payload.amount, p.payload.currencyId);
        try {
            ledger.settle(p.id);
        } catch (Exception e) {
            System.out.println("[Settlement] Ledger settle error (non-fatal): " + e.getMessage());
        }
    }

    void voidPacket(Packet p) {
        if (p.senderId == null) {
            System.out.println("[Void] Packet " + p.id + " missing sender ID, skipping DB void");
            try {
                ledger.voidTx(p.id);
            } catch (Exception e) {
                System.out.println("[Void] Ledger void error: " + e.getMessage());
            }
            return;
        }
        txs.voidTx(p.id, p.payload.senderWalletId, p.payload.amount, p.payload.currencyId);
        try {
            ledger.voidTx(p.id);
        } catch (Exception e) {
            System.out.println("[Void] Ledger void error (non-fatal): " + e.getMessage());
        }
    }

    void add(Packet p) {
        lock.lock();
        try {
            packets.put(p.id, p);
            System.out.println("[Scheduler] Added packet " + p.id + " from " + p.start + " to " + p.end);
        } finally {
            lock.unlock();
        }
    }

    Map<UUID, Packet> state() {
        lock.lock();
        try {
            Map<UUID, Packet> copy = new LinkedHashMap<>();
            for (var e : packets.entrySet()) copy.put(e.getKey(), e.getValue().copy());
            return copy;
        } finally {
            lock.unlock();
        }
    }
}
