
package com.servicewatch.database;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.*;

public class DatabaseManager {

    private static final String URL =
            "jdbc:sqlite:servicewatch.db";

    public static Connection getConnection()
            throws SQLException {

        Connection connection =
                DriverManager.getConnection(URL);

        try (Statement statement =
                     connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
        } catch (SQLException e) {
            connection.close();
            throw e;
        }

        return connection;
    }

    public static void initialize() throws Exception {

        try (InputStream input =
                     DatabaseManager.class.getResourceAsStream("/schema.sql")) {

            if (input == null) {
                throw new IllegalStateException("schema.sql not found");
            }

            String sql = new String(
                    input.readAllBytes(),
                    StandardCharsets.UTF_8
            );

            try (Connection connection = getConnection();
                 Statement statement = connection.createStatement()) {

                for (String query : sql.split(";")) {
                    if (!query.isBlank()) {
                        statement.execute(query);
                    }
                }
            }
        }

        System.out.println("Database initialized successfully!");
    }
}
