
package com.servicewatch;

import com.servicewatch.database.DatabaseManager;
import com.servicewatch.database.ApplicationRepository;
import com.servicewatch.server.LogCollector;
import com.servicewatch.health.HealthCheckService;

import com.servicewatch.ui.MonitorFrame;

import javax.swing.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;



import com.formdev.flatlaf.FlatLightLaf;
import javax.swing.UIManager;
import java.awt.Font;

public class Main {

    public static void main(String[] args) throws Exception {

// Modern ServiceWatch theme
        FlatLightLaf.setup();

        UIManager.put("Button.arc", 18);
        UIManager.put("Component.arc", 16);
        UIManager.put("TextComponent.arc", 16);
        UIManager.put("ScrollBar.width", 10);

        UIManager.put(
                "defaultFont",
                new Font("SansSerif", Font.PLAIN, 14)
        );

        System.out.println("Starting ServiceWatch...");

        DatabaseManager.initialize();
        ApplicationRepository.registerDemoApps();

        // Start log collector
        LogCollector collector = new LogCollector(9000);

        Thread serverThread = new Thread(() -> {

            try {
                collector.start();

            } catch (IOException e) {
                System.err.println(
                        "Server error: " + e.getMessage());
            }

        }, "log-collector");

        serverThread.start();

        // Start health monitoring
        HealthCheckService healthService =
                new HealthCheckService();

        healthService.start();

        // Create GUI on Swing's event thread
        SwingUtilities.invokeLater(() -> {

            MonitorFrame frame = new MonitorFrame();

            // We will handle window closing ourselves
            frame.setDefaultCloseOperation(
                    WindowConstants.DO_NOTHING_ON_CLOSE
            );

            AtomicBoolean closing = new AtomicBoolean(false);

            frame.addWindowListener(new WindowAdapter() {

                @Override
                public void windowClosing(WindowEvent e) {

                    if (!closing.compareAndSet(false, true)) {
                        return;
                    }

                    frame.setEnabled(false);

                    // Shutdown runs outside Swing's UI thread
                    Thread shutdownThread = new Thread(() -> {

                        System.out.println(
                                "Shutting down ServiceWatch...");

                        healthService.stop();
                        collector.stop();

                        try {
                            serverThread.join(6000);
                        } catch (InterruptedException ex) {
                            Thread.currentThread().interrupt();
                        }

                        System.out.println(
                                "ServiceWatch stopped cleanly.");

                        SwingUtilities.invokeLater(() -> {
                            frame.dispose();
                            System.exit(0);
                        });

                    }, "servicewatch-shutdown");

                    shutdownThread.start();
                }
            });

            frame.setVisible(true);
        });

        System.out.println("ServiceWatch is ready!");
    }
}
