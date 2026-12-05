package com.servicewatch.ui;

import com.servicewatch.database.DatabaseManager;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/** Live UP / DOWN monitoring and persisted health-check history. */
public class HealthPanel extends JPanel {

    private final DefaultTableModel currentModel = new DefaultTableModel(
            new String[]{"Application", "Service ID", "Status", "Port", "Last Check"}, 0) {
        @Override public boolean isCellEditable(int row, int col) { return false; }
    };
    private final DefaultTableModel historyModel = new DefaultTableModel(
            new String[]{"Service ID", "Checked At", "Status", "Elapsed (ms)", "Failure Reason"}, 0) {
        @Override public boolean isCellEditable(int row, int col) { return false; }
    };

    private final JLabel healthyCount = UiStyles.label("0", 23, true, UiStyles.GREEN);
    private final JLabel downCount = UiStyles.label("0", 23, true, UiStyles.RED);
    private final JLabel pausedCount = UiStyles.label("0", 23, true, UiStyles.MUTED);
    private final JLabel updatedLabel = UiStyles.label("Ready", 12, false, UiStyles.MUTED);
    private final UiStyles.Button refreshButton = UiStyles.button("Refresh health", false);
    private final javax.swing.Timer timer;
    private boolean loading;

    private record HealthData(List<Object[]> current, List<Object[]> history,
                              int healthy, int down, int paused) { }

    public HealthPanel() {
        setLayout(new BorderLayout());
        setBackground(UiStyles.BACKGROUND);
        UiStyles.WidthTrackingPanel content =
                new UiStyles.WidthTrackingPanel(new BorderLayout(0, 18));
        content.setOpaque(false);
        content.setBorder(BorderFactory.createEmptyBorder(22, 22, 22, 22));

        JPanel title = UiStyles.transparent(new BorderLayout());
        JPanel words = UiStyles.transparent(new GridLayout(2, 1, 0, 4));
        words.add(UiStyles.label("Health monitoring", 26, true, UiStyles.INK));
        words.add(UiStyles.label("Stay informed about your services' availability.",
                12, false, UiStyles.MUTED));
        title.add(words, BorderLayout.NORTH);
        refreshButton.addActionListener(e -> reload());
        JPanel refreshRow = UiStyles.transparent(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        refreshRow.add(refreshButton);
        title.add(refreshRow, BorderLayout.SOUTH);

        JPanel smallStats = UiStyles.transparent(new GridLayout(1, 3, 12, 0));
        smallStats.add(smallStat("HEALTHY", healthyCount));
        smallStats.add(smallStat("DOWN", downCount));
        smallStats.add(smallStat("PAUSED", pausedCount));
        smallStats.setPreferredSize(new Dimension(100, 94));

        JPanel top = UiStyles.transparent(new BorderLayout(0, 15));
        top.add(title, BorderLayout.NORTH);
        top.add(smallStats, BorderLayout.CENTER);
        content.add(top, BorderLayout.NORTH);

        JTable currentTable = new JTable(currentModel);
        UiStyles.styleTable(currentTable);
        currentTable.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        currentTable.getColumnModel().getColumn(2).setCellRenderer(new UiStyles.StatusCellRenderer());
        currentTable.getColumnModel().getColumn(0).setPreferredWidth(155);
        currentTable.getColumnModel().getColumn(4).setPreferredWidth(260);
        currentTable.getColumnModel().getColumn(1).setPreferredWidth(120);
        currentTable.getColumnModel().getColumn(2).setPreferredWidth(115);
        currentTable.getColumnModel().getColumn(3).setPreferredWidth(95);
        UiStyles.CardPanel currentCard = UiStyles.card(new BorderLayout(0, 12), 15);
        currentCard.add(UiStyles.label("Current service status", 16, true, UiStyles.INK),
                BorderLayout.NORTH);
        currentCard.add(UiStyles.scroll(currentTable), BorderLayout.CENTER);

        JTable historyTable = new JTable(historyModel);
        UiStyles.styleTable(historyTable);
        historyTable.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        historyTable.getColumnModel().getColumn(2).setCellRenderer(new UiStyles.StatusCellRenderer());
        historyTable.getColumnModel().getColumn(1).setPreferredWidth(240);
        historyTable.getColumnModel().getColumn(4).setPreferredWidth(330);
        historyTable.getColumnModel().getColumn(0).setPreferredWidth(120);
        historyTable.getColumnModel().getColumn(2).setPreferredWidth(115);
        historyTable.getColumnModel().getColumn(3).setPreferredWidth(115);
        UiStyles.CardPanel historyCard = UiStyles.card(new BorderLayout(0, 12), 15);
        historyCard.add(UiStyles.label("Recent health checks", 16, true, UiStyles.INK),
                BorderLayout.NORTH);
        historyCard.add(UiStyles.scroll(historyTable), BorderLayout.CENTER);

        // Both tables remain available on short windows: scroll the entire page.
        JPanel tables = UiStyles.transparent(new GridLayout(2, 1, 0, 15));
        currentCard.setPreferredSize(new Dimension(100, 275));
        historyCard.setPreferredSize(new Dimension(100, 365));
        tables.add(currentCard);
        tables.add(historyCard);
        content.add(tables, BorderLayout.CENTER);
        content.add(updatedLabel, BorderLayout.SOUTH);
        JScrollPane pageScroll = UiStyles.scroll(content);
        pageScroll.getViewport().setBackground(UiStyles.BACKGROUND);
        pageScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        add(pageScroll, BorderLayout.CENTER);

        timer = new javax.swing.Timer(5000, e -> reload());
        timer.start();
        reload();
    }

    private UiStyles.CardPanel smallStat(String name, JLabel value) {
        UiStyles.CardPanel card = UiStyles.card(new BorderLayout(0, 4), 14);
        card.add(UiStyles.label(name, 11, true, UiStyles.MUTED), BorderLayout.NORTH);
        card.add(value, BorderLayout.CENTER);
        return card;
    }

    /** Reload when visiting the page or when auto-refresh fires. */
    public void reload() {
        if (loading) return;
        loading = true;
        refreshButton.setEnabled(false);
        updatedLabel.setText("Updating service health...");

        new SwingWorker<HealthData, Void>() {
            @Override protected HealthData doInBackground() throws Exception {
                List<Object[]> current = new ArrayList<>();
                List<Object[]> history = new ArrayList<>();
                int healthy = 0, down = 0, paused = 0;
                try (Connection db = DatabaseManager.getConnection()) {
                    String currentSql = """
                            SELECT a.name, a.service_id, a.health_port, a.monitoring_enabled,
                                   (SELECT h.status FROM health_checks h
                                    WHERE h.service_id = a.service_id
                                    ORDER BY h.id DESC LIMIT 1) AS latest_status,
                                   (SELECT h.checked_at FROM health_checks h
                                    WHERE h.service_id = a.service_id
                                    ORDER BY h.id DESC LIMIT 1) AS last_check
                            FROM applications a ORDER BY a.name
                            """;
                    try (PreparedStatement stmt = db.prepareStatement(currentSql);
                         ResultSet rs = stmt.executeQuery()) {
                        while (rs.next()) {
                            boolean enabled = rs.getInt("monitoring_enabled") != 0;
                            String status = !enabled ? "DISABLED" : rs.getString("latest_status");
                            if (status == null) status = "UNKNOWN";
                            if ("UP".equals(status)) healthy++;
                            if ("DOWN".equals(status)) down++;
                            if ("DISABLED".equals(status)) paused++;
                            current.add(new Object[]{rs.getString("name"), rs.getString("service_id"),
                                    status, rs.getInt("health_port"), rs.getString("last_check")});
                        }
                    }
                    String historySql = """
                            SELECT service_id, checked_at, status, elapsed_ms, failure_reason
                            FROM health_checks ORDER BY id DESC LIMIT 100
                            """;
                    try (PreparedStatement stmt = db.prepareStatement(historySql);
                         ResultSet rs = stmt.executeQuery()) {
                        while (rs.next()) {
                            history.add(new Object[]{rs.getString("service_id"),
                                    rs.getString("checked_at"), rs.getString("status"),
                                    rs.getObject("elapsed_ms"), rs.getString("failure_reason")});
                        }
                    }
                }
                return new HealthData(current, history, healthy, down, paused);
            }

            @Override protected void done() {
                try {
                    HealthData d = get();
                    currentModel.setRowCount(0);
                    historyModel.setRowCount(0);
                    for (Object[] row : d.current()) currentModel.addRow(row);
                    for (Object[] row : d.history()) historyModel.addRow(row);
                    healthyCount.setText(String.valueOf(d.healthy()));
                    downCount.setText(String.valueOf(d.down()));
                    pausedCount.setText(String.valueOf(d.paused()));
                    updatedLabel.setText("Monitoring " + d.current().size()
                            + " services   •   Last refresh " + LocalTime.now().withNano(0));
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    updatedLabel.setText("Could not load health history: " + cause.getMessage());
                } finally {
                    loading = false;
                    refreshButton.setEnabled(true);
                }
            }
        }.execute();
    }

    public void stopRefresh() {
        timer.stop();
    }
}
