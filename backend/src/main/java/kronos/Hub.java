package kronos;

import io.javalin.websocket.WsContext;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class Hub {
    static final int MAX_TX = 50;
    static final int MAX_HELD = 50;
    static final int MAX_ALERTS = 40;

    final Set<WsContext> clients = ConcurrentHashMap.newKeySet();
    final Wallets wallets;
    final TxRepo txs;
    final Users users;
    Desk desk;
    java.util.function.Supplier<SimStatus> simStatus;
    final Object dirLock = new Object();
    Dir dir = new Dir();

    Hub(Wallets wallets, TxRepo txs, Users users) {
        this.wallets = wallets;
        this.txs = txs;
        this.users = users;
    }

    void setFraud(Desk desk, java.util.function.Supplier<SimStatus> simStatus) {
        this.desk = desk;
        this.simStatus = simStatus;
    }

    void start() {
        reload();
        Thread.ofVirtual().start(() -> {
            while (true) {
                try {
                    Thread.sleep(10_000);
                } catch (InterruptedException e) {
                    return;
                }
                reload();
            }
        });
    }

    void broadcast(StateUpdate state) {
        String json = Json.write(enrich(state));
        List<WsContext> dead = new ArrayList<>();
        for (WsContext c : clients) {
            try {
                c.send(json);
            } catch (Exception e) {
                dead.add(c);
            }
        }
        clients.removeAll(dead);
    }

    StateUpdate enrich(StateUpdate state) {
        if (state.packets == null) state.packets = new LinkedHashMap<>();
        attach(state);
        var accounts = frame(state);
        state.users = accounts.users;
        state.wallets = accounts.wallets;
        return state;
    }

    void reload() {
        List<User> all;
        try {
            all = users.all();
        } catch (Exception e) {
            System.out.println("[Hub] Error fetching users: " + e.getMessage());
            return;
        }
        Map<String, String> planetCurrency = new LinkedHashMap<>();
        Map<UUID, Map<String, Object>> usersMap = new LinkedHashMap<>();
        UUID analyst = null;
        for (User u : all) {
            planetCurrency.put(u.id.toString(), Money.currencyForPlanet(u.homePlanet));
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", u.id.toString());
            row.put("username", u.username);
            row.put("home_planet", u.homePlanet);
            row.put("homePlanet", u.homePlanet);
            row.put("created_at", u.createdAt);
            row.put("updated_at", u.updatedAt);
            usersMap.put(u.id, row);
            if ("analyst".equals(u.username)) analyst = u.id;
        }
        Map<String, Object> walletsMap = new LinkedHashMap<>();
        try {
            List<Wallet> allW = wallets.all();
            Map<String, Map<String, Object>> selected = new LinkedHashMap<>();
            Map<String, String> selectedCurrency = new LinkedHashMap<>();
            Map<String, Instant> selectedUpdated = new LinkedHashMap<>();
            for (Wallet w : allW) {
                String key = w.userId.toString();
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("id", w.id.toString());
                data.put("user_id", w.userId.toString());
                data.put("currency_id", w.currencyId);
                data.put("available_balance", w.availableBalance);
                data.put("locked_balance", w.lockedBalance);
                data.put("created_at", w.createdAt);
                data.put("updated_at", w.updatedAt);
                String preferred = planetCurrency.get(key);
                String candidate = w.currencyId == null ? "" : w.currencyId.trim().toUpperCase();
                if (!selected.containsKey(key)) {
                    selected.put(key, data);
                    selectedCurrency.put(key, candidate);
                    selectedUpdated.put(key, w.updatedAt);
                    continue;
                }
                String current = selectedCurrency.get(key);
                boolean currentPreferred = current != null && current.equals(preferred);
                boolean candidatePreferred = candidate.equals(preferred);
                boolean choose = false;
                if (candidatePreferred && !currentPreferred) choose = true;
                else if (candidatePreferred == currentPreferred && w.updatedAt != null && selectedUpdated.get(key) != null && w.updatedAt.isAfter(selectedUpdated.get(key))) {
                    choose = true;
                }
                if (choose) {
                    selected.put(key, data);
                    selectedCurrency.put(key, candidate);
                    selectedUpdated.put(key, w.updatedAt);
                }
            }
            walletsMap.putAll(selected);
        } catch (Exception e) {
            System.out.println("[Hub] Error fetching wallets: " + e.getMessage());
        }
        synchronized (dirLock) {
            dir = new Dir(usersMap, walletsMap, analyst, true);
        }
    }

    Accounts frame(StateUpdate state) {
        Dir d;
        synchronized (dirLock) {
            d = dir;
        }
        Map<UUID, Map<String, Object>> usersOut = new LinkedHashMap<>();
        Map<String, Object> walletsOut = new LinkedHashMap<>();
        if (!d.loaded) return new Accounts(usersOut, walletsOut);
        Set<UUID> ids = new java.util.LinkedHashSet<>();
        if (d.analyst != null) ids.add(d.analyst);
        if (state.packets != null) {
            for (Packet p : state.packets.values()) {
                if (p.senderId != null) ids.add(p.senderId);
                if (p.receiverId != null) ids.add(p.receiverId);
            }
        }
        if (state.transactions != null) {
            for (Map<String, Object> tx : state.transactions) {
                add(ids, tx.get("sender_id"));
                add(ids, tx.get("receiver_id"));
            }
        }
        List<Object> items = new ArrayList<>();
        if (state.held != null) items.addAll(state.held);
        if (state.alerts != null) items.addAll(state.alerts);
        for (Object item : items) {
            if (item instanceof Case c) {
                if (c.senderId != null) ids.add(c.senderId);
                if (c.receiverId != null) ids.add(c.receiverId);
            }
        }
        for (UUID id : ids) {
            Map<String, Object> u = d.users.get(id);
            if (u != null) usersOut.put(id, u);
            Object w = d.wallets.get(id.toString());
            if (w != null) walletsOut.put(id.toString(), w);
        }
        return new Accounts(usersOut, walletsOut);
    }

    static void add(Set<UUID> ids, Object v) {
        if (!(v instanceof String s)) return;
        try {
            ids.add(UUID.fromString(s));
        } catch (Exception ignored) {
        }
    }

    void attach(StateUpdate state) {
        try {
            List<Transaction> transactions = txs.all();
            if (transactions.size() > MAX_TX) transactions = transactions.subList(0, MAX_TX);
            List<Map<String, Object>> txList = new ArrayList<>();
            for (Transaction tx : transactions) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", tx.id.toString());
                row.put("sender_id", tx.senderId.toString());
                row.put("receiver_id", tx.receiverId.toString());
                row.put("amount", tx.amount);
                row.put("status", tx.status);
                row.put("origin_planet", tx.originPlanet);
                row.put("destination_planet", tx.destinationPlanet);
                row.put("created_at", tx.createdAt);
                row.put("updated_at", tx.updatedAt);
                txList.add(row);
            }
            state.transactions = txList;
        } catch (Exception e) {
            System.out.println("[Hub] Error fetching transactions: " + e.getMessage());
        }
        if (desk != null) {
            Desk.Snapshot snap = desk.snap();
            List<Object> held = snap.held();
            List<Object> alerts = snap.alerts();
            if (held.size() > MAX_HELD) held = held.subList(0, MAX_HELD);
            if (alerts.size() > MAX_ALERTS) alerts = alerts.subList(0, MAX_ALERTS);
            state.held = held;
            state.alerts = alerts;
            state.riskStats = snap.stats();
        }
        if (simStatus != null) state.sim = simStatus.get();
        if (state.held == null) state.held = new ArrayList<>();
        if (state.alerts == null) state.alerts = new ArrayList<>();
        if (state.packets == null) state.packets = new LinkedHashMap<>();
    }

    record Dir(Map<UUID, Map<String, Object>> users, Map<String, Object> wallets, UUID analyst, boolean loaded) {
        Dir() {
            this(new LinkedHashMap<>(), new LinkedHashMap<>(), null, false);
        }
    }

    record Accounts(Map<UUID, Map<String, Object>> users, Map<String, Object> wallets) {}
}
