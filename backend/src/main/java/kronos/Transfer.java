package kronos;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class TransferRequest {
    @JsonProperty("receiver_username") public String receiverUsername;
    public Double amount;
    @JsonProperty("currency_id") public String currencyId;
}

final class TransferRisk {
    public double score;
    public String band;
    public List<Reason> reasons;
    public String message;
}

final class TransferResult {
    public UUID id;
    public String status;
    public Map<String, String> sender;
    public Map<String, String> receiver;
    public double amount;
    public String currency;
    @JsonInclude(JsonInclude.Include.NON_NULL) public TransferRisk risk;
}

final class ExecOptions {
    Instant simTime;
    boolean simulated;
    String truth;
}

final class Executed {
    TransferResult body;
    int status;
    String error;

    static Executed ok(TransferResult body, int status) {
        Executed e = new Executed();
        e.body = body;
        e.status = status;
        return e;
    }

    static Executed err(int status, String error) {
        Executed e = new Executed();
        e.status = status;
        e.error = error;
        return e;
    }
}

final class TransferService {
    final Scheduler scheduler;
    final Ledger ledger;
    final Users users;
    final Wallets wallets;
    final TxRepo txs;
    RiskClient scorer;
    final Desk desk;
    final Db db;

    TransferService(Scheduler scheduler, Ledger ledger, Users users, Wallets wallets, TxRepo txs, Desk desk, Db db) {
        this.scheduler = scheduler;
        this.ledger = ledger;
        this.users = users;
        this.wallets = wallets;
        this.txs = txs;
        this.desk = desk;
        this.db = db;
    }

    Executed execute(UUID senderId, TransferRequest req, ExecOptions opt) {
        User sender = users.byId(senderId);
        if (sender == null) return Executed.err(401, "sender account not found");
        if (desk != null && desk.isFrozen(senderId)) {
            return Executed.err(403, "account frozen by the fraud desk after repeated blocked transfers");
        }
        User receiver = users.byUsername(req.receiverUsername == null ? "" : req.receiverUsername.trim());
        if (receiver == null) return Executed.err(404, "receiver not found");
        if (senderId.equals(receiver.id)) return Executed.err(400, "cannot transfer to yourself");
        Instant now = Instant.now();
        Point origin = Physics.position(sender.homePlanet, now);
        if (origin == null) return Executed.err(400, "sender's home planet not found in celestial map");
        Point dest = Physics.position(receiver.homePlanet, now);
        if (dest == null) return Executed.err(400, "receiver's home planet not found in celestial map");
        String currency = req.currencyId == null ? "" : req.currencyId.trim().toUpperCase();
        String receiverCurrency = Money.currencyForPlanet(receiver.homePlanet);
        Wallet senderWallet;
        try {
            var resolved = resolveSender(senderId, currency, req.amount);
            senderWallet = resolved.wallet;
            currency = resolved.currency;
        } catch (Exception e) {
            return Executed.err(400, e.getMessage());
        }
        Wallet receiverWallet;
        try {
            receiverWallet = ensureReceiver(receiver.id, receiverCurrency, now);
        } catch (Exception e) {
            return Executed.err(500, e.getMessage());
        }
        if (senderWallet.availableBalance < req.amount) return Executed.err(400, "insufficient balance");
        double balanceBefore = senderWallet.availableBalance;
        UUID txId = UUID.randomUUID();
        try {
            wallets.lockFunds(senderWallet.id, req.amount);
        } catch (Exception e) {
            return Executed.err(400, "failed to lock funds: " + e.getMessage());
        }
        Transaction tx = new Transaction();
        tx.id = txId;
        tx.senderId = senderId;
        tx.receiverId = receiver.id;
        tx.amount = req.amount;
        tx.status = Transaction.PENDING;
        tx.originPlanet = sender.homePlanet;
        tx.destinationPlanet = receiver.homePlanet;
        tx.createdAt = now;
        tx.updatedAt = now;
        try {
            txs.create(tx);
        } catch (Exception e) {
            return Executed.err(500, "failed to create transaction record");
        }
        Packet p = new Packet();
        p.id = txId;
        p.senderId = senderId;
        p.receiverId = receiver.id;
        p.start = origin;
        p.end = dest;
        p.originPlanet = sender.homePlanet;
        p.destinationPlanet = receiver.homePlanet;
        p.currentPos = origin.copy();
        p.payload = new Payload();
        p.payload.amount = req.amount;
        p.payload.currencyId = receiverCurrency;
        p.payload.senderWalletId = senderWallet.id;
        p.payload.receiverWalletId = receiverWallet.id;
        p.launchTime = now;
        p.status = Packet.ACTIVE;
        p.dilationFactor = 1;
        p.velocity = Physics.SPEED_OF_LIGHT;
        Case c = score(sender, receiver, p, currency, balanceBefore, now, opt);
        p.riskScore = c.score;
        p.riskBand = c.band;
        p.reasons = c.reasons;
        TransferResult res = new TransferResult();
        res.id = txId;
        res.status = "active";
        res.sender = Map.of("id", senderId.toString(), "planet", sender.homePlanet);
        res.receiver = Map.of("id", receiver.id.toString(), "planet", receiver.homePlanet);
        res.amount = req.amount;
        res.currency = receiverCurrency;
        if (!Bands.UNSCORED.equals(c.band)) {
            TransferRisk risk = new TransferRisk();
            risk.score = c.score;
            risk.band = c.band;
            risk.reasons = c.reasons;
            risk.message = bandMessage(c.band);
            res.risk = risk;
        }
        if (Bands.HIGH.equals(c.band)) {
            try {
                txs.setStatus(txId, "held");
            } catch (Exception e) {
                System.out.println("[Transfer] could not mark " + txId + " held: " + e.getMessage());
            }
            c.status = "held";
            record(c);
            res.status = "held";
            System.out.println("[FraudShield] HELD " + txId + " score=" + c.score + " " + sender.username + " -> " + receiver.username + " " + req.amount);
            return Executed.ok(res, 202);
        }
        c.status = Bands.MEDIUM.equals(c.band) ? "watch" : "launched";
        record(c);
        scheduler.add(p);
        System.out.println("[Transfer] Packet launched: " + txId + " from " + sender.homePlanet + " to " + receiver.homePlanet + " (risk " + c.band + " " + c.score + ")");
        return Executed.ok(res, 200);
    }

    String executeSim(UUID senderId, String receiverUsername, double amount, Instant simTime, String truth) {
        User sender = users.byId(senderId);
        if (sender == null) throw new IllegalStateException("sender missing");
        TransferRequest req = new TransferRequest();
        req.receiverUsername = receiverUsername;
        req.amount = amount;
        req.currencyId = Money.currencyForPlanet(sender.homePlanet);
        ExecOptions opt = new ExecOptions();
        opt.simTime = simTime;
        opt.simulated = true;
        opt.truth = truth;
        Executed ex = execute(senderId, req, opt);
        if (ex.error != null) throw new IllegalStateException(ex.error);
        if (ex.body.risk == null) return Bands.UNSCORED;
        return ex.body.risk.band;
    }

    void release(Case c) {
        txs.setStatus(c.txId, Transaction.PENDING);
        Packet p = c.packet;
        Instant now = Instant.now();
        Point origin = Physics.position(p.originPlanet, now);
        if (origin != null) {
            p.start = origin;
            p.currentPos = origin.copy();
        }
        Point dest = Physics.position(p.destinationPlanet, now);
        if (dest != null) p.end = dest;
        p.launchTime = now;
        p.status = Packet.ACTIVE;
        scheduler.add(p);
    }

    void block(Case c) {
        Packet p = c.packet;
        txs.voidTx(p.id, p.payload.senderWalletId, p.payload.amount, p.payload.currencyId);
        try {
            ledger.voidTx(p.id);
        } catch (Exception e) {
            System.out.println("[FraudShield] ledger void (non-fatal): " + e.getMessage());
        }
        txs.setStatus(c.txId, "blocked");
    }

    private void record(Case c) {
        if (desk == null) return;
        desk.record(c);
        if (!Bands.UNSCORED.equals(c.band)) Thread.ofVirtual().start(() -> desk.saveScore(c));
    }

    private Case score(User sender, User receiver, Packet p, String currency, double balance, Instant now, ExecOptions opt) {
        Case c = new Case();
        c.txId = p.id;
        c.senderId = sender.id;
        c.receiverId = receiver.id;
        c.sender = sender.username;
        c.receiver = receiver.username;
        c.amount = p.payload.amount;
        c.currency = currency;
        c.originPlanet = sender.homePlanet;
        c.destinationPlanet = receiver.homePlanet;
        c.band = Bands.UNSCORED;
        c.createdAt = now;
        c.packet = p;
        c.simulated = opt != null && opt.simulated;
        c.truth = opt == null ? null : opt.truth;
        if (scorer == null) return c;
        Instant ts = now;
        if (opt != null && opt.simTime != null) {
            ts = opt.simTime;
            c.simTime = DateTimeFormatter.ISO_INSTANT.format(ts);
        }
        try {
            ScoreRequest req = new ScoreRequest();
            req.txId = p.id.toString();
            req.senderId = sender.id.toString();
            req.receiverId = receiver.id.toString();
            req.amount = p.payload.amount;
            req.currency = currency;
            req.originPlanet = sender.homePlanet;
            req.destinationPlanet = receiver.homePlanet;
            req.timestamp = DateTimeFormatter.ISO_INSTANT.format(ts);
            req.senderBalance = balance;
            if (sender.createdAt != null) req.senderCreatedAt = DateTimeFormatter.ISO_INSTANT.format(sender.createdAt);
            if (receiver.createdAt != null) req.receiverCreatedAt = DateTimeFormatter.ISO_INSTANT.format(receiver.createdAt);
            ScoreResult r = scorer.score(req);
            c.score = r.score;
            c.band = r.band;
            c.reasons = r.reasons == null ? List.of() : r.reasons;
            c.modelVersion = r.modelVersion;
        } catch (Exception e) {
            System.out.println("[FraudShield] risk_unavailable for " + p.id + ": " + e.getMessage() + " (fail-open)");
        }
        return c;
    }

    private Resolved resolveSender(UUID senderId, String currency, double amount) {
        Wallet w = wallets.byUserCurrency(senderId, currency);
        if (w != null) return new Resolved(w, currency);
        List<Wallet> all = wallets.all();
        Wallet pick = null;
        for (Wallet x : all) {
            if (senderId.equals(x.userId) && x.availableBalance >= amount) {
                pick = x;
                break;
            }
        }
        if (pick == null) {
            for (Wallet x : all) {
                if (senderId.equals(x.userId)) {
                    pick = x;
                    break;
                }
            }
        }
        if (pick == null) throw new IllegalStateException("sender does not have any wallet");
        System.out.println("[Transfer] Fallback currency selected for sender " + senderId + ": " + pick.currencyId);
        return new Resolved(pick, pick.currencyId);
    }

    private Wallet ensureReceiver(UUID receiverId, String currency, Instant now) {
        Wallet w = wallets.byUserCurrency(receiverId, currency);
        if (w != null) return w;
        w = new Wallet();
        w.userId = receiverId;
        w.currencyId = currency;
        w.createdAt = now;
        w.updatedAt = now;
        try {
            wallets.create(w);
            return w;
        } catch (Exception e) {
            Wallet again = wallets.byUserCurrency(receiverId, currency);
            if (again == null) throw new IllegalStateException("failed to prepare receiver wallet");
            return again;
        }
    }

    static String bandMessage(String band) {
        if (Bands.HIGH.equals(band)) {
            return "Held for security review. The funds stay reserved until an analyst approves or blocks the transfer.";
        }
        if (Bands.MEDIUM.equals(band)) return "Sent. This transfer looked a little unusual and is being monitored.";
        return "Sent.";
    }

    record Resolved(Wallet wallet, String currency) {}
}

final class HistoryPoint {
    @JsonProperty("tx_id") public String txId;
    public double amount;
    public String receiver;
    public String status;
    @JsonProperty("created_at") public java.time.Instant createdAt;
}

final class GraphEdge {
    public String from;
    public String to;
    public double amount;
    public int count;
}
