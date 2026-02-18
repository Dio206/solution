package org.example;

import io.javalin.Javalin;
import java.sql.*;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

public class App {
    private static Connection database;

    public static void main(String[] args) throws SQLException {
        int port = 8080;
        List<String> argList = Arrays.asList(args);
        int portIdx = argList.indexOf("--port");
        if (portIdx != -1 && portIdx + 1 < argList.size()) {
            port = Integer.parseInt(argList.get(portIdx + 1));
        }

        initializeSystem();

        var server = Javalin.create(cfg -> {
            cfg.showJavalinBanner = false;
        }).start(port);

        server.get("/ping", ctx -> ctx.json(Map.of("status", "ok")));
        server.post("/book", App::processBooking);
        server.get("/booklist", App::processListing);
    }

    private static void initializeSystem() throws SQLException {
        var env = System.getenv();
        var url = "jdbc:postgresql://%s:%s/%s".formatted(
            env.getOrDefault("DB_HOST", "localhost"),
            env.getOrDefault("DB_PORT", "5432"),
            env.getOrDefault("DB_NAME", "contest")
        );

        database = DriverManager.getConnection(url, 
            env.getOrDefault("DB_USER", "postgres"),
            env.getOrDefault("DB_PASSWORD", "postgres"));

        try (var stmt = database.createStatement()) {
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS bookings (
                    id SERIAL PRIMARY KEY,
                    user_id INT NOT NULL,
                    place_id INT NOT NULL,
                    time_from TIMESTAMPTZ NOT NULL,
                    time_to TIMESTAMPTZ NOT NULL
                );
                """);
        }
    }

    private static void processBooking(io.javalin.http.Context ctx) {
        try {
            var pid = Integer.parseInt(ctx.queryParam("place_id"));
            var uid = Integer.parseInt(ctx.queryParam("user_id"));
            var from = OffsetDateTime.parse(ctx.queryParam("from"));
            var to = OffsetDateTime.parse(ctx.queryParam("to"));

            if (checkIntersection(pid, from, to)) {
                ctx.status(409);
            } else {
                writeBooking(uid, pid, from, to);
                ctx.status(200);
            }
        } catch (Exception e) {
            ctx.status(400);
        }
    }

    private static void processListing(io.javalin.http.Context ctx) {
        var uid = ctx.queryParam("user_id");
        var pid = ctx.queryParam("place_id");

        try {
            var results = queryBookings(uid, pid);
            ctx.json(Map.of("bookings", results));
        } catch (Exception e) {
            ctx.status(500);
        }
    }

    private static boolean checkIntersection(int pid, OffsetDateTime start, OffsetDateTime end) throws SQLException {
        var sql = "SELECT 1 FROM bookings WHERE place_id = ? AND time_from < ? AND time_to > ? LIMIT 1";
        try (var ps = database.prepareStatement(sql)) {
            ps.setInt(1, pid);
            ps.setObject(2, end);
            ps.setObject(3, start);
            var rs = ps.executeQuery();
            return rs.next();
        }
    }

    private static void writeBooking(int u, int p, OffsetDateTime f, OffsetDateTime t) throws SQLException {
        var sql = "INSERT INTO bookings (user_id, place_id, time_from, time_to) VALUES (?, ?, ?, ?)";
        try (var ps = database.prepareStatement(sql)) {
            ps.setInt(1, u);
            ps.setInt(2, p);
            ps.setObject(3, f);
            ps.setObject(4, t);
            ps.executeUpdate();
        }
    }

    private static List<Map<String, Object>> queryBookings(String u, String p) throws SQLException {
        boolean isUserQuery = u != null;
        String sql = "SELECT * FROM bookings WHERE %s = ? ORDER BY time_from, id".formatted(isUserQuery ? "user_id" : "place_id");

        var data = new ArrayList<Map<String, Object>>();
        try (var ps = database.prepareStatement(sql)) {
            ps.setInt(1, Integer.parseInt(isUserQuery ? u : p));
            var rs = ps.executeQuery();
            while (rs.next()) {
                var item = new HashMap<String, Object>();
                item.put("id", rs.getInt("id"));
                item.put("user_id", rs.getInt("user_id"));
                item.put("place_id", rs.getInt("place_id"));
                item.put("from", rs.getObject("time_from", OffsetDateTime.class).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
                item.put("to", rs.getObject("time_to", OffsetDateTime.class).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
                data.add(item);
            }
        }
        return data;
    }
}