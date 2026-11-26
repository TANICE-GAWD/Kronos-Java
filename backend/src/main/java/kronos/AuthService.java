package kronos;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.interfaces.DecodedJWT;
import org.mindrot.jbcrypt.BCrypt;

import java.time.Instant;
import java.util.Date;
import java.util.Set;

final class AuthService {
    final Users users;
    final Wallets wallets;
    final String jwtSecret;

    AuthService(Users users, Wallets wallets, String jwtSecret) {
        this.users = users;
        this.wallets = wallets;
        this.jwtSecret = jwtSecret;
    }

    void register(String username, String password, String homePlanet) {
        if (username == null || username.isEmpty() || password == null || password.isEmpty() || homePlanet == null || homePlanet.isEmpty()) {
            throw new IllegalArgumentException("username, password, and home_planet cannot be empty");
        }
        String hash = BCrypt.hashpw(password, BCrypt.gensalt(10));
        Instant now = Instant.now();
        User user = new User();
        user.username = username;
        user.passwordHash = hash;
        user.homePlanet = homePlanet;
        user.createdAt = now;
        user.updatedAt = now;
        users.create(user);
        String currency = Money.currencyForPlanet(homePlanet);
        if (!Set.of("EARTH", "MARS", "VENUS", "JUPITER", "SATURN", "MERCURY", "MOON", "ASTEROID").contains(currency)) {
            currency = "EARTH";
        }
        Wallet wallet = new Wallet();
        wallet.userId = user.id;
        wallet.currencyId = currency;
        wallet.availableBalance = 1000;
        wallet.lockedBalance = 0;
        wallet.createdAt = now;
        wallet.updatedAt = now;
        wallets.create(wallet);
    }

    Login login(String username, String password) {
        if (username == null || username.isEmpty() || password == null || password.isEmpty()) {
            throw new IllegalArgumentException("invalid username or password");
        }
        User user = users.byUsername(username);
        if (user == null || !BCrypt.checkpw(password, user.passwordHash)) {
            throw new IllegalArgumentException("invalid username or password");
        }
        return new Login(token(user), user);
    }

    String token(User user) {
        Instant exp = Instant.now().plusSeconds(24 * 3600);
        return JWT.create()
                .withClaim("user_id", user.id.toString())
                .withClaim("username", user.username)
                .withIssuedAt(new Date())
                .withExpiresAt(Date.from(exp))
                .sign(Algorithm.HMAC256(jwtSecret));
    }

    Claims verify(String token) {
        DecodedJWT jwt = JWT.require(Algorithm.HMAC256(jwtSecret)).build().verify(token);
        return new Claims(jwt.getClaim("user_id").asString(), jwt.getClaim("username").asString());
    }

    record Login(String token, User user) {}

    record Claims(String userId, String username) {}
}
