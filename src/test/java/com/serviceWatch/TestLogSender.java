
package com.servicewatch;

import com.google.gson.JsonObject;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

public class TestLogSender {

    public static void main(String[] args) throws Exception {

        JsonObject log = new JsonObject();

        log.addProperty("type", "LOG");
        log.addProperty("serviceId", "sales");
        log.addProperty("timestamp", Instant.now().toString());
        log.addProperty("severity", "FATAL");
        log.addProperty("message", "Sale completed!");
        log.addProperty("severity", "INFO");
        log.addProperty("message", "Sale completed!");
        log.addProperty("severity", "ERROR");
        log.addProperty("message", "Payment failed");
        try (Socket socket = new Socket()) {

            socket.connect(
                    new InetSocketAddress("localhost", 9000),
                    5000
            );

            socket.setSoTimeout(5000);

            BufferedWriter writer = new BufferedWriter(
                    new OutputStreamWriter(
                            socket.getOutputStream(),
                            StandardCharsets.UTF_8
                    )
            );

            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(
                            socket.getInputStream(),
                            StandardCharsets.UTF_8
                    )
            );

            writer.write(log.toString());
            writer.newLine();
            writer.flush();

            System.out.println("Log sent!");

            String response = reader.readLine();

            System.out.println("Server response: " + response);
        }
    }
}
