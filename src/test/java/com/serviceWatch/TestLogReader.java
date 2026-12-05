
package com.servicewatch;

import com.servicewatch.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

public class TestLogReader {

    public static void main(String[] args) throws Exception {

        String sql = """
                SELECT id, service_id, severity, message
                FROM logs
                ORDER BY id DESC
                """;

        try (Connection connection = DatabaseManager.getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql);
             ResultSet results = statement.executeQuery()) {

            System.out.println("=== ServiceWatch Logs ===");

            while (results.next()) {

                System.out.println(
                        "ID: " + results.getInt("id") +
                                " | App: " + results.getString("service_id") +
                                " | Level: " + results.getString("severity") +
                                " | Message: " + results.getString("message")
                );
            }
        }
    }
}
