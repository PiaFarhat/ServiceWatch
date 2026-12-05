package com.servicewatch.ui;

import com.servicewatch.database.DatabaseManager;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** Application registration and editing. IDs remain immutable after registration. */
public class ApplicationPanel extends JPanel {

    private final DefaultTableModel model = new DefaultTableModel(
            new String[]{"Service ID", "Application name", "Host", "Health port", "Monitoring"}, 0) {
        @Override public boolean isCellEditable(int row, int col) { return false; }
    };
    private final JTable table = new JTable(model);
    private final JTextField idField = new JTextField();
    private final JTextField nameField = new JTextField();
    private final JTextField hostField = new JTextField("localhost");
    private final JTextField portField = new JTextField();
    private final JCheckBox enabledBox = new JCheckBox("Monitor this application", true);
    private final UiStyles.Button addButton = UiStyles.button("Add application", true);
    private final UiStyles.Button saveButton = UiStyles.button("Save changes", true);
    private final UiStyles.Button clearButton = UiStyles.button("Clear", false);
    private final UiStyles.Button refreshButton = UiStyles.button("Refresh list", false);
    private final JLabel feedback = UiStyles.label("Select a service to edit, or register a new one.",
            12, false, UiStyles.MUTED);
    private boolean loading;
    private boolean saving;

    private record App(String id, String name, String host, int port, boolean enabled) { }

    private boolean stacked = true;
    private final JPanel responsiveCards = UiStyles.transparent(new GridBagLayout());
    private final UiStyles.CardPanel formCard = UiStyles.card(new BorderLayout(0, 14), 19);
    private final UiStyles.CardPanel tableCard = UiStyles.card(new BorderLayout(0, 14), 17);
    private boolean responsiveReady = false;

    public ApplicationPanel() {
        setLayout(new BorderLayout(0, 12));
        setBackground(UiStyles.BACKGROUND);
        setBorder(BorderFactory.createEmptyBorder(18, 18, 14, 18));

        JPanel heading = UiStyles.transparent(new GridLayout(2, 1, 0, 4));
        heading.add(UiStyles.label("Applications", 26, true, UiStyles.INK));
        heading.add(UiStyles.label("Register services and control how they're monitored.",
                12, false, UiStyles.MUTED));
        add(heading, BorderLayout.NORTH);

        // Everything in the form is laid out in document order. The form has a
        // real preferred height rather than being squeezed into a fixed-height card.
        JPanel formContents = UiStyles.transparent(new GridBagLayout());
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.weightx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.insets = new Insets(0, 0, 5, 0);
        gc.gridy = 0;
        formContents.add(UiStyles.label("Service settings", 17, true, UiStyles.INK), gc);
        field(formContents, gc, 1, "Service ID", idField);
        field(formContents, gc, 3, "Application name", nameField);
        field(formContents, gc, 5, "Host", hostField);
        field(formContents, gc, 7, "Health port", portField);
        gc.gridy = 9;
        gc.insets = new Insets(12, 0, 12, 0);
        enabledBox.setOpaque(false);
        enabledBox.setForeground(UiStyles.INK);
        enabledBox.setFont(new Font("SansSerif", Font.PLAIN, 13));
        formContents.add(enabledBox, gc);

        JPanel actions = UiStyles.transparent(new GridLayout(3, 1, 0, 9));
        actions.add(addButton);
        actions.add(saveButton);
        actions.add(clearButton);
        gc.gridy = 10;
        gc.insets = new Insets(4, 0, 0, 0);
        formContents.add(actions, gc);
        formCard.add(formContents, BorderLayout.NORTH);
        saveButton.setEnabled(false);

        JPanel tableTitle = UiStyles.transparent(new BorderLayout(8, 0));
        tableTitle.add(UiStyles.label("Registered services", 17, true, UiStyles.INK), BorderLayout.CENTER);
        tableTitle.add(refreshButton, BorderLayout.EAST);
        tableCard.add(tableTitle, BorderLayout.NORTH);
        UiStyles.styleTable(table);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        table.getColumnModel().getColumn(0).setPreferredWidth(115);
        table.getColumnModel().getColumn(1).setPreferredWidth(170);
        table.getColumnModel().getColumn(2).setPreferredWidth(115);
        table.getColumnModel().getColumn(3).setPreferredWidth(105);
        table.getColumnModel().getColumn(4).setPreferredWidth(115);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getColumnModel().getColumn(4).setCellRenderer(new UiStyles.StatusCellRenderer());
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !saving && table.getSelectedRow() >= 0) {
                populateSelected();
            }
        });
        JScrollPane tableScroll = UiStyles.scroll(table);
        tableScroll.setPreferredSize(new Dimension(640, 350));
        tableScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        tableCard.add(tableScroll, BorderLayout.CENTER);

        UiStyles.WidthTrackingPanel document =
                new UiStyles.WidthTrackingPanel(new BorderLayout());
        document.setOpaque(false);
        document.add(responsiveCards, BorderLayout.NORTH);
        JScrollPane outer = UiStyles.scroll(document);
        outer.getViewport().setBackground(UiStyles.BACKGROUND);
        outer.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        add(outer, BorderLayout.CENTER);
        add(feedback, BorderLayout.SOUTH);
        // Use vertical stacking as the default so narrow screens never overlap.
        reflowCards(true);
        document.addComponentListener(new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent e) {
                reflowCards(document.getWidth() < 940);
            }
        });

        addButton.addActionListener(e -> save(false));
        saveButton.addActionListener(e -> save(true));
        clearButton.addActionListener(e -> clear());
        refreshButton.addActionListener(e -> reload());
        reload();
    }

    private void reflowCards(boolean vertical) {
        if (responsiveCards.getComponentCount() != 0 && stacked == vertical) return;
        stacked = vertical;
        responsiveCards.removeAll();
        GridBagConstraints gc = new GridBagConstraints();
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.anchor = GridBagConstraints.NORTHWEST;
        gc.weighty = 0;
        if (vertical) {
            gc.gridx = 0;
            gc.gridy = 0;
            gc.weightx = 1;
            gc.insets = new Insets(0, 0, 14, 0);
            responsiveCards.add(formCard, gc);
            gc.gridy = 1;
            gc.insets = new Insets(0, 0, 0, 0);
            gc.weighty = 1;
            responsiveCards.add(tableCard, gc);
        } else {
            gc.gridy = 0;
            gc.gridx = 0;
            gc.weightx = 0.35;
            gc.insets = new Insets(0, 0, 0, 14);
            responsiveCards.add(formCard, gc);
            gc.gridx = 1;
            gc.weightx = 0.65;
            gc.insets = new Insets(0, 0, 0, 0);
            responsiveCards.add(tableCard, gc);
        }
        responsiveCards.revalidate();
        responsiveCards.repaint();
    }

    private void field(JPanel panel, GridBagConstraints gc, int labelRow,
                       String title, JTextField field) {
        gc.gridy = labelRow;
        gc.insets = new Insets(10, 0, 4, 0);
        panel.add(UiStyles.label(title, 12, true, UiStyles.MUTED), gc);
        gc.gridy = labelRow + 1;
        gc.insets = new Insets(0, 0, 3, 0);
        UiStyles.styleField(field);
        panel.add(field, gc);
    }

    private void populateSelected() {
        int row = table.convertRowIndexToModel(table.getSelectedRow());
        idField.setText(String.valueOf(model.getValueAt(row, 0)));
        nameField.setText(String.valueOf(model.getValueAt(row, 1)));
        hostField.setText(String.valueOf(model.getValueAt(row, 2)));
        portField.setText(String.valueOf(model.getValueAt(row, 3)));
        enabledBox.setSelected("Enabled".equals(model.getValueAt(row, 4)));
        idField.setEditable(false);
        addButton.setEnabled(false);
        saveButton.setEnabled(true);
        feedback.setText("Editing " + idField.getText() + ". Service IDs cannot be changed.");
    }

    private void clear() {
        table.clearSelection();
        idField.setText("");
        nameField.setText("");
        hostField.setText("localhost");
        portField.setText("");
        enabledBox.setSelected(true);
        idField.setEditable(true);
        addButton.setEnabled(!saving);
        saveButton.setEnabled(false);
        feedback.setText("Ready to register a new service.");
    }

    private App fromForm() {
        String id = idField.getText().trim();
        String name = nameField.getText().trim();
        String host = hostField.getText().trim();
        if (!id.matches("[A-Za-z0-9_-]+")) {
            throw new IllegalArgumentException(
                    "Service ID must contain only letters, numbers, _ or -.");
        }
        if (name.isBlank() || host.isBlank()) {
            throw new IllegalArgumentException("Application name and host are required.");
        }
        int port;
        try {
            port = Integer.parseInt(portField.getText().trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Health port must be a number.");
        }
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("Health port must be between 1 and 65535.");
        }
        return new App(id, name, host, port, enabledBox.isSelected());
    }

    private void save(boolean editing) {
        if (saving || (editing && table.getSelectedRow() < 0)) return;
        App app;
        try {
            app = fromForm();
        } catch (IllegalArgumentException e) {
            JOptionPane.showMessageDialog(this, e.getMessage(),
                    "Check application details", JOptionPane.WARNING_MESSAGE);
            return;
        }
        saving = true;
        addButton.setEnabled(false);
        saveButton.setEnabled(false);
        feedback.setText("Saving application...");
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                String sql = editing ? """
                        UPDATE applications
                        SET name=?, host=?, health_port=?, monitoring_enabled=?
                        WHERE service_id=?
                        """ : """
                        INSERT INTO applications
                        (service_id, name, host, health_port, monitoring_enabled)
                        VALUES (?, ?, ?, ?, ?)
                        """;
                try (Connection db = DatabaseManager.getConnection();
                     PreparedStatement stmt = db.prepareStatement(sql)) {
                    if (editing) {
                        stmt.setString(1, app.name());
                        stmt.setString(2, app.host());
                        stmt.setInt(3, app.port());
                        stmt.setInt(4, app.enabled() ? 1 : 0);
                        stmt.setString(5, app.id());
                    } else {
                        stmt.setString(1, app.id());
                        stmt.setString(2, app.name());
                        stmt.setString(3, app.host());
                        stmt.setInt(4, app.port());
                        stmt.setInt(5, app.enabled() ? 1 : 0);
                    }
                    if (stmt.executeUpdate() != 1) throw new SQLException("Save did not update a row.");
                }
                return null;
            }
            @Override protected void done() {
                saving = false;
                try {
                    get();
                    clear();
                    feedback.setText("Application saved successfully.");
                    reload();
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    feedback.setText("Save failed.");
                    JOptionPane.showMessageDialog(ApplicationPanel.this,
                            cause.getMessage(), "Cannot save service", JOptionPane.ERROR_MESSAGE);
                    addButton.setEnabled(!editing);
                    saveButton.setEnabled(editing);
                }
            }
        }.execute();
    }

    /** Refresh the registered applications when the screen is opened. */
    public void reload() {
        if (loading || saving) return;
        loading = true;
        refreshButton.setEnabled(false);
        new SwingWorker<List<Object[]>, Void>() {
            @Override protected List<Object[]> doInBackground() throws Exception {
                List<Object[]> rows = new ArrayList<>();
                String sql = """
                        SELECT service_id, name, host, health_port, monitoring_enabled
                        FROM applications ORDER BY name
                        """;
                try (Connection db = DatabaseManager.getConnection();
                     PreparedStatement stmt = db.prepareStatement(sql);
                     ResultSet rs = stmt.executeQuery()) {
                    while (rs.next()) rows.add(new Object[]{rs.getString(1), rs.getString(2),
                            rs.getString(3), rs.getInt(4), rs.getInt(5) == 1 ? "Enabled" : "Disabled"});
                }
                return rows;
            }
            @Override protected void done() {
                try {
                    List<Object[]> rows = get();
                    model.setRowCount(0);
                    for (Object[] row : rows) model.addRow(row);
                    if (!saving) clear();
                    feedback.setText("Registered services: " + rows.size()
                            + "   •   Choose a row to edit its settings.");
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    feedback.setText("Could not load applications: " + cause.getMessage());
                } finally {
                    loading = false;
                    refreshButton.setEnabled(true);
                }
            }
        }.execute();
    }
}
