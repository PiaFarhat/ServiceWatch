
package com.servicewatch.sdk;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public class ServiceWatchClient implements AutoCloseable {

    private final String serviceId;
    private final String collectorHost;
    private final int collectorPort;

    private final BlockingQueue<LogEvent> queue =
            new ArrayBlockingQueue<>(1000);

    private final AtomicBoolean running =
            new AtomicBoolean(true);

    private final ServerSocket healthServer;

    private final Thread senderThread;
    private final Thread healthThread;

    public ServiceWatchClient(
            String serviceId,
            String collectorHost,
            int collectorPort,
            int healthPort
    ) throws IOException {

        if (serviceId == null || serviceId.isBlank()) {
            throw new IllegalArgumentException(
                    "Service ID is required");
        }

        if (collectorHost == null
                || collectorHost.isBlank()) {
            throw new IllegalArgumentException(
                    "Collector host is required");
        }

        if (collectorPort < 1 || collectorPort > 65535
                || healthPort < 1 || healthPort > 65535) {
            throw new IllegalArgumentException(
                    "Invalid port number");
        }

        this.serviceId = serviceId;
        this.collectorHost = collectorHost;
        this.collectorPort = collectorPort;

        // Start health listener
        this.healthServer = new ServerSocket(healthPort);

        // Background log sender
        senderThread = new Thread(
                this::sendLoop,
                "sdk-log-sender"
        );

        // Background health responder
        healthThread = new Thread(
                this::healthLoop,
                "sdk-health-listener"
        );

        senderThread.setDaemon(true);
        healthThread.setDaemon(true);

        senderThread.start();
        healthThread.start();

        System.out.println(
                "[SDK] Started for: " + serviceId);

        System.out.println(
                "[SDK] Health port: " + healthPort);
    }

    // -------------------------
    // PUBLIC LOGGING METHODS
    // -------------------------

    public boolean debug(String message) {
        return enqueue("DEBUG", message);
    }

    public boolean info(String message) {
        return enqueue("INFO", message);
    }

    public boolean warn(String message) {
        return enqueue("WARN", message);
    }

    public boolean error(String message) {
        return enqueue("ERROR", message);
    }


    // Add logs to a thread-safe queue
    private boolean enqueue(
            String severity,
            String message
    ) {

        if (!running.get()) {
            return false;
        }

        if (message == null) {
            System.err.println(
                    "[SDK] Log message cannot be null");
            return false;
        }

        LogEvent event = new LogEvent(
                Instant.now().toString(),
                severity,
                message
        );

        boolean added = queue.offer(event);

        if (!added) {
            System.err.println(
                    "[SDK] Queue full. Log dropped!");
        }

        return added;
    }

    // -------------------------
    // BACKGROUND LOG SENDER
    // -------------------------

    private void sendLoop() {

        while (running.get()) {

            try {
                LogEvent event =
                        queue.poll(
                                250,
                                TimeUnit.MILLISECONDS
                        );

                if (event != null) {
                    sendLog(event);
                }

            } catch (InterruptedException e) {

                Thread.currentThread().interrupt();
                break;
            }
        }
    }

    // Send one JSON log over TCP
    private void sendLog(LogEvent event) {

        JsonObject json = new JsonObject();

        json.addProperty("type", "LOG");
        json.addProperty("serviceId", serviceId);
        json.addProperty("timestamp", event.timestamp());
        json.addProperty("severity", event.severity());
        json.addProperty("message", event.message());

        try (Socket socket = new Socket()) {

            socket.connect(
                    new InetSocketAddress(
                            collectorHost,
                            collectorPort
                    ),
                    1500
            );

            socket.setSoTimeout(1500);

            BufferedWriter writer =
                    new BufferedWriter(
                    new BufferedWriter(
                            new OutputStreamWriter(
                                    socket.getOutputStream(),
                                    StandardCharsets.UTF_8
                            )
                    );
            BufferedReader reader =
                    new BufferedReader(
                            new InputStreamReader(
                                    socket.getInputStream(),
                                    StandardCharsets.UTF_8
                            )
                    );

            writer.write(json.toString());
            writer.newLine();
            writer.flush();

            String response = reader.readLine();

            if (response == null) {
                throw new IOException(
                        "No response from collector");
            }

            JsonObject reply =
                    JsonParser.parseString(response)
                            .getAsJsonObject();

            String type = reply.has("type")
                    ? reply.get("type").getAsString()
                    : "";

            if ("ACK".equals(type)) {

                System.out.println(
                        "[SDK] ACK: " + event.severity());

            } else if ("ERROR".equals(type)) {

                String reason = reply.has("message")
                        ? reply.get("message").getAsString()
                        : "Unknown error";

                System.err.println(
                        "[SDK] Collector rejected log: "
                                + reason);

            } else {

                System.err.println(
                        "[SDK] Unexpected collector response");
            }

        } catch (Exception e) {

            System.err.println(
                    "[SDK] Delivery failed. Log dropped: "
                            + e.getMessage());
        }
    }

    // -------------------------
    // HEALTH LISTENER
    // -------------------------

    private void healthLoop() {

        while (running.get()) {

            try (Socket client = healthServer.accept()) {

                client.setSoTimeout(1500);

                BufferedReader reader =
                        new BufferedReader(
                                new InputStreamReader(
                                        client.getInputStream(),
                                        StandardCharsets.UTF_8
                                )
                        );

                BufferedWriter writer =
                        new BufferedWriter(
                                new OutputStreamWriter(
                                        client.getOutputStream(),
                                        StandardCharsets.UTF_8
                                )
                        );

                String line = reader.readLine();

                JsonObject reply = new JsonObject();

                try {

                    JsonObject request =
                            JsonParser.parseString(line)
                                    .getAsJsonObject();

                    if (!request.has("type")
                            || !"PING".equals(
                            request.get("type")
                                    .getAsString())) {

                        throw new IllegalArgumentException(
                                "Expected PING");
                    }

                    reply.addProperty("type", "PONG");
                    reply.addProperty("serviceId", serviceId);

                } catch (Exception e) {

                    reply.addProperty("type", "ERROR");
                    reply.addProperty(
                            "message", "Invalid health request");
                }

                writer.write(reply.toString());
                writer.newLine();
                writer.flush();

            } catch (SocketException e) {

                if (running.get()) {
                    System.err.println(
                            "[SDK] Health socket error: "
                                    + e.getMessage());
                }

                break;

            } catch (IOException e) {

                if (running.get()) {
                    System.err.println(
                            "[SDK] Health error: "
                                    + e.getMessage());
                }
            }
        }
    }

    // -------------------------
    // CLEAN SHUTDOWN
    // -------------------------

    @Override
    public void close() {

        if (!running.compareAndSet(true, false)) {
            return;
        }

        System.out.println("[SDK] Shutting down...");

        try {
            healthServer.close();
        } catch (IOException e) {
            System.err.println(
                    "[SDK] Error closing health port: "
                            + e.getMessage());
        }

        senderThread.interrupt();
        healthThread.interrupt();

        try {
            senderThread.join(3000);
            healthThread.join(3000);

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        int remaining = queue.size();
        queue.clear();

        if (remaining > 0) {
            System.err.println(
                    "[SDK] Unsent logs discarded: "
                            + remaining);
        }

        System.out.println("[SDK] Stopped.");
    }
}
