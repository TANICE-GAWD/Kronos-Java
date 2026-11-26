package kronos;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class User {
    public UUID id;
    public String username;
    @JsonIgnore public String passwordHash;
    @JsonProperty("home_planet") public String homePlanet;
    @JsonProperty("created_at") public Instant createdAt;
    @JsonProperty("updated_at") public Instant updatedAt;
}

final class Wallet {
    public UUID id;
    @JsonProperty("user_id") public UUID userId;
    @JsonProperty("currency_id") public String currencyId;
    @JsonProperty("available_balance") public double availableBalance;
    @JsonProperty("locked_balance") public double lockedBalance;
    @JsonProperty("created_at") public Instant createdAt;
    @JsonProperty("updated_at") public Instant updatedAt;
}

final class Transaction {
    static final String PENDING = "pending";
    static final String SETTLED = "settled";
    static final String FAILED = "failed";

    public UUID id;
    @JsonProperty("sender_id") public UUID senderId;
    @JsonProperty("receiver_id") public UUID receiverId;
    public double amount;
    public String status;
    @JsonProperty("origin_planet") public String originPlanet;
    @JsonProperty("destination_planet") public String destinationPlanet;
    @JsonProperty("created_at") public Instant createdAt;
    @JsonProperty("updated_at") public Instant updatedAt;
}

final class Point {
    public double x;
    public double y;
    public double z;

    Point() {}

    Point(double x, double y, double z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    Point copy() {
        return new Point(x, y, z);
    }
}

final class Payload {
    public double amount;
    @JsonProperty("currency_id") public String currencyId;
    @JsonProperty("sender_wallet_id") public UUID senderWalletId;
    @JsonProperty("receiver_wallet_id") public UUID receiverWalletId;
}

final class Reason {
    public String code;
    public String text;
    public double weight;
}

final class Packet {
    public UUID id;
    @JsonProperty("sender_id") public UUID senderId;
    @JsonProperty("receiver_id") public UUID receiverId;
    public Point start;
    public Point end;
    @JsonProperty("origin_planet") public String originPlanet;
    @JsonProperty("destination_planet") public String destinationPlanet;
    @JsonProperty("current_pos") public Point currentPos;
    public Payload payload;
    @JsonProperty("launch_time") public Instant launchTime;
    public String status;
    @JsonProperty("dilationfactor") public double dilationFactor;
    public double velocity;
    @JsonProperty("travel_t") public double travelT;
    @JsonProperty("risk_score") public double riskScore;
    @JsonProperty("risk_band")
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    public String riskBand;
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    public List<Reason> reasons;

    static final String ACTIVE = "active";
    static final String STALLED = "stalled";
    static final String DESTROYED = "destroyed";
    static final String SETTLED = "settled";

    Packet copy() {
        Packet c = new Packet();
        c.id = id;
        c.senderId = senderId;
        c.receiverId = receiverId;
        c.start = start == null ? null : start.copy();
        c.end = end == null ? null : end.copy();
        c.originPlanet = originPlanet;
        c.destinationPlanet = destinationPlanet;
        c.currentPos = currentPos == null ? null : currentPos.copy();
        c.payload = payload;
        c.launchTime = launchTime;
        c.status = status;
        c.dilationFactor = dilationFactor;
        c.velocity = velocity;
        c.travelT = travelT;
        c.riskScore = riskScore;
        c.riskBand = riskBand;
        c.reasons = reasons;
        return c;
    }

    static double distance(Point a, Point b) {
        double dx = b.x - a.x;
        double dy = b.y - a.y;
        double dz = b.z - a.z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}

final class StateUpdate {
    public long timestamp;
    public Map<UUID, Packet> packets = new LinkedHashMap<>();
    public Map<String, Object> wallets = new LinkedHashMap<>();
    public List<Map<String, Object>> transactions = new ArrayList<>();
    public Map<UUID, Map<String, Object>> users = new LinkedHashMap<>();
    public List<Object> held = new ArrayList<>();
    public List<Object> alerts = new ArrayList<>();
    @JsonProperty("riskStats")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public Stats riskStats;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public SimStatus sim;
}

final class WealthSummary {
    @JsonProperty("CurrencyID") public String currencyId;
    @JsonProperty("CurrencyName") public String currencyName;
    @JsonProperty("AvailableBalance") public double availableBalance;
    @JsonProperty("LockedBalance") public double lockedBalance;
    @JsonProperty("TotalBalance") public double totalBalance;
}

final class WalletInfo {
    @JsonProperty("WalletID") public UUID walletId;
    @JsonProperty("CurrencyID") public String currencyId;
    @JsonProperty("CurrencyName") public String currencyName;
    @JsonProperty("AvailableBalance") public double availableBalance;
    @JsonProperty("LockedBalance") public double lockedBalance;
    @JsonProperty("TotalBalance") public double totalBalance;
    @JsonProperty("CreatedAt") public String createdAt;
}

final class TxRecord {
    @JsonProperty("transaction_id") public String transactionId;
    @JsonProperty("transaction_type") public String transactionType;
    @JsonProperty("other_party_username") public String otherPartyUsername;
    public double amount;
    public String status;
    public String planet;
    @JsonProperty("created_at") public Instant createdAt;
    @JsonProperty("updated_at") public Instant updatedAt;
}

final class StatusHist {
    @JsonProperty("history_id") public String historyId;
    @JsonProperty("previous_status") public String previousStatus;
    @JsonProperty("current_status") public String currentStatus;
    @JsonProperty("changed_by") public String changedBy;
    @JsonProperty("changed_at") public Instant changedAt;
}

final class Money {
    static String currencyForPlanet(String planetName) {
        String n = planetName == null ? "" : planetName.trim().toLowerCase();
        return switch (n) {
            case "earth" -> "EARTH";
            case "mars" -> "MARS";
            case "venus" -> "VENUS";
            case "jupiter" -> "JUPITER";
            case "saturn" -> "SATURN";
            case "mercury" -> "MERCURY";
            case "moon" -> "MOON";
            case "asteroid", "asteroid belt" -> "ASTEROID";
            default -> planetName == null ? "" : planetName.toUpperCase();
        };
    }
}
