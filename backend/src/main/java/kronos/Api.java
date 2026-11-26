package kronos;

import io.javalin.Javalin;
import io.javalin.http.Context;
import io.javalin.http.HandlerType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class Api {
    static Javalin create(AuthService auth, Users users, Wallets wallets, TxRepo txs, Ledger ledger,
                           TransferService transfers, Desk desk, RiskClient risk, Simulator sim, Hub hub, Scheduler scheduler) {
        Set<String> admins = admins();
        Javalin app = Javalin.create(cfg -> cfg.showJavalinBanner = false);
        app.before(ctx -> {
            String origin = ctx.header("Origin");
            if (origin != null && (origin.startsWith("http://localhost:") || origin.startsWith("http://127.0.0.1:") || origin.endsWith(".vercel.app"))) {
                ctx.header("Access-Control-Allow-Origin", origin);
                ctx.header("Vary", "Origin");
                ctx.header("Access-Control-Allow-Credentials", "true");
                ctx.header("Access-Control-Allow-Headers", "Content-Type, Authorization");
                ctx.header("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS");
                ctx.header("Access-Control-Expose-Headers", "Content-Length");
                ctx.header("Access-Control-Max-Age", "43200");
            }
            if (ctx.method() == HandlerType.OPTIONS) {
                ctx.status(204);
                ctx.skipRemainingHandlers();
            }
        });
        app.post("/api/register", ctx -> {
            RegisterBody req = Json.read(ctx.body(), RegisterBody.class);
            if (req == null || blank(req.username) || blank(req.password) || blank(req.homePlanet)
                    || req.username.trim().length() < 3 || req.username.trim().length() > 255
                    || req.password.length() < 8 || req.homePlanet.trim().length() > 100) {
                send(ctx, 400, Map.of("error", "Invalid request"));
                return;
            }
            try {
                auth.register(req.username.trim(), req.password, req.homePlanet.trim());
                send(ctx, 201, Map.of("message", "User registered successfully"));
            } catch (Exception e) {
                if (e.getMessage() != null && e.getMessage().contains("username already exists")) {
                    send(ctx, 409, Map.of("error", "Username already exists"));
                } else {
                    send(ctx, 400, Map.of("error", "Registration failed: " + e.getMessage()));
                }
            }
        });
        app.post("/api/login", ctx -> {
            LoginBody req = Json.read(ctx.body(), LoginBody.class);
            if (req == null || blank(req.username) || blank(req.password)) {
                send(ctx, 400, Map.of("error", "Invalid request"));
                return;
            }
            try {
                AuthService.Login login = auth.login(req.username.trim(), req.password);
                Map<String, Object> body = new LinkedHashMap<>();
                body.put("token", login.token());
                body.put("expiry", "24h");
                body.put("user_id", login.user().id.toString());
                body.put("username", login.user().username);
                body.put("home_planet", login.user().homePlanet);
                send(ctx, 200, body);
            } catch (Exception e) {
                send(ctx, 401, Map.of("error", "Invalid username or password"));
            }
        });
        app.get("/api/users/search", ctx -> {
            String q = ctx.queryParam("q");
            if (q == null) q = "";
            int limit = q.isEmpty() ? 20 : 5;
            try {
                List<Map<String, String>> results = new ArrayList<>();
                for (User u : users.search(q, limit)) {
                    results.add(Map.of("username", u.username, "home_planet", u.homePlanet == null ? "" : u.homePlanet));
                }
                send(ctx, 200, Map.of("results", results));
            } catch (Exception e) {
                send(ctx, 500, Map.of("error", "Search failed: " + e.getMessage()));
            }
        });
        app.post("/api/sim/reset", ctx -> {
            try {
                desk.clearSimulated();
            } catch (Exception e) {
                send(ctx, 500, Map.of("error", "clear database: " + e.getMessage()));
                return;
            }
            sim.stop();
            try {
                sim.resetWarmed();
            } catch (Exception e) {
                System.out.println("[Sim] failed to reset risk service: " + e.getMessage());
            }
            send(ctx, 200, Map.of("status", "ok", "message", "all simulated past runs data cleared entirely"));
        });

        app.post("/api/transfer", ctx -> {
            if (!pass(ctx, auth, false, admins)) return;
            TransferRequest req = Json.read(ctx.body(), TransferRequest.class);
            if (req == null || blank(req.receiverUsername) || req.amount == null || req.amount <= 0 || blank(req.currencyId)) {
                send(ctx, 400, Map.of("error", "Invalid request"));
                return;
            }
            UUID id = uid(ctx);
            if (id == null) {
                send(ctx, 401, Map.of("error", "unauthorized: missing user ID"));
                return;
            }
            Executed ex = transfers.execute(id, req, new ExecOptions());
            if (ex.error != null) send(ctx, ex.status, Map.of("error", ex.error));
            else send(ctx, ex.status, ex.body);
        });
        app.get("/api/me", ctx -> {
            if (!pass(ctx, auth, false, admins)) return;
            String name = ctx.attribute("username");
            String id = ctx.attribute("userID");
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("id", id);
            body.put("username", name);
            body.put("is_analyst", admins.contains(name));
            send(ctx, 200, body);
        });
        app.get("/api/balance/{userID}", ctx -> {
            if (!pass(ctx, auth, false, admins)) return;
            try {
                Ledger.Snapshot snap = ledger.snapshot(ctx.pathParam("userID"));
                Map<String, Object> body = new LinkedHashMap<>();
                body.put("user", ctx.pathParam("userID"));
                body.put("available", snap.available());
                body.put("escrow", snap.escrow());
                send(ctx, 200, body);
            } catch (Exception e) {
                send(ctx, 404, Map.of("error", e.getMessage()));
            }
        });
        app.get("/api/history/{userID}", ctx -> {
            if (!pass(ctx, auth, false, admins)) return;
            List<Ledger.LedgerEntry> history = ledger.history(ctx.pathParam("userID"));
            history.sort((a, b) -> {
                if (a.timestamp == null || b.timestamp == null) return 0;
                return b.timestamp.compareTo(a.timestamp);
            });
            send(ctx, 200, history);
        });
        app.get("/api/user/me/wealth", ctx -> {
            if (!pass(ctx, auth, false, admins)) return;
            UUID id = uid(ctx);
            if (id == null) {
                send(ctx, 401, Map.of("error", "unauthorized: missing user ID"));
                return;
            }
            try {
                List<WealthSummary> rows = wallets.wealth(id);
                double total = 0;
                for (WealthSummary s : rows) total += s.totalBalance;
                Map<String, Object> body = new LinkedHashMap<>();
                body.put("user_id", id);
                body.put("currencies", rows);
                body.put("total", total);
                send(ctx, 200, body);
            } catch (Exception e) {
                send(ctx, 500, Map.of("error", "failed to retrieve wealth summary"));
            }
        });
        app.get("/api/user/me/wallets-detailed", ctx -> {
            if (!pass(ctx, auth, false, admins)) return;
            UUID id = uid(ctx);
            if (id == null) {
                send(ctx, 401, Map.of("error", "unauthorized: missing user ID"));
                return;
            }
            try {
                List<WalletInfo> rows = wallets.detailed(id);
                double total = 0;
                Set<String> currencies = new java.util.HashSet<>();
                for (WalletInfo w : rows) {
                    total += w.totalBalance;
                    currencies.add(w.currencyId);
                }
                Map<String, Object> body = new LinkedHashMap<>();
                body.put("user_id", id);
                body.put("wallets", rows);
                body.put("total", total);
                body.put("currency_count", currencies.size());
                send(ctx, 200, body);
            } catch (Exception e) {
                send(ctx, 500, Map.of("error", "failed to retrieve wallet information"));
            }
        });
        app.get("/api/user/me/transactions", ctx -> {
            if (!pass(ctx, auth, false, admins)) return;
            UUID id = uid(ctx);
            if (id == null) {
                send(ctx, 401, Map.of("error", "unauthorized: missing user ID"));
                return;
            }
            try {
                List<TxRecord> rows = txs.history(id);
                Map<String, Object> body = new LinkedHashMap<>();
                body.put("user_id", id);
                body.put("transactions", rows);
                body.put("count", rows.size());
                send(ctx, 200, body);
            } catch (Exception e) {
                send(ctx, 500, Map.of("error", "failed to retrieve transaction history"));
            }
        });
        app.get("/api/transactions/{txID}/status-history", ctx -> {
            if (!pass(ctx, auth, false, admins)) return;
            UUID id;
            try {
                id = UUID.fromString(ctx.pathParam("txID"));
            } catch (Exception e) {
                send(ctx, 400, Map.of("error", "invalid transaction ID"));
                return;
            }
            try {
                List<StatusHist> rows = txs.statusHistory(id);
                Map<String, Object> body = new LinkedHashMap<>();
                body.put("transaction_id", id);
                body.put("history", rows);
                send(ctx, 200, body);
            } catch (Exception e) {
                send(ctx, 500, Map.of("error", "failed to retrieve status history"));
            }
        });

        app.get("/api/fraud/queue", ctx -> {
            if (!pass(ctx, auth, true, admins)) return;
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("held", desk.heldCases());
            body.put("alerts", desk.alertList());
            send(ctx, 200, body);
        });
        app.get("/api/fraud/stats", ctx -> { if (!pass(ctx, auth, true, admins)) return; send(ctx, 200, desk.stats()); });
        app.get("/api/fraud/model", ctx -> {
            if (!pass(ctx, auth, true, admins)) return;
            if (risk == null) {
                send(ctx, 503, Map.of("error", "risk service not configured"));
                return;
            }
            try {
                send(ctx, 200, risk.model());
            } catch (Exception e) {
                send(ctx, 502, Map.of("error", e.getMessage() == null ? "risk service error" : e.getMessage()));
            }
        });
        app.get("/api/fraud/case/{txID}", ctx -> {
            if (!pass(ctx, auth, true, admins)) return;
            UUID id;
            try {
                id = UUID.fromString(ctx.pathParam("txID"));
            } catch (Exception e) {
                send(ctx, 400, Map.of("error", "invalid transaction id"));
                return;
            }
            Case c = desk.get(id);
            if (c == null) {
                send(ctx, 404, Map.of("error", "case not found"));
                return;
            }
            List<HistoryPoint> history = List.of();
            List<GraphEdge> edges = List.of();
            try {
                history = transfers.db.list("""
                        SELECT t.id::text AS tx_id, t.amount, u.username AS receiver, t.status, t.created_at
                        FROM transactions t JOIN users u ON u.id = t.receiver_id
                        WHERE t.sender_id = ? ORDER BY t.created_at DESC LIMIT 20
                        """, rs -> {
                    HistoryPoint h = new HistoryPoint();
                    h.txId = rs.str("tx_id");
                    h.amount = rs.dbl("amount");
                    h.receiver = rs.str("receiver");
                    h.status = rs.str("status");
                    h.createdAt = rs.time("created_at");
                    return h;
                }, c.senderId);
                edges = transfers.db.list("""
                        WITH hub AS (SELECT unnest(ARRAY[?::uuid, ?::uuid]) AS id),
                        ring AS (
                            SELECT id FROM hub
                            UNION SELECT receiver_id FROM transactions WHERE sender_id IN (SELECT id FROM hub) AND created_at > now() - interval '1 day'
                            UNION SELECT sender_id FROM transactions WHERE receiver_id IN (SELECT id FROM hub) AND created_at > now() - interval '1 day'
                        )
                        SELECT s.username AS from_user, r.username AS to_user, SUM(t.amount) AS amount, COUNT(*) AS count
                        FROM transactions t JOIN users s ON s.id = t.sender_id JOIN users r ON r.id = t.receiver_id
                        WHERE t.sender_id IN (SELECT id FROM ring) AND t.receiver_id IN (SELECT id FROM ring)
                          AND t.created_at > now() - interval '1 day'
                        GROUP BY s.username, r.username ORDER BY SUM(t.amount) DESC LIMIT 60
                        """, rs -> {
                    GraphEdge g = new GraphEdge();
                    g.from = rs.str("from_user");
                    g.to = rs.str("to_user");
                    g.amount = rs.dbl("amount");
                    g.count = rs.integer("count");
                    return g;
                }, c.senderId, c.receiverId);
            } catch (Exception e) {
                System.out.println("[FraudCase] " + e.getMessage());
            }
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("case", c);
            body.put("history", history);
            body.put("graph", edges);
            send(ctx, 200, body);
        });
        app.post("/api/fraud/{txID}/release", ctx -> { if (!pass(ctx, auth, true, admins)) return; decide(ctx, transfers, "release"); });
        app.post("/api/fraud/{txID}/block", ctx -> { if (!pass(ctx, auth, true, admins)) return; decide(ctx, transfers, "block"); });
        app.post("/api/sim/seed", ctx -> {
            if (!pass(ctx, auth, true, admins)) return;
            SeedBody body = Json.read(ctx.body(), SeedBody.class);
            int n = body == null || body.n == null || body.n <= 0 ? Simulator.DEFAULT_BOTS : body.n;
            if (n > 1000) n = 1000;
            try {
                sim.seed(n);
                send(ctx, 202, sim.status());
            } catch (Exception e) {
                send(ctx, 409, Map.of("error", e.getMessage()));
            }
        });
        app.post("/api/sim/start", ctx -> {
            if (!pass(ctx, auth, true, admins)) return;
            StartRequest req = Json.read(ctx.body(), StartRequest.class);
            if (req == null) req = new StartRequest();
            try {
                desk.clearSimulated();
            } catch (Exception e) {
                System.out.println("[Sim] failed to clear simulated cases: " + e.getMessage());
            }
            try {
                sim.start(req);
                send(ctx, 202, sim.status());
            } catch (Exception e) {
                send(ctx, 409, Map.of("error", e.getMessage()));
            }
        });
        app.post("/api/sim/stop", ctx -> {
            if (!pass(ctx, auth, true, admins)) return;
            sim.stop();
            send(ctx, 200, sim.status());
        });
        app.get("/api/sim/status", ctx -> { if (!pass(ctx, auth, true, admins)) return; send(ctx, 200, sim.status()); });

        app.ws("/ws", ws -> {
            ws.onConnect(ctx -> {
                hub.clients.add(ctx);
                StateUpdate u = new StateUpdate();
                u.packets.putAll(scheduler.state());
                u.timestamp = System.currentTimeMillis();
                try {
                    ctx.send(Json.write(hub.enrich(u)));
                } catch (Exception e) {
                    System.out.println("Error sending initial state: " + e.getMessage());
                }
            });
            ws.onClose(ctx -> hub.clients.remove(ctx));
            ws.onMessage(ctx -> System.out.println("Received: " + ctx.message()));
        });
        return app;
    }

    static void decide(Context ctx, TransferService transfers, String decision) {
        UUID id;
        try {
            id = UUID.fromString(ctx.pathParam("txID"));
        } catch (Exception e) {
            send(ctx, 400, Map.of("error", "invalid transaction id"));
            return;
        }
        NoteBody body = Json.read(ctx.body(), NoteBody.class);
        String note = body == null ? "" : body.note;
        Case c = transfers.desk.take(id);
        if (c == null) {
            send(ctx, 404, Map.of("error", "transaction is not waiting for review"));
            return;
        }
        try {
            if ("release".equals(decision)) transfers.release(c);
            else transfers.block(c);
        } catch (Exception e) {
            transfers.desk.restore(c);
            send(ctx, 500, Map.of("error", e.getMessage() == null ? "decision failed" : e.getMessage()));
            return;
        }
        UUID reviewer = null;
        try {
            String s = ctx.attribute("userID");
            if (s != null) reviewer = UUID.fromString(s);
        } catch (Exception ignored) {
        }
        boolean frozen = transfers.desk.decide(c, decision, reviewer, note);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("tx_id", id);
        out.put("decision", decision);
        out.put("status", c.status);
        out.put("sender_frozen", frozen);
        send(ctx, 200, out);
    }

    static boolean pass(Context ctx, AuthService auth, boolean analyst, Set<String> admins) {
        String header = ctx.header("Authorization");
        if (header == null || header.isBlank()) {
            send(ctx, 401, Map.of("error", "missing authorization header"));
            return false;
        }
        String[] parts = header.split(" ", 2);
        if (parts.length != 2 || !"Bearer".equals(parts[0])) {
            send(ctx, 401, Map.of("error", "invalid authorization header format"));
            return false;
        }
        try {
            AuthService.Claims claims = auth.verify(parts[1]);
            ctx.attribute("userID", claims.userId());
            ctx.attribute("username", claims.username());
        } catch (Exception e) {
            send(ctx, 401, Map.of("error", "invalid or expired token"));
            return false;
        }
        if (analyst) {
            String name = ctx.attribute("username");
            if (name == null || !admins.contains(name)) {
                send(ctx, 403, Map.of("error", "fraud desk is for analysts only"));
                return false;
            }
        }
        return true;
    }

    static Set<String> admins() {
        String raw = App.Env.get("ADMIN_USERNAMES");
        if (raw == null || raw.isBlank()) raw = "analyst";
        Set<String> out = new java.util.LinkedHashSet<>();
        for (String u : raw.split(",")) {
            u = u.trim();
            if (!u.isEmpty()) out.add(u);
        }
        return out;
    }

    static UUID uid(Context ctx) {
        try {
            String s = ctx.attribute("userID");
            if (s == null || s.isBlank()) return null;
            return UUID.fromString(s);
        } catch (Exception e) {
            return null;
        }
    }

    static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    static void send(Context ctx, int status, Object body) {
        ctx.status(status).contentType("application/json").result(Json.write(body));
    }

    static final class RegisterBody {
        public String username;
        public String password;
        @com.fasterxml.jackson.annotation.JsonProperty("home_planet") public String homePlanet;
    }

    static final class LoginBody {
        public String username;
        public String password;
    }

    static final class NoteBody {
        public String note;
    }

    static final class SeedBody {
        public Integer n;
    }
}
