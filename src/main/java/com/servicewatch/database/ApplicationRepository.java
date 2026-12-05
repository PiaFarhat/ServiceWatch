
package com.servicewatch.database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

public class ApplicationRepository {

    public static void registerDemoApps() throws SQLException {

        String sql = """
                INSERT OR IGNORE INTO applications
                (service_id, name, host, health_port)
                VALUES (?, ?, ?, ?)
                """;

        try (Connection connection = DatabaseManager.getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            register(statement, "sales", "Sales App",
                    "localhost", 9001);

            register(statement, "stock", "Stock App",
                    "localhost", 9002);
        }

        System.out.println("Demo applications registered!");
    }

    private static void register(
            PreparedStatement statement,
            String id,
            String name,
            String host,
            int port
    ) throws SQLException {

        statement.setString(1, id);
        statement.setString(2, name);
        statement.setString(3, host);
        statement.setInt(4, port);

        statement.executeUpdate();
    }
}
