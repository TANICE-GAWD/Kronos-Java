package kronos.ui;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class SocketState {
    public Map<String, Packet> packets = new LinkedHashMap<>();
    public Map<String, Map<String, Double>> wallets = new LinkedHashMap<>();
    public List<Tx> transactions = new ArrayList<>();
    public Map<String, User> users = new LinkedHashMap<>();
    public List<Object> held = new ArrayList<>();
    public List<Object> alerts = new ArrayList<>();
    public Object riskStats;
    public Object sim;
    public long timestamp;
    public boolean connected;
    public int reconnectAttempts;
    public static final int MAX_RECONNECT = 10;

    public record Packet(String id, String status, String currentPos, double travelT) {}
    public record Tx(String id, String status) {}
    public record User(String username, String homePlanet) {}
    public record PacketDiff(List<Packet> added, List<Packet> updated, List<Packet> removed) {}

    public long reconnectDelayMs() {
        if (reconnectAttempts >= MAX_RECONNECT) {
            return -1;
        }
        reconnectAttempts++;
        return Math.min(1000L << (reconnectAttempts - 1), 30_000);
    }

    public PacketDiff applyPackets(Map<String, Packet> next) {
        List<Packet> added = new ArrayList<>();
        List<Packet> updated = new ArrayList<>();
        List<Packet> removed = new ArrayList<>();
        for (var e : next.entrySet()) {
            Packet old = packets.get(e.getKey());
            if (old == null) {
                added.add(e.getValue());
            } else if (!same(old, e.getValue())) {
                updated.add(e.getValue());
            }
        }
        for (var e : packets.entrySet()) {
            if (!next.containsKey(e.getKey())) {
                removed.add(e.getValue());
            }
        }
        packets = next;
        return new PacketDiff(added, updated, removed);
    }

    public List<String> applyWallets(Map<String, Map<String, Double>> next) {
        List<String> changed = new ArrayList<>();
        for (var e : next.entrySet()) {
            if (!Objects.equals(wallets.get(e.getKey()), e.getValue())) {
                changed.add(e.getKey());
            }
        }
        for (String id : wallets.keySet()) {
            if (!next.containsKey(id)) {
                changed.add(id);
            }
        }
        wallets = next;
        return changed;
    }

    public List<Tx> settled(List<Tx> next) {
        Map<String, Tx> old = new LinkedHashMap<>();
        for (Tx tx : transactions) {
            old.put(tx.id(), tx);
        }
        List<Tx> settled = new ArrayList<>();
        for (Tx tx : next) {
            Tx prev = old.get(tx.id());
            if (prev != null && !prev.status().equals(tx.status()) && "settled".equals(tx.status())) {
                settled.add(tx);
            }
        }
        transactions = next;
        return settled;
    }

    private static boolean same(Packet a, Packet b) {
        return a.id().equals(b.id()) && a.status().equals(b.status()) && a.currentPos().equals(b.currentPos()) && a.travelT() == b.travelT();
    }
}
