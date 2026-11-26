package kronos;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

final class Users {
    final Db db;

    Users(Db db) {
        this.db = db;
    }

    void create(User user) {
        if (user.id == null) user.id = UUID.randomUUID();
        try {
            User row = db.one("""
                    INSERT INTO users (id, username, password_hash, home_planet, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?)
                    RETURNING id, created_at, updated_at
                    """, rs -> {
                User u = new User();
                u.id = rs.uuid("id");
                u.createdAt = rs.time("created_at");
                u.updatedAt = rs.time("updated_at");
                return u;
            }, user.id, user.username, user.passwordHash, user.homePlanet, user.createdAt, user.updatedAt);
            if (row != null) {
                user.id = row.id;
                user.createdAt = row.createdAt;
                user.updatedAt = row.updatedAt;
            }
        } catch (RuntimeException e) {
            if (Db.duplicate(e) && e.getMessage() != null && e.getMessage().contains("users_username_key")) {
                throw new IllegalStateException("username already exists: " + e.getMessage());
            }
            if (Db.duplicate(e)) throw new IllegalStateException("username already exists: " + e.getMessage());
            throw e;
        }
    }

    User byUsername(String username) {
        return db.one("""
                SELECT id, username, password_hash, home_planet, created_at, updated_at
                FROM users WHERE username = ?
                """, Users::map, username);
    }

    User byId(UUID id) {
        return db.one("""
                SELECT id, username, password_hash, home_planet, created_at, updated_at
                FROM users WHERE id = ?
                """, Users::map, id);
    }

    List<User> all() {
        return db.list("""
                SELECT id, username, password_hash, home_planet, created_at, updated_at
                FROM users ORDER BY created_at DESC
                """, Users::map);
    }

    List<User> search(String prefix, int limit) {
        if (limit <= 0) limit = 5;
        return db.list("""
                SELECT id, username, password_hash, home_planet, created_at, updated_at
                FROM users WHERE username ILIKE ? ORDER BY username ASC LIMIT ?
                """, Users::map, prefix + "%", limit);
    }

    static User map(Db.Row rs) throws java.sql.SQLException {
        User u = new User();
        u.id = rs.uuid("id");
        u.username = rs.str("username");
        u.passwordHash = rs.str("password_hash");
        u.homePlanet = rs.str("home_planet");
        u.createdAt = rs.time("created_at");
        u.updatedAt = rs.time("updated_at");
        return u;
    }
}

final class Wallets {
    final Db db;

    Wallets(Db db) {
        this.db = db;
    }

    static String norm(String id) {
        return id == null ? "" : id.trim().toUpperCase();
    }

    void create(Wallet w) {
        w.currencyId = norm(w.currencyId);
        Wallet existing = byUserCurrency(w.userId, w.currencyId);
        if (existing != null) {
            w.id = existing.id;
            w.createdAt = existing.createdAt;
            w.updatedAt = existing.updatedAt;
            return;
        }
        if (w.id == null) w.id = UUID.randomUUID();
        try {
            Wallet row = db.one("""
                    INSERT INTO wallets (id, user_id, currency_id, available_balance, locked_balance, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    RETURNING id, created_at, updated_at
                    """, rs -> {
                Wallet x = new Wallet();
                x.id = rs.uuid("id");
                x.createdAt = rs.time("created_at");
                x.updatedAt = rs.time("updated_at");
                return x;
            }, w.id, w.userId, w.currencyId, w.availableBalance, w.lockedBalance, w.createdAt, w.updatedAt);
            if (row != null) {
                w.id = row.id;
                w.createdAt = row.createdAt;
                w.updatedAt = row.updatedAt;
            }
        } catch (RuntimeException e) {
            if (Db.duplicate(e)) throw new IllegalStateException("wallet already exists for this user and currency: " + e.getMessage());
            throw e;
        }
    }

    Wallet byUserCurrency(UUID userId, String currencyId) {
        return db.one("""
                SELECT id, user_id, currency_id, available_balance, locked_balance, created_at, updated_at
                FROM wallets WHERE user_id = ? AND UPPER(TRIM(currency_id)) = ?
                ORDER BY created_at ASC LIMIT 1
                """, Wallets::map, userId, norm(currencyId));
    }

    void updateBalance(UUID id, double available, double locked) {
        try (Connection c = db.conn(); PreparedStatement ps = c.prepareStatement(
                "UPDATE wallets SET available_balance = ?, locked_balance = ? WHERE id = ?")) {
            ps.setDouble(1, available);
            ps.setDouble(2, locked);
            ps.setObject(3, id);
            if (ps.executeUpdate() == 0) throw new IllegalStateException("wallet not found");
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("failed to update wallet balance: " + e.getMessage(), e);
        }
    }

    void lockFunds(UUID id, double amount) {
        Wallet row = db.one("""
                UPDATE wallets
                SET available_balance = available_balance - ?, locked_balance = locked_balance + ?
                WHERE id = ? AND available_balance >= ?
                RETURNING available_balance, locked_balance
                """, rs -> new Wallet(), amount, amount, id, amount);
        if (row == null) throw new IllegalStateException("insufficient balance or wallet not found");
    }

    List<Wallet> all() {
        return db.list("""
                SELECT id, user_id, currency_id, available_balance, locked_balance, created_at, updated_at
                FROM wallets ORDER BY created_at DESC
                """, Wallets::map);
    }

    List<WealthSummary> wealth(UUID userId) {
        return db.list("""
                SELECT currency_id, currency_name, available_balance, locked_balance, total_balance
                FROM sp_get_user_wealth_summary(?)
                """, rs -> {
            WealthSummary s = new WealthSummary();
            s.currencyId = rs.str("currency_id");
            s.currencyName = rs.str("currency_name");
            s.availableBalance = rs.dbl("available_balance");
            s.lockedBalance = rs.dbl("locked_balance");
            s.totalBalance = rs.dbl("total_balance");
            return s;
        }, userId);
    }

    List<WalletInfo> detailed(UUID userId) {
        return db.list("""
                SELECT w.id, w.currency_id, c.name, w.available_balance, w.locked_balance,
                       (w.available_balance + w.locked_balance) AS total_balance,
                       TO_CHAR(w.created_at, 'YYYY-MM-DD HH24:MI:SS') AS created_at
                FROM wallets w LEFT JOIN currencies c ON w.currency_id = c.id
                WHERE w.user_id = ? ORDER BY w.created_at ASC
                """, rs -> {
            WalletInfo i = new WalletInfo();
            i.walletId = rs.uuid("id");
            i.currencyId = rs.str("currency_id");
            String name = rs.str("name");
            i.currencyName = name == null ? i.currencyId : name;
            i.availableBalance = rs.dbl("available_balance");
            i.lockedBalance = rs.dbl("locked_balance");
            i.totalBalance = rs.dbl("total_balance");
            i.createdAt = rs.str("created_at");
            return i;
        }, userId);
    }

    static Wallet map(Db.Row rs) throws java.sql.SQLException {
        Wallet w = new Wallet();
        w.id = rs.uuid("id");
        w.userId = rs.uuid("user_id");
        w.currencyId = rs.str("currency_id");
        w.availableBalance = rs.dbl("available_balance");
        w.lockedBalance = rs.dbl("locked_balance");
        w.createdAt = rs.time("created_at");
        w.updatedAt = rs.time("updated_at");
        return w;
    }
}

final class TxRepo {
    final Db db;

    TxRepo(Db db) {
        this.db = db;
    }

    void create(Transaction tx) {
        if (tx.id == null) tx.id = UUID.randomUUID();
        Transaction row = db.one("""
                INSERT INTO transactions (id, sender_id, receiver_id, amount, status, origin_planet, destination_planet, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id, created_at, updated_at
                """, rs -> {
            Transaction t = new Transaction();
            t.id = rs.uuid("id");
            t.createdAt = rs.time("created_at");
            t.updatedAt = rs.time("updated_at");
            return t;
        }, tx.id, tx.senderId, tx.receiverId, tx.amount, tx.status, tx.originPlanet, tx.destinationPlanet, tx.createdAt, tx.updatedAt);
        if (row != null) {
            tx.id = row.id;
            tx.createdAt = row.createdAt;
            tx.updatedAt = row.updatedAt;
        }
    }

    void settle(UUID txId, UUID senderWallet, UUID receiverWallet, double amount, String currency) {
        try (Connection c = db.conn()) {
            c.setAutoCommit(false);
            try {
                try (PreparedStatement ps = c.prepareStatement(
                        "UPDATE wallets SET locked_balance = locked_balance - ? WHERE id = ? AND locked_balance >= ?")) {
                    ps.setDouble(1, amount);
                    ps.setObject(2, senderWallet);
                    ps.setDouble(3, amount);
                    if (ps.executeUpdate() == 0) throw new IllegalStateException("insufficient locked balance or wallet not found for sender");
                }
                try (PreparedStatement ps = c.prepareStatement(
                        "UPDATE wallets SET available_balance = available_balance + ? WHERE id = ?")) {
                    ps.setDouble(1, amount);
                    ps.setObject(2, receiverWallet);
                    if (ps.executeUpdate() == 0) throw new IllegalStateException("receiver wallet not found");
                }
                try (PreparedStatement ps = c.prepareStatement("UPDATE transactions SET status = 'settled' WHERE id = ?")) {
                    ps.setObject(1, txId);
                    ps.executeUpdate();
                }
                c.commit();
                System.out.println("[Settlement] Transaction " + txId + " settled: " + amount + " " + currency);
            } catch (Exception e) {
                c.rollback();
                throw e instanceof RuntimeException re ? re : new RuntimeException(e);
            } finally {
                c.setAutoCommit(true);
            }
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("failed to settle: " + e.getMessage(), e);
        }
    }

    void voidTx(UUID txId, UUID senderWallet, double amount, String currency) {
        try (Connection c = db.conn()) {
            c.setAutoCommit(false);
            try {
                try (PreparedStatement ps = c.prepareStatement(
                        "UPDATE wallets SET locked_balance = locked_balance - ? WHERE id = ? AND locked_balance >= ?")) {
                    ps.setDouble(1, amount);
                    ps.setObject(2, senderWallet);
                    ps.setDouble(3, amount);
                    if (ps.executeUpdate() == 0) throw new IllegalStateException("insufficient locked balance or wallet not found");
                }
                try (PreparedStatement ps = c.prepareStatement(
                        "UPDATE wallets SET available_balance = available_balance + ? WHERE id = ?")) {
                    ps.setDouble(1, amount);
                    ps.setObject(2, senderWallet);
                    if (ps.executeUpdate() == 0) throw new IllegalStateException("sender wallet not found");
                }
                try (PreparedStatement ps = c.prepareStatement("UPDATE transactions SET status = 'failed' WHERE id = ?")) {
                    ps.setObject(1, txId);
                    ps.executeUpdate();
                }
                c.commit();
                System.out.println("[Void] Transaction " + txId + " voided: " + amount + " " + currency);
            } catch (Exception e) {
                c.rollback();
                throw e instanceof RuntimeException re ? re : new RuntimeException(e);
            } finally {
                c.setAutoCommit(true);
            }
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("failed to void: " + e.getMessage(), e);
        }
    }

    Transaction get(UUID id) {
        return db.one("""
                SELECT id, sender_id, receiver_id, amount, status, origin_planet, destination_planet, created_at, updated_at
                FROM transactions WHERE id = ?
                """, TxRepo::map, id);
    }

    List<Transaction> all() {
        return db.list("""
                SELECT id, sender_id, receiver_id, amount, status, origin_planet, destination_planet, created_at, updated_at
                FROM transactions ORDER BY created_at DESC
                """, TxRepo::map);
    }

    UUID initiate(UUID sender, UUID receiver, double amount, String currency, String origin, String dest) {
        UUID id = db.one("SELECT sp_transfer_funds(?, ?, ?, ?, ?, ?)", rs -> rs.uuid("sp_transfer_funds"),
                sender, receiver, amount, currency, origin, dest);
        if (id == null) throw new IllegalStateException("transfer failed");
        return id;
    }

    boolean settleProc(UUID id) {
        Boolean v = db.one("SELECT sp_settle_transaction(?)", rs -> rs.bool("sp_settle_transaction"), id);
        return Boolean.TRUE.equals(v);
    }

    boolean voidProc(UUID id) {
        Boolean v = db.one("SELECT sp_void_transaction(?)", rs -> rs.bool("sp_void_transaction"), id);
        return Boolean.TRUE.equals(v);
    }

    List<TxRecord> history(UUID userId) {
        return db.list("""
                SELECT transaction_id, transaction_type, other_party_username, amount, status, planet, created_at, updated_at
                FROM v_user_transaction_history WHERE user_id = ? ORDER BY created_at DESC LIMIT 50
                """, rs -> {
            TxRecord r = new TxRecord();
            r.transactionId = rs.str("transaction_id");
            r.transactionType = rs.str("transaction_type");
            String other = rs.str("other_party_username");
            r.otherPartyUsername = other == null ? "unknown" : other;
            r.amount = rs.dbl("amount");
            r.status = rs.str("status");
            r.planet = rs.str("planet");
            r.createdAt = rs.time("created_at");
            r.updatedAt = rs.time("updated_at");
            return r;
        }, userId);
    }

    List<StatusHist> statusHistory(UUID txId) {
        return db.list("""
                SELECT history_id, COALESCE(previous_status, '') AS previous_status, current_status, changed_by, changed_at
                FROM v_transaction_status_history WHERE transaction_id = ? ORDER BY changed_at ASC
                """, rs -> {
            StatusHist h = new StatusHist();
            h.historyId = rs.str("history_id");
            h.previousStatus = rs.str("previous_status");
            h.currentStatus = rs.str("current_status");
            h.changedBy = rs.str("changed_by");
            h.changedAt = rs.time("changed_at");
            return h;
        }, txId);
    }

    void setStatus(UUID id, String status) {
        db.exec("UPDATE transactions SET status = ? WHERE id = ?", status, id);
    }

    static Transaction map(Db.Row rs) throws java.sql.SQLException {
        Transaction t = new Transaction();
        t.id = rs.uuid("id");
        t.senderId = rs.uuid("sender_id");
        t.receiverId = rs.uuid("receiver_id");
        t.amount = rs.dbl("amount");
        t.status = rs.str("status");
        t.originPlanet = rs.str("origin_planet");
        t.destinationPlanet = rs.str("destination_planet");
        t.createdAt = rs.time("created_at");
        t.updatedAt = rs.time("updated_at");
        return t;
    }
}

final class Schema {
    static void init(Db db) {
        Boolean present = db.one(
                "SELECT EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'users') AS present",
                rs -> rs.bool("present"));
        if (Boolean.TRUE.equals(present)) return;
        db.script(Db.resource("schema_enhanced.sql"));
        db.script(Db.resource("procedures.sql"));
        db.script(Db.resource("views.sql"));
    }

    static void risk(Db db) {
        db.script(Db.resource("migrations/003_risk.sql"));
    }
}

final class Seed {
    static void currencies(Db db) {
        Object[][] rows = {
                {"EARTH", "Earth Credits", "Earth", "EC", 8},
                {"MARS", "Mars Tokens", "Mars", "MT", 8},
                {"VENUS", "Venus Drachma", "Venus", "VD", 8},
                {"JUPITER", "Jupiter Juno", "Jupiter", "JJ", 8},
                {"SATURN", "Saturn Saturn", "Saturn", "SS", 8},
                {"MERCURY", "Mercury Mark", "Mercury", "MM", 8},
                {"MOON", "Lunar Lunes", "Moon", "LL", 8},
                {"ASTEROID", "Asteroid Credits", "Asteroid Belt", "AC", 8}
        };
        for (Object[] c : rows) {
            db.exec("""
                    INSERT INTO currencies (id, name, planet_name, symbol, decimals, is_active)
                    VALUES (?, ?, ?, ?, ?, TRUE) ON CONFLICT (id) DO NOTHING
                    """, c[0], c[1], c[2], c[3], c[4]);
        }
        System.out.println("Currencies seeded");
    }
}
