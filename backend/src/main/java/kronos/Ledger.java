package kronos;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantReadWriteLock;

final class Ledger {
    final Map<String, Account> accounts = new LinkedHashMap<>();
    final Map<UUID, LedgerEntry> entries = new LinkedHashMap<>();
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();

    static void seed(Ledger l) {
        l.credit(10000, "GAL-CR", "earth");
        l.credit(10000, "GAL-CR", "mars");
        l.credit(5000, "GAL-CR", "venus");
        l.credit(2000, "GAL-CR", "jupiter");
    }

    private Account acc(String userId) {
        Account a = accounts.get(userId);
        if (a == null) {
            a = new Account();
            a.userId = userId;
            a.balances = new LinkedHashMap<>();
            a.lockedFunds = new LinkedHashMap<>();
            accounts.put(userId, a);
        }
        return a;
    }

    void lockFunds(UUID txId, String userId, String receiverId, String currency, double amount) {
        lock.writeLock().lock();
        try {
            Account a = acc(userId);
            double available = a.balances.getOrDefault(currency, 0.0);
            if (available < amount) throw new IllegalStateException("insufficient balance");
            a.balances.put(currency, available - amount);
            a.lockedFunds.put(txId, amount);
            LedgerEntry e = new LedgerEntry();
            e.id = txId;
            e.amount = amount;
            e.currency = currency;
            e.senderId = userId;
            e.receiverId = receiverId;
            e.timestamp = Instant.now();
            e.status = "pending";
            entries.put(txId, e);
        } finally {
            lock.writeLock().unlock();
        }
    }

    void settle(UUID txId) {
        lock.writeLock().lock();
        try {
            LedgerEntry e = entries.get(txId);
            if (e == null) throw new IllegalStateException("transaction not found");
            if (!"pending".equals(e.status)) throw new IllegalStateException("transaction already finalized");
            Account sender = acc(e.senderId);
            Account receiver = acc(e.receiverId);
            Double locked = sender.lockedFunds.remove(txId);
            if (locked == null) throw new IllegalStateException("locked funds not found");
            receiver.balances.merge(e.currency, locked, Double::sum);
            e.status = "success";
        } finally {
            lock.writeLock().unlock();
        }
    }

    void voidTx(UUID txId) {
        lock.writeLock().lock();
        try {
            LedgerEntry e = entries.get(txId);
            if (e == null) throw new IllegalStateException("transaction not found");
            if (!"pending".equals(e.status)) throw new IllegalStateException("transaction already finalized");
            Account sender = acc(e.senderId);
            Double locked = sender.lockedFunds.remove(txId);
            if (locked == null) throw new IllegalStateException("locked funds not found");
            sender.balances.merge(e.currency, locked, Double::sum);
            e.status = "failed";
        } finally {
            lock.writeLock().unlock();
        }
    }

    void credit(double amount, String currency, String userId) {
        lock.writeLock().lock();
        try {
            Account a = acc(userId);
            a.balances.merge(currency, amount, Double::sum);
        } finally {
            lock.writeLock().unlock();
        }
    }

    Snapshot snapshot(String userId) {
        lock.readLock().lock();
        try {
            Account a = accounts.get(userId);
            if (a == null) throw new IllegalStateException("account not found");
            double escrow = 0;
            for (double v : a.lockedFunds.values()) escrow += v;
            return new Snapshot(new LinkedHashMap<>(a.balances), escrow);
        } finally {
            lock.readLock().unlock();
        }
    }

    List<LedgerEntry> history(String userId) {
        lock.readLock().lock();
        try {
            List<LedgerEntry> out = new ArrayList<>();
            for (LedgerEntry e : entries.values()) {
                if (userId.equals(e.senderId) || userId.equals(e.receiverId)) out.add(e.copy());
            }
            return out;
        } finally {
            lock.readLock().unlock();
        }
    }

    record Snapshot(Map<String, Double> available, double escrow) {}

    static final class Account {
        @JsonProperty("id") public String userId;
        public Map<String, Double> balances;
        @JsonProperty("lockedfunds") public Map<UUID, Double> lockedFunds;
    }

    static final class LedgerEntry {
        public UUID id;
        public double amount;
        public String currency;
        @JsonProperty("senderid") public String senderId;
        @JsonProperty("receiverid") public String receiverId;
        public Instant timestamp;
        public String status;

        LedgerEntry copy() {
            LedgerEntry c = new LedgerEntry();
            c.id = id;
            c.amount = amount;
            c.currency = currency;
            c.senderId = senderId;
            c.receiverId = receiverId;
            c.timestamp = timestamp;
            c.status = status;
            return c;
        }
    }
}
