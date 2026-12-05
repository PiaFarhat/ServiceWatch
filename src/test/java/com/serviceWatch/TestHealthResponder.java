
package com.servicewatch;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;

public class TestHealthResponder {

    public static void main(String[] args) throws Exception {

        try (ServerSocket server = new ServerSocket(9001)) {

            System.out.println("Sales health responder running");

            while (true) {

                try (Socket client = server.accept()) {

                    client.setSoTimeout(5000);

                    BufferedReader reader = new BufferedReader(
                            new InputStreamReader(
                                    client.getInputStream(),
                                    StandardCharsets.UTF_8
                            )
                    );

                    BufferedWriter writer = new BufferedWriter(
                            new OutputStreamWriter(
                                    client.getOutputStream(),
                                    StandardCharsets.UTF_8
                            )
                    );

                    String line = reader.readLine();

                    JsonObject ping =
                            JsonParser.parseString(line)
                                    .getAsJsonObject();

                    if ("PING".equals(
                            ping.get("type").getAsString())) {

                        JsonObject pong = new JsonObject();
                        pong.addProperty("type", "PONG");
                        pong.addProperty("serviceId", "sales");

                        writer.write(pong.toString());
                        writer.newLine();
                        writer.flush();
                    }
                }
            }
        }
    }
}
