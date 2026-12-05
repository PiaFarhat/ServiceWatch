
package com.servicewatch.health;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.servicewatch.database.DatabaseManager;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public class HealthCheckService {

    private final ScheduledExecutorService scheduler =
            Executors.newSingleThreadScheduledExecutor();

    private final Set<Socket> activeSockets =
            ConcurrentHashMap.newKeySet();

    private final AtomicBoolean stopping =
            new AtomicBoolean(false);

    private record App(
            String id, String host, int port) {}

    public void start() {

        scheduler.scheduleWithFixedDelay(
                this::checkAllSafely,
                0, 10, TimeUnit.SECONDS
        );

        System.out.println("Health monitoring started!");
    }

    private void checkAllSafely() {

        if (stopping.get()) {
            return;
        }

        try {
            checkAll();
        } catch (Exception e) {

            if (!stopping.get()) {
                System.err.println(
                        "Health worker error: "
                                + e.getMessage());
            }
        }
    }

    private void checkAll() throws SQLException {

        List<App> apps = new ArrayList<>();

        String sql = """
                SELECT service_id, host, health_port
                FROM applications
                WHERE monitoring_enabled = 1
                """;

        try (Connection connection =
                     DatabaseManager.getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql);
             ResultSet rs = statement.executeQuery()) {

            while (rs.next()) {

                apps.add(new App(
                        rs.getString("service_id"),
                        rs.getString("host"),
                        rs.getInt("health_port")
                ));
            }
        }

        for (App app : apps) {

            if (stopping.get()) {
                break;
            }

            checkApp(app);
        }
    }

    private void checkApp(App app) throws SQLException {

        long start = System.nanoTime();

        String status = "UP";
        String reason = null;

        Socket socket = new Socket();
        activeSockets.add(socket);

        try (socket) {

            if (stopping.get()) {
                return;
            }

            socket.connect(
                    new InetSocketAddress(
                            app.host(), app.port()),
                    1500
            );

            socket.setSoTimeout(1500);

            BufferedWriter writer = new BufferedWriter(
                    new OutputStreamWriter(
                            socket.getOutputStream(),
                            StandardCharsets.UTF_8)
            );

            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(
                            socket.getInputStream(),
                            StandardCharsets.UTF_8)
            );

            JsonObject ping = new JsonObject();
            ping.addProperty("type", "PING");

            writer.write(ping.toString());
            writer.newLine();
            writer.flush();

            String response = reader.readLine();

            if (response == null) {
                throw new IOException("No response");
            }

            JsonObject pong =
                    JsonParser.parseString(response)
                            .getAsJsonObject();

            if (!pong.has("type")
                    || !pong.has("serviceId")
                    || !"PONG".equals(
                    pong.get("type").getAsString())
                    || !app.id().equals(
                    pong.get("serviceId").getAsString())) {

                throw new IOException(
                        "Invalid PONG response");
            }

        } catch (Exception e) {

            status = "DOWN";

            reason = e.getMessage() == null
                    ? e.getClass().getSimpleName()
                    : e.getMessage();

        } finally {
            activeSockets.remove(socket);
        }

        if (stopping.get()) {
            return;
        }

        long elapsed = TimeUnit.NANOSECONDS.toMillis(
                System.nanoTime() - start
        );

        String sql = """
                INSERT INTO health_checks
                (service_id, checked_at, status,
                 elapsed_ms, failure_reason)
                VALUES (?, ?, ?, ?, ?)
                """;

        try (Connection connection =
                     DatabaseManager.getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(1, app.id());
            statement.setString(
                    2, Instant.now().toString());
            statement.setString(3, status);
            statement.setLong(4, elapsed);
            statement.setString(5, reason);

            statement.executeUpdate();
        }

        System.out.println(
                app.id() + " -> " + status);
    }

    // Stop scheduled checks and active connections
    public void stop() {

        if (!stopping.compareAndSet(false, true)) {
            return;
        }

        System.out.println("Stopping health monitoring...");

        scheduler.shutdownNow();

        for (Socket socket : activeSockets) {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }

        try {
            if (!scheduler.awaitTermination(
                    5, TimeUnit.SECONDS)) {

                System.err.println(
                        "Health worker did not stop in time");
            }

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        System.out.println("Health monitoring stopped.");
    }
}
