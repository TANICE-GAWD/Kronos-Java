package kronos;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import java.io.InputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class Db {
    final HikariDataSource ds;

    private Db(HikariDataSource ds) {
        this.ds = ds;
    }

    static Db open(String raw) {
        HikariConfig cfg = new HikariConfig();
        cfg.setJdbcUrl(toJdbc(raw));
        cfg.setMaximumPoolSize(25);
        cfg.setMinimumIdle(5);
        cfg.setMaxLifetime(300_000);
        cfg.setConnectionTimeout(5_000);
        return new Db(new HikariDataSource(cfg));
    }

    void close() {
        ds.close();
    }

    Connection conn() throws SQLException {
        return ds.getConnection();
    }

    void exec(String sql, Object... args) {
        try (Connection c = conn(); PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, args);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DbException(e);
        }
    }

    <T> T one(String sql, RowMap<T> map, Object... args) {
        try (Connection c = conn(); PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, args);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                return map.map(new Row(rs));
            }
        } catch (SQLException e) {
            throw new DbException(e);
        }
    }

    <T> List<T> list(String sql, RowMap<T> map, Object... args) {
        try (Connection c = conn(); PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, args);
            try (ResultSet rs = ps.executeQuery()) {
                List<T> out = new ArrayList<>();
                while (rs.next()) out.add(map.map(new Row(rs)));
                return out;
            }
        } catch (SQLException e) {
            throw new DbException(e);
        }
    }

    void script(String sql) {
        try (Connection c = conn()) {
            StringBuilder cur = new StringBuilder();
            boolean dollar = false;
            String tag = null;
            boolean quote = false;
            for (int i = 0; i < sql.length(); i++) {
                char ch = sql.charAt(i);
                if (!dollar && !quote && ch == '-' && i + 1 < sql.length() && sql.charAt(i + 1) == '-') {
                    while (i < sql.length() && sql.charAt(i) != '\n') i++;
                    cur.append('\n');
                    continue;
                }
                if (!dollar && ch == '\'' && (i == 0 || sql.charAt(i - 1) != '\\')) {
                    quote = !quote;
                    cur.append(ch);
                    continue;
                }
                if (!quote && ch == '$') {
                    int j = i + 1;
                    while (j < sql.length() && (Character.isLetterOrDigit(sql.charAt(j)) || sql.charAt(j) == '_')) j++;
                    if (j < sql.length() && sql.charAt(j) == '$') {
                        String t = sql.substring(i, j + 1);
                        cur.append(t);
                        if (!dollar) {
                            dollar = true;
                            tag = t;
                        } else if (t.equals(tag)) {
                            dollar = false;
                            tag = null;
                        }
                        i = j;
                        continue;
                    }
                }
                if (!dollar && !quote && ch == ';') {
                    run(c, cur.toString());
                    cur.setLength(0);
                    continue;
                }
                cur.append(ch);
            }
            run(c, cur.toString());
        } catch (SQLException e) {
            throw new DbException(e);
        }
    }

    private static void run(Connection c, String sql) throws SQLException {
        String s = sql.trim();
        if (s.isEmpty()) return;
        try (Statement st = c.createStatement()) {
            st.execute(s);
        }
    }

    static String resource(String name) {
        try (InputStream in = Db.class.getResourceAsStream("/db/" + name)) {
            if (in == null) throw new IllegalStateException("missing sql " + name);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    static void bind(PreparedStatement ps, Object... args) throws SQLException {
        for (int i = 0; i < args.length; i++) {
            Object a = args[i];
            int n = i + 1;
            if (a == null) ps.setNull(n, Types.OTHER);
            else if (a instanceof UUID u) ps.setObject(n, u);
            else if (a instanceof Instant t) ps.setTimestamp(n, Timestamp.from(t));
            else if (a instanceof Double d) ps.setDouble(n, d);
            else if (a instanceof Float f) ps.setDouble(n, f);
            else if (a instanceof Integer v) ps.setInt(n, v);
            else if (a instanceof Long v) ps.setLong(n, v);
            else if (a instanceof Boolean b) ps.setBoolean(n, b);
            else ps.setString(n, a.toString());
        }
    }

    static boolean duplicate(Throwable e) {
        Throwable t = e;
        while (t != null) {
            if (t instanceof SQLException se && "23505".equals(se.getSQLState())) return true;
            String m = t.getMessage();
            if (m != null && m.contains("duplicate key")) return true;
            t = t.getCause();
        }
        return false;
    }

    static String toJdbc(String raw) {
        if (raw.startsWith("jdbc:")) return raw;
        String s = raw.trim();
        if (s.startsWith("postgres://")) s = "postgresql://" + s.substring("postgres://".length());
        URI u = URI.create(s);
        String user = "";
        String pass = "";
        if (u.getUserInfo() != null) {
            String[] up = u.getUserInfo().split(":", 2);
            user = URLDecoder.decode(up[0], StandardCharsets.UTF_8);
            if (up.length > 1) pass = URLDecoder.decode(up[1], StandardCharsets.UTF_8);
        }
        int port = u.getPort() == -1 ? 5432 : u.getPort();
        String path = u.getPath() == null ? "" : u.getPath();
        if (path.startsWith("/")) path = path.substring(1);
        StringBuilder jdbc = new StringBuilder("jdbc:postgresql://")
                .append(u.getHost()).append(":").append(port).append("/").append(path)
                .append("?user=").append(URLEncoder.encode(user, StandardCharsets.UTF_8))
                .append("&password=").append(URLEncoder.encode(pass, StandardCharsets.UTF_8));
        if (u.getRawQuery() != null && !u.getRawQuery().isEmpty()) jdbc.append("&").append(u.getRawQuery());
        return jdbc.toString();
    }

    interface RowMap<T> {
        T map(Row rs) throws SQLException;
    }

    static final class Row {
        final ResultSet rs;

        Row(ResultSet rs) {
            this.rs = rs;
        }

        UUID uuid(String c) throws SQLException {
            Object o = rs.getObject(c);
            if (o == null || rs.wasNull()) return null;
            if (o instanceof UUID u) return u;
            return UUID.fromString(o.toString());
        }

        String str(String c) throws SQLException {
            return rs.getString(c);
        }

        double dbl(String c) throws SQLException {
            return rs.getDouble(c);
        }

        int integer(String c) throws SQLException {
            return rs.getInt(c);
        }

        boolean bool(String c) throws SQLException {
            return rs.getBoolean(c);
        }

        Instant time(String c) throws SQLException {
            Timestamp ts = rs.getTimestamp(c);
            return ts == null ? null : ts.toInstant();
        }

        boolean nullCol() throws SQLException {
            return rs.wasNull();
        }
    }

    static final class DbException extends RuntimeException {
        DbException(SQLException e) {
            super(e.getMessage(), e);
        }
    }
}
