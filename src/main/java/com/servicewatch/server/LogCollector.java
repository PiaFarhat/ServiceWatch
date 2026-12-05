
package com.servicewatch.server;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.servicewatch.database.DatabaseManager;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.time.Instant;
import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public class LogCollector {

    private final int port;

    private final ExecutorService workers =
            Executors.newFixedThreadPool(4);

    private final Set<Socket> clients =
            ConcurrentHashMap.newKeySet();

    private final AtomicBoolean started =
            new AtomicBoolean(false);

    private final AtomicBoolean stopping =
            new AtomicBoolean(false);

    private volatile ServerSocket serverSocket;

    public LogCollector(int port) {
        this.port = port;
    }

    public void start() throws IOException {

        if (!started.compareAndSet(false, true)) {
            throw new IllegalStateException(
                    "Collector already started");
        }

        try (ServerSocket server = new ServerSocket(port)) {

            serverSocket = server;

            if (stopping.get()) {
                return;
            }

            System.out.println(
                    "Log collector listening on port " + port
            );

            while (!stopping.get()) {

                Socket client;

                try {
                    client = server.accept();

                } catch (SocketException e) {
                    if (stopping.get()) {
                        break;
                    }
                    throw e;
                }

                if (stopping.get()) {
                    client.close();
                    break;
                }

                clients.add(client);

                try {
                    workers.execute(
                            () -> handleClient(client)
                    );
                } catch (RejectedExecutionException e) {
                    clients.remove(client);
                    client.close();

                    if (!stopping.get()) {
                        throw e;
                    }
                }
            }

        } finally {
            stop();
            serverSocket = null;
        }
    }

    private void handleClient(Socket socket) {

        try (socket;
             BufferedReader reader = new BufferedReader(
                     new InputStreamReader(
                             socket.getInputStream(),
                             StandardCharsets.UTF_8));
             BufferedWriter writer = new BufferedWriter(
                     new OutputStreamWriter(
                             socket.getOutputStream(),
                             StandardCharsets.UTF_8))) {

            socket.setSoTimeout(5000);

            JsonObject response = new JsonObject();

            try {
                String line = reader.readLine();

                if (line == null) {
                    throw new IllegalArgumentException(
                            "Empty request");
                }

                JsonObject log =
                        JsonParser.parseString(line)
                                .getAsJsonObject();

                if (!required(log, "type").equals("LOG")) {
                    throw new IllegalArgumentException(
                            "Expected LOG message");
                }

                String serviceId =
                        required(log, "serviceId");

                String timestamp =
                        required(log, "timestamp");

                String severity =
                        required(log, "severity");

                String message =
                        required(log, "message");

                Instant.parse(timestamp);

                if (!Set.of(
                        "DEBUG", "INFO", "WARN", "ERROR"
                ).contains(severity)) {

                    throw new IllegalArgumentException(
                            "Invalid severity");
                }

                saveLog(
                        serviceId,
                        timestamp,
                        severity,
                        message
                );

                response.addProperty("type", "ACK");

                System.out.println(
                        "Saved log from " + serviceId);

            } catch (Exception e) {

                response.addProperty("type", "ERROR");

                response.addProperty(
                        "message",
                        e instanceof SQLException
                                ? "Database error"
                                : e.getMessage()
                );

                System.err.println(
                        "Log rejected: " + e.getMessage());
            }

            writer.write(response.toString());
            writer.newLine();
            writer.flush();

        } catch (IOException e) {

            if (!stopping.get()) {
                System.err.println(
                        "Client error: " + e.getMessage());
            }

        } finally {
            clients.remove(socket);
        }
    }

    private String required(
            JsonObject json, String field) {

        if (!json.has(field)
                || !json.get(field).isJsonPrimitive()
                || !json.get(field)
                .getAsJsonPrimitive().isString()) {

            throw new IllegalArgumentException(
                    "Missing or invalid: " + field);
        }

        String value = json.get(field).getAsString();

        if (value.isBlank()) {
            throw new IllegalArgumentException(
                    "Empty field: " + field);
        }

        return value;
    }

    private void saveLog(
            String serviceId,
            String timestamp,
            String severity,
            String message
    ) throws SQLException {

        String sql = """
                INSERT INTO logs
                (service_id, timestamp, severity, message)
                VALUES (?, ?, ?, ?)
                """;

        try (Connection connection =
                     DatabaseManager.getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(1, serviceId);
            statement.setString(2, timestamp);
            statement.setString(3, severity);
            statement.setString(4, message);

            statement.executeUpdate();
        }
    }

    // Stop server and release its resources
    public void stop() {

        if (!stopping.compareAndSet(false, true)) {
            return;
        }

        System.out.println("Stopping log collector...");

        ServerSocket server = serverSocket;

        if (server != null) {
            try {
                server.close();
            } catch (IOException e) {
                System.err.println(e.getMessage());
            }
        }

        for (Socket client : clients) {
            try {
                client.close();
            } catch (IOException ignored) {
            }
        }

        workers.shutdownNow();

        try {
            if (!workers.awaitTermination(
                    5, TimeUnit.SECONDS)) {

                System.err.println(
                        "Some collector workers did not stop in time");
            }

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        System.out.println("Log collector stopped.");
    }
}
