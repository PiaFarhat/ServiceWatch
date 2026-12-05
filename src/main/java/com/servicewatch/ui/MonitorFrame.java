package com.servicewatch.ui;

import com.servicewatch.database.DatabaseManager;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Main ServiceWatch window: overview, log explorer, health, and application management. */
public class MonitorFrame extends JFrame {

    private final CardLayout pageLayout = new CardLayout();
    private final JPanel pages = new JPanel(pageLayout);
    private final Map<String, UiStyles.Button> navigation = new LinkedHashMap<>();
    private final Map<String, UiStyles.Button> compactNavigation = new LinkedHashMap<>();
    private JPanel desktopSidebar;
    private JPanel compactBar;
    private JPanel overviewMetrics;
    private JPanel overviewColumns;
    private boolean compactMode;
    private boolean navigationInitialized;
    private int overviewColumnsMode = -1;
    private final HealthPanel healthPanel = new HealthPanel();
    private final ApplicationPanel applicationPanel = new ApplicationPanel();

    private final DefaultTableModel logModel;
    private final JTextField searchField = new JTextField(16);
    private final JComboBox<String> applicationFilter = new JComboBox<>(new String[]{"All"});
    private final JComboBox<String> severityFilter = new JComboBox<>(
            new String[]{"All", "DEBUG", "INFO", "WARN", "ERROR"});
    private final JComboBox<String> timeFilter = new JComboBox<>(
            new String[]{"All time", "Last 1 hour", "Last 24 hours", "Last 7 days"});
    private final UiStyles.Button applyButton = UiStyles.button("Apply filters", true);
    private final UiStyles.Button refreshButton = UiStyles.button("Refresh", false);
    private final JLabel summaryLabel = UiStyles.label("Loading logs...", 12, true, UiStyles.INK);
    private final JLabel logStatus = UiStyles.label("Ready", 12, false, UiStyles.MUTED);

    private final JLabel appsCount = UiStyles.label("—", 30, true, UiStyles.INK);
    private final JLabel logsCount = UiStyles.label("—", 30, true, UiStyles.INK);
    private final JLabel errorsCount = UiStyles.label("—", 30, true, UiStyles.INK);
    private final JLabel healthyCount = UiStyles.label("—", 30, true, UiStyles.INK);
    private final JPanel servicesList = UiStyles.transparent(new GridLayout(0, 1, 0, 3));
    private final JPanel recentList = UiStyles.transparent(new GridLayout(0, 1, 0, 4));
    private final JLabel overviewStatus = UiStyles.label("Refreshing...", 12, false, UiStyles.MUTED);

    private boolean loadingLogs;
    private boolean loadingFilters;
    private boolean loadingOverview;
    private String currentPage = "overview";
    private final javax.swing.Timer timer;

    private record ServiceState(String name, String id, String status, boolean enabled) { }
    private record RecentLog(String service, String severity, String message) { }
    private record OverviewData(int apps, int logs, int errors, int healthy,
                                List<ServiceState> services, List<RecentLog> recent) { }

    public MonitorFrame() {
        setTitle("ServiceWatch | Your monitoring workspace");
        Rectangle usable = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        setSize(Math.min(1260, Math.max(500, usable.width - 32)),
                Math.min(770, Math.max(410, usable.height - 32)));
        setMinimumSize(new Dimension(Math.min(540, usable.width), Math.min(420, usable.height)));
        setLocationRelativeTo(null);
        // Main.java may override this with DO_NOTHING_ON_CLOSE for clean shutdown.
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        getContentPane().setBackground(UiStyles.BACKGROUND);

        logModel = new DefaultTableModel(
                new String[]{"ID", "Application", "Timestamp", "Severity", "Message"}, 0) {
            @Override public boolean isCellEditable(int row, int col) { return false; }
            @Override public Class<?> getColumnClass(int col) {
                return col == 0 ? Integer.class : String.class;
            }
        };

        pages.add(createOverviewPage(), "overview");
        pages.add(createLogsPage(), "logs");
        pages.add(healthPanel, "health");
        pages.add(applicationPanel, "applications");
        pages.setBackground(UiStyles.BACKGROUND);

        setLayout(new BorderLayout());
        desktopSidebar = createSidebar();
        compactBar = createCompactBar();
        add(desktopSidebar, BorderLayout.WEST);
        add(compactBar, BorderLayout.NORTH);
        compactBar.setVisible(false);
        add(pages, BorderLayout.CENTER);
        addComponentListener(new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent event) { updateResponsiveLayout(); }
        });
        navigate("overview");
        SwingUtilities.invokeLater(this::updateResponsiveLayout);

        timer = new javax.swing.Timer(5000, e -> {
            if ("overview".equals(currentPage)) loadOverview();
            if ("logs".equals(currentPage)) loadLogs();
        });
        timer.start();
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosed(java.awt.event.WindowEvent e) {
                timer.stop();
                healthPanel.stopRefresh();
            }
        });
        loadApplicationFilters();
        loadOverview();
    }

    private JPanel createSidebar() {
        JPanel sidebar = new JPanel();
        sidebar.setLayout(new BoxLayout(sidebar, BoxLayout.Y_AXIS));
        sidebar.setBackground(UiStyles.SIDEBAR);
        sidebar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 0, 1, UiStyles.BORDER),
                BorderFactory.createEmptyBorder(26, 18, 22, 18)));
        sidebar.setPreferredSize(new Dimension(245, 0));

        JPanel brandRow = UiStyles.transparent(new FlowLayout(FlowLayout.LEFT, 9, 0));
        JLabel mark = UiStyles.label("◈", 25, true, UiStyles.PRIMARY);
        brandRow.add(mark);
        brandRow.add(UiStyles.label("servicewatch", 19, true, UiStyles.INK));
        brandRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        sidebar.add(brandRow);
        sidebar.add(Box.createVerticalStrut(8));
        JLabel tagline = UiStyles.label("YOUR MONITORING WORKSPACE", 10, true, UiStyles.MUTED);
        tagline.setAlignmentX(Component.LEFT_ALIGNMENT);
        sidebar.add(tagline);
        sidebar.add(Box.createVerticalStrut(44));
        JLabel navTitle = UiStyles.label("WORKSPACE", 11, true, UiStyles.MUTED);
        navTitle.setAlignmentX(Component.LEFT_ALIGNMENT);
        sidebar.add(navTitle);
        sidebar.add(Box.createVerticalStrut(14));

        addNav(sidebar, "overview", "  Overview");
        addNav(sidebar, "logs", "  Application logs");
        addNav(sidebar, "health", "  Health monitoring");
        addNav(sidebar, "applications", "  Applications");
        sidebar.add(Box.createVerticalGlue());

        UiStyles.CardPanel tip = UiStyles.card(new BorderLayout(0, 7), 14);
        tip.setMaximumSize(new Dimension(Integer.MAX_VALUE, 82));
        tip.add(UiStyles.label("Live refresh enabled", 12, true, UiStyles.GREEN), BorderLayout.NORTH);
        tip.add(UiStyles.label("Auto-refresh every 5 seconds", 11, false, UiStyles.MUTED),
                BorderLayout.CENTER);
        tip.setAlignmentX(Component.LEFT_ALIGNMENT);
        sidebar.add(tip);
        sidebar.add(Box.createVerticalStrut(18));
        JLabel version = UiStyles.label("ServiceWatch  •  v1.0", 11, false, UiStyles.MUTED);
        version.setAlignmentX(Component.LEFT_ALIGNMENT);
        sidebar.add(version);
        return sidebar;
    }

    private JPanel createCompactBar() {
        JPanel bar = new JPanel(new BorderLayout(5, 5));
        bar.setBackground(UiStyles.SIDEBAR);
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, UiStyles.BORDER),
                BorderFactory.createEmptyBorder(8, 12, 8, 12)));
        JLabel brand = UiStyles.label("◈  servicewatch", 16, true, UiStyles.PRIMARY);
        bar.add(brand, BorderLayout.NORTH);

        JPanel buttons = UiStyles.transparent(new GridLayout(1, 4, 6, 0));
        String[][] options = {{"overview", "Overview"}, {"logs", "Logs"},
                {"health", "Health"}, {"applications", "Apps"}};
        for (String[] option : options) {
            UiStyles.Button button = UiStyles.button(option[1], false);
            button.setFont(new Font("SansSerif", Font.BOLD, 11));
            button.addActionListener(e -> navigate(option[0]));
            compactNavigation.put(option[0], button);
            buttons.add(button);
        }
        bar.add(buttons, BorderLayout.CENTER);
        return bar;
    }

    /** Small windows use top navigation. Large windows use the desktop sidebar. */
    private void updateResponsiveLayout() {
        boolean narrow = getWidth() < 1070;
        if (!navigationInitialized || narrow != compactMode) {
            navigationInitialized = true;
            compactMode = narrow;
            desktopSidebar.setVisible(!narrow);
            compactBar.setVisible(narrow);
            revalidate();
        }
        updateOverviewColumns();
    }

    private void updateOverviewColumns() {
        if (overviewMetrics == null || overviewColumns == null) return;
        int contentWidth = Math.max(1, pages.getWidth() - 64);
        int mode = contentWidth >= 860 ? 4 : contentWidth >= 500 ? 2 : 1;
        if (mode == overviewColumnsMode) return;
        overviewColumnsMode = mode;
        int rows = 4 / mode;
        overviewMetrics.setLayout(new GridLayout(rows, mode, 14, 14));
        overviewMetrics.setPreferredSize(new Dimension(100, rows * 142 + (rows - 1) * 14));
        boolean stack = contentWidth < 750;
        overviewColumns.setLayout(stack ? new GridLayout(2, 1, 0, 15)
                                        : new GridLayout(1, 2, 16, 0));
        overviewColumns.setPreferredSize(new Dimension(100, stack ? 610 : 345));
        overviewMetrics.revalidate();
        overviewColumns.revalidate();
        overviewMetrics.getParent().revalidate();
    }

    private void addNav(JPanel sidebar, String key, String label) {
        UiStyles.Button button = UiStyles.button(label, false);
        button.setFont(new Font("SansSerif", Font.PLAIN, 13));
        button.setHorizontalAlignment(SwingConstants.LEFT);
        button.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        button.setAlignmentX(Component.LEFT_ALIGNMENT);
        button.addActionListener(e -> navigate(key));
        navigation.put(key, button);
        sidebar.add(button);
        sidebar.add(Box.createVerticalStrut(10));
    }

    private void navigate(String key) {
        currentPage = key;
        pageLayout.show(pages, key);
        navigation.forEach((name, button) -> button.setNavSelected(name.equals(key)));
        compactNavigation.forEach((name, button) -> button.setNavSelected(name.equals(key)));
        switch (key) {
            case "overview" -> loadOverview();
            case "logs" -> { loadApplicationFilters(); loadLogs(); }
            case "health" -> healthPanel.reload();
            case "applications" -> applicationPanel.reload();
        }
    }

    private JPanel createOverviewPage() {
        JPanel main = UiStyles.transparent(new BorderLayout());
        main.setBackground(UiStyles.BACKGROUND);
        main.setOpaque(true);

        UiStyles.WidthTrackingPanel content = new UiStyles.WidthTrackingPanel(new BorderLayout(0, 22));
        content.setOpaque(false);
        content.setBorder(BorderFactory.createEmptyBorder(25, 24, 25, 24));

        JPanel header = UiStyles.transparent(new BorderLayout());
        JPanel greeting = UiStyles.transparent(new GridLayout(3, 1, 0, 3));
        greeting.add(UiStyles.label("YOUR OVERVIEW", 11, true, UiStyles.PRIMARY));
        greeting.add(UiStyles.label("Everything, in one place.", 28, true, UiStyles.INK));
        greeting.add(UiStyles.label("A clear view of your services, logs and health.",
                13, false, UiStyles.MUTED));
        header.add(greeting, BorderLayout.WEST);
        header.add(overviewStatus, BorderLayout.SOUTH);
        content.add(header, BorderLayout.NORTH);

        JPanel details = UiStyles.transparent(new BorderLayout(0, 22));
        JPanel metrics = UiStyles.transparent(new GridLayout(1, 4, 14, 0));
        overviewMetrics = metrics;
        metrics.add(metric("REGISTERED APPS", appsCount, UiStyles.PRIMARY));
        metrics.add(metric("TOTAL LOGS", logsCount, UiStyles.GREEN));
        metrics.add(metric("ERROR EVENTS", errorsCount, UiStyles.RED));
        metrics.add(metric("HEALTHY APPS", healthyCount, UiStyles.GREEN));
        metrics.setPreferredSize(new Dimension(100, 146));
        details.add(metrics, BorderLayout.NORTH);

        JPanel twoColumns = UiStyles.transparent(new GridLayout(1, 2, 16, 0));
        overviewColumns = twoColumns;
        UiStyles.CardPanel servicesCard = UiStyles.card(new BorderLayout(0, 12), 19);
        servicesCard.add(UiStyles.label("Your services", 17, true, UiStyles.INK), BorderLayout.NORTH);
        JPanel servicesBody = UiStyles.transparent(new BorderLayout());
        servicesBody.add(servicesList, BorderLayout.NORTH);
        servicesCard.add(servicesBody, BorderLayout.CENTER);

        UiStyles.CardPanel activityCard = UiStyles.card(new BorderLayout(0, 12), 19);
        activityCard.add(UiStyles.label("Recent activity", 17, true, UiStyles.INK), BorderLayout.NORTH);
        JPanel activityBody = UiStyles.transparent(new BorderLayout());
        activityBody.add(recentList, BorderLayout.NORTH);
        activityCard.add(activityBody, BorderLayout.CENTER);
        twoColumns.add(servicesCard);
        twoColumns.add(activityCard);
        details.add(twoColumns, BorderLayout.CENTER);
        twoColumns.setPreferredSize(new Dimension(100, 345));
        content.add(details, BorderLayout.CENTER);

        JScrollPane scroller = UiStyles.scroll(content);
        scroller.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroller.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        scroller.getViewport().setBackground(UiStyles.BACKGROUND);
        main.add(scroller, BorderLayout.CENTER);
        return main;
    }

    private UiStyles.CardPanel metric(String title, JLabel counter, Color accent) {
        UiStyles.CardPanel card = UiStyles.card(new BorderLayout(0, 12), 19);
        card.add(UiStyles.label(title, 11, true, UiStyles.MUTED), BorderLayout.NORTH);
        JPanel center = UiStyles.transparent(new BorderLayout());
        center.add(counter, BorderLayout.WEST);
        JLabel symbol = UiStyles.label("●", 17, true, accent);
        center.add(symbol, BorderLayout.EAST);
        card.add(center, BorderLayout.CENTER);
        card.add(UiStyles.label("Updated automatically", 11, false, UiStyles.MUTED),
                BorderLayout.SOUTH);
        return card;
    }

    private JPanel createLogsPage() {
        JPanel main = new JPanel(new BorderLayout(0, 14));
        main.setBackground(UiStyles.BACKGROUND);
        main.setBorder(BorderFactory.createEmptyBorder(18, 18, 18, 18));

        JPanel heading = UiStyles.transparent(new BorderLayout());
        JPanel titles = UiStyles.transparent(new GridLayout(2, 1, 0, 3));
        titles.add(UiStyles.label("Application logs", 26, true, UiStyles.INK));
        titles.add(UiStyles.label("Explore events from all connected services.",
                12, false, UiStyles.MUTED));
        heading.add(titles, BorderLayout.WEST);
        // A compact header avoids collisions when the window is narrow.

        UiStyles.styleField(searchField);
        searchField.putClientProperty("JTextField.placeholderText", "Search messages...");
        UiStyles.styleCombo(applicationFilter);
        UiStyles.styleCombo(severityFilter);
        UiStyles.styleCombo(timeFilter);
        searchField.addActionListener(e -> loadLogs());
        applyButton.addActionListener(e -> loadLogs());
        refreshButton.addActionListener(e -> loadLogs());

        JPanel filterFields = UiStyles.transparent(new UiStyles.WrapLayout(FlowLayout.LEFT, 10, 4));
        filterFields.add(UiStyles.label("Search", 12, true, UiStyles.MUTED));
        filterFields.add(searchField);
        filterFields.add(UiStyles.label("App", 12, true, UiStyles.MUTED));
        filterFields.add(applicationFilter);
        filterFields.add(UiStyles.label("Level", 12, true, UiStyles.MUTED));
        filterFields.add(severityFilter);
        filterFields.add(UiStyles.label("Time", 12, true, UiStyles.MUTED));
        filterFields.add(timeFilter);
        JPanel filterActions = UiStyles.transparent(new FlowLayout(FlowLayout.RIGHT, 9, 2));
        filterActions.add(refreshButton);
        filterActions.add(applyButton);
        UiStyles.CardPanel filterCard = UiStyles.card(new BorderLayout(0, 2), 9);
        filterCard.add(filterFields, BorderLayout.CENTER);
        filterCard.add(filterActions, BorderLayout.SOUTH);
        // Re-measure when the row wraps on narrower windows.
        filterCard.addComponentListener(new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent e) {
                filterFields.revalidate();
            }
        });

        JPanel top = UiStyles.transparent(new BorderLayout(0, 17));
        top.add(heading, BorderLayout.NORTH);
        top.add(filterCard, BorderLayout.CENTER);
        main.add(top, BorderLayout.NORTH);

        JTable table = new JTable(logModel);
        UiStyles.styleTable(table);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF); // scroll horizontally on narrow screens
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getColumnModel().getColumn(0).setPreferredWidth(55);
        table.getColumnModel().getColumn(1).setPreferredWidth(90);
        table.getColumnModel().getColumn(2).setPreferredWidth(210);
        table.getColumnModel().getColumn(3).setPreferredWidth(105);
        table.getColumnModel().getColumn(4).setPreferredWidth(460);
        table.getColumnModel().getColumn(3).setCellRenderer(new UiStyles.StatusCellRenderer());
        table.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                int selected = table.getSelectedRow();
                if (e.getClickCount() == 2 && selected >= 0) {
                    showLogDetails(table.convertRowIndexToModel(selected));
                }
            }
        });

        UiStyles.CardPanel tableCard = UiStyles.card(new BorderLayout(0, 14), 16);
        JPanel tableHeader = UiStyles.transparent(new BorderLayout());
        tableHeader.add(UiStyles.label("Event history", 16, true, UiStyles.INK), BorderLayout.WEST);
        tableHeader.add(UiStyles.label("Double-click a row for details", 11, false, UiStyles.MUTED),
                BorderLayout.EAST);
        tableCard.add(tableHeader, BorderLayout.NORTH);
        tableCard.add(UiStyles.scroll(table), BorderLayout.CENTER);

        JPanel footer = UiStyles.transparent(new GridLayout(2, 1, 0, 6));
        footer.add(summaryLabel);
        footer.add(logStatus);
        tableCard.add(footer, BorderLayout.SOUTH);
        main.add(tableCard, BorderLayout.CENTER);
        return main;
    }

    private void showLogDetails(int modelRow) {
        JPanel detail = UiStyles.transparent(new BorderLayout(0, 14));
        JPanel properties = UiStyles.transparent(new GridLayout(4, 2, 10, 9));
        String[] names = {"Log ID", "Application", "Timestamp", "Severity"};
        for (int i = 0; i < names.length; i++) {
            properties.add(UiStyles.label(names[i], 12, true, UiStyles.MUTED));
            properties.add(UiStyles.label(String.valueOf(logModel.getValueAt(modelRow, i)),
                    13, false, UiStyles.INK));
        }
        detail.add(properties, BorderLayout.NORTH);
        JTextArea message = new JTextArea(String.valueOf(logModel.getValueAt(modelRow, 4)), 5, 39);
        message.setEditable(false);
        message.setLineWrap(true);
        message.setWrapStyleWord(true);
        message.setFont(new Font("SansSerif", Font.PLAIN, 13));
        message.setBackground(new Color(249, 250, 253));
        message.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        detail.add(UiStyles.scroll(message), BorderLayout.CENTER);
        JOptionPane.showMessageDialog(this, detail, "Event details",
                JOptionPane.INFORMATION_MESSAGE);
    }

    private String timeCutoff() {
        String selected = (String) timeFilter.getSelectedItem();
        Instant now = Instant.now();
        if (selected == null) return null;
        return switch (selected) {
            case "Last 1 hour" -> now.minus(Duration.ofHours(1)).toString();
            case "Last 24 hours" -> now.minus(Duration.ofHours(24)).toString();
            case "Last 7 days" -> now.minus(Duration.ofDays(7)).toString();
            default -> null;
        };
    }

    private void loadApplicationFilters() {
        if (loadingFilters) return;
        loadingFilters = true;
        String previous = (String) applicationFilter.getSelectedItem();
        new SwingWorker<List<String>, Void>() {
            @Override protected List<String> doInBackground() throws Exception {
                List<String> result = new ArrayList<>();
                String sql = "SELECT service_id FROM applications ORDER BY service_id";
                try (Connection connection = DatabaseManager.getConnection();
                     PreparedStatement stmt = connection.prepareStatement(sql);
                     ResultSet rs = stmt.executeQuery()) {
                    while (rs.next()) result.add(rs.getString(1));
                }
                return result;
            }
            @Override protected void done() {
                try {
                    List<String> apps = get();
                    applicationFilter.removeAllItems();
                    applicationFilter.addItem("All");
                    for (String app : apps) applicationFilter.addItem(app);
                    applicationFilter.setSelectedItem(previous != null &&
                            ("All".equals(previous) || apps.contains(previous)) ? previous : "All");
                    if ("logs".equals(currentPage)) loadLogs();
                } catch (Exception e) {
                    logStatus.setText("Unable to load services: " + reason(e));
                } finally { loadingFilters = false; }
            }
        }.execute();
    }

    private void loadLogs() {
        if (loadingLogs) return;
        loadingLogs = true;
        String search = searchField.getText().trim();
        String app = (String) applicationFilter.getSelectedItem();
        String severity = (String) severityFilter.getSelectedItem();
        String cutoff = timeCutoff();
        String selectedApp = app == null ? "All" : app;
        String selectedLevel = severity == null ? "All" : severity;
        logStatus.setText("Updating event history...");
        applyButton.setEnabled(false);
        refreshButton.setEnabled(false);
        new SwingWorker<List<Object[]>, Void>() {
            @Override protected List<Object[]> doInBackground() throws Exception {
                List<Object[]> rows = new ArrayList<>();
                String sql = """
                        SELECT id, service_id, timestamp, severity, message FROM logs
                        WHERE (? = 'All' OR service_id = ?)
                          AND (? = 'All' OR severity = ?)
                          AND instr(lower(message), lower(?)) > 0
                          AND (? IS NULL OR julianday(timestamp) >= julianday(?))
                        ORDER BY id DESC
                        """;
                try (Connection connection = DatabaseManager.getConnection();
                     PreparedStatement stmt = connection.prepareStatement(sql)) {
                    stmt.setString(1, selectedApp);
                    stmt.setString(2, selectedApp);
                    stmt.setString(3, selectedLevel);
                    stmt.setString(4, selectedLevel);
                    stmt.setString(5, search);
                    stmt.setString(6, cutoff);
                    stmt.setString(7, cutoff);
                    try (ResultSet rs = stmt.executeQuery()) {
                        while (rs.next()) {
                            rows.add(new Object[]{rs.getInt("id"), rs.getString("service_id"),
                                    rs.getString("timestamp"), rs.getString("severity"),
                                    rs.getString("message")});
                        }
                    }
                }
                return rows;
            }
            @Override protected void done() {
                try {
                    List<Object[]> rows = get();
                    logModel.setRowCount(0);
                    int info = 0, warn = 0, error = 0, debug = 0;
                    for (Object[] row : rows) {
                        logModel.addRow(row);
                        switch ((String) row[3]) {
                            case "INFO" -> info++;
                            case "WARN" -> warn++;
                            case "ERROR" -> error++;
                            case "DEBUG" -> debug++;
                        }
                    }
                    summaryLabel.setText("Matching " + rows.size() + " events    •    INFO " + info
                            + "    WARN " + warn + "    ERROR " + error + "    DEBUG " + debug);
                    logStatus.setText("Last updated " + LocalTime.now().withNano(0)
                            + "    •    Auto-refresh every 5 seconds");
                } catch (Exception e) {
                    logStatus.setText("Could not load logs: " + reason(e));
                } finally {
                    loadingLogs = false;
                    applyButton.setEnabled(true);
                    refreshButton.setEnabled(true);
                }
            }
        }.execute();
    }

    private void loadOverview() {
        if (loadingOverview) return;
        loadingOverview = true;
        new SwingWorker<OverviewData, Void>() {
            @Override protected OverviewData doInBackground() throws Exception {
                try (Connection db = DatabaseManager.getConnection()) {
                    int appCount = queryCount(db, "SELECT COUNT(*) FROM applications");
                    int logCount = queryCount(db, "SELECT COUNT(*) FROM logs");
                    int errors = queryCount(db, "SELECT COUNT(*) FROM logs WHERE severity = 'ERROR'");
                    int healthy = queryCount(db, """
                            SELECT COUNT(*) FROM applications a
                            WHERE a.monitoring_enabled = 1
                              AND (SELECT h.status FROM health_checks h
                                   WHERE h.service_id = a.service_id
                                   ORDER BY h.id DESC LIMIT 1) = 'UP'
                            """);
                    List<ServiceState> services = new ArrayList<>();
                    String statusSql = """
                            SELECT a.name, a.service_id, a.monitoring_enabled,
                                   (SELECT h.status FROM health_checks h
                                    WHERE h.service_id = a.service_id
                                    ORDER BY h.id DESC LIMIT 1) AS latest_status
                            FROM applications a ORDER BY a.name
                            """;
                    try (PreparedStatement stmt = db.prepareStatement(statusSql);
                         ResultSet rs = stmt.executeQuery()) {
                        while (rs.next()) {
                            boolean enabled = rs.getInt("monitoring_enabled") != 0;
                            String status = enabled ? rs.getString("latest_status") : "DISABLED";
                            services.add(new ServiceState(rs.getString("name"),
                                    rs.getString("service_id"), status == null ? "UNKNOWN" : status,
                                    enabled));
                        }
                    }
                    List<RecentLog> recent = new ArrayList<>();
                    try (PreparedStatement stmt = db.prepareStatement("""
                            SELECT service_id, severity, message FROM logs
                            ORDER BY id DESC LIMIT 5
                            """);
                         ResultSet rs = stmt.executeQuery()) {
                        while (rs.next()) recent.add(new RecentLog(rs.getString(1),
                                rs.getString(2), rs.getString(3)));
                    }
                    return new OverviewData(appCount, logCount, errors, healthy, services, recent);
                }
            }
            @Override protected void done() {
                try {
                    OverviewData d = get();
                    appsCount.setText(String.valueOf(d.apps()));
                    logsCount.setText(String.valueOf(d.logs()));
                    errorsCount.setText(String.valueOf(d.errors()));
                    healthyCount.setText(String.valueOf(d.healthy()));
                    servicesList.removeAll();
                    if (d.services().isEmpty()) servicesList.add(emptyRow("No applications registered yet."));
                    for (ServiceState service : d.services()) {
                        servicesList.add(serviceRow(service));
                    }
                    servicesList.revalidate();
                    servicesList.repaint();
                    recentList.removeAll();
                    if (d.recent().isEmpty()) recentList.add(emptyRow("No logs yet. Start Sales or Stock."));
                    for (RecentLog log : d.recent()) recentList.add(activityRow(log));
                    recentList.revalidate();
                    recentList.repaint();
                    overviewStatus.setText("Updated at " + LocalTime.now().withNano(0));
                } catch (Exception e) {
                    overviewStatus.setText("Overview refresh unavailable");
                    overviewStatus.setToolTipText(reason(e));
                } finally { loadingOverview = false; }
            }
        }.execute();
    }

    private int queryCount(Connection db, String sql) throws Exception {
        try (PreparedStatement stmt = db.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    private JPanel emptyRow(String text) {
        JPanel row = UiStyles.transparent(new BorderLayout());
        row.setBorder(BorderFactory.createEmptyBorder(14, 0, 14, 0));
        row.add(UiStyles.label(text, 12, false, UiStyles.MUTED));
        return row;
    }

    private JPanel serviceRow(ServiceState s) {
        JPanel row = UiStyles.transparent(new BorderLayout());
        row.setBorder(BorderFactory.createEmptyBorder(11, 2, 11, 2));
        JPanel left = UiStyles.transparent(new GridLayout(2, 1, 0, 4));
        left.add(UiStyles.label(s.name(), 13, true, UiStyles.INK));
        left.add(UiStyles.label(s.id(), 11, false, UiStyles.MUTED));
        row.add(left, BorderLayout.WEST);
        JLabel status = UiStyles.label(UiStyles.displayStatus(s.status()), 12, true,
                UiStyles.statusColor(s.status()));
        row.add(status, BorderLayout.EAST);
        return row;
    }

    private JPanel activityRow(RecentLog log) {
        JPanel row = UiStyles.transparent(new BorderLayout(8, 0));
        row.setBorder(BorderFactory.createEmptyBorder(12, 2, 12, 2));
        JLabel level = UiStyles.label(UiStyles.displayStatus(log.severity()), 12, true,
                UiStyles.statusColor(log.severity()));
        level.setPreferredSize(new Dimension(88, 23));
        row.add(level, BorderLayout.WEST);
        String message = log.message() == null ? "" : log.message();
        if (message.length() > 53) message = message.substring(0, 50) + "...";
        JLabel messageLabel = UiStyles.label(message, 12, false, UiStyles.INK);
        messageLabel.setToolTipText(log.service() + ": " + log.message());
        row.add(messageLabel, BorderLayout.CENTER);
        return row;
    }

    private static String reason(Exception e) {
        Throwable cause = e.getCause() == null ? e : e.getCause();
        return cause.getMessage() == null ? cause.toString() : cause.getMessage();
    }
}
