package com.servicewatch.ui;

import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.JTableHeader;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;

/** Shared visual language for the ServiceWatch desktop interface. Java 21 / Swing. */
public final class UiStyles {
    private UiStyles() { }

    public static final Color BACKGROUND = new Color(247, 248, 252);
    public static final Color SIDEBAR = new Color(252, 251, 255);
    public static final Color SURFACE = Color.WHITE;
    public static final Color PRIMARY = new Color(109, 93, 246);
    public static final Color PRIMARY_SOFT = new Color(238, 234, 255);
    public static final Color INK = new Color(38, 40, 64);
    public static final Color MUTED = new Color(117, 123, 145);
    public static final Color BORDER = new Color(231, 233, 242);
    public static final Color GREEN = new Color(19, 143, 111);
    public static final Color GREEN_SOFT = new Color(225, 248, 238);
    public static final Color RED = new Color(210, 74, 100);
    public static final Color RED_SOFT = new Color(255, 235, 239);
    public static final Color AMBER = new Color(176, 119, 26);
    public static final Color AMBER_SOFT = new Color(255, 247, 226);

    public static JLabel label(String text, int size, boolean bold, Color color) {
        JLabel label = new JLabel(text);
        label.setFont(new Font("SansSerif", bold ? Font.BOLD : Font.PLAIN, size));
        label.setForeground(color);
        return label;
    }

    public static JPanel vertical(int gap) {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setOpaque(false);
        return p;
    }

    public static JPanel transparent(LayoutManager layout) {
        JPanel p = new JPanel(layout);
        p.setOpaque(false);
        return p;
    }

    public static CardPanel card(LayoutManager layout, int padding) {
        CardPanel p = new CardPanel(layout);
        p.setBorder(BorderFactory.createEmptyBorder(padding, padding, padding, padding));
        return p;
    }

    public static void styleTable(JTable table) {
        table.setFont(new Font("SansSerif", Font.PLAIN, 13));
        table.setForeground(INK);
        table.setBackground(SURFACE);
        table.setSelectionBackground(PRIMARY_SOFT);
        table.setSelectionForeground(INK);
        table.setRowHeight(42);
        table.setShowVerticalLines(false);
        table.setShowHorizontalLines(true);
        table.setGridColor(new Color(241, 242, 248));
        table.setIntercellSpacing(new Dimension(0, 1));
        table.setFillsViewportHeight(true);
        table.setAutoCreateRowSorter(true);

        JTableHeader header = table.getTableHeader();
        header.setFont(new Font("SansSerif", Font.BOLD, 12));
        header.setForeground(MUTED);
        header.setBackground(new Color(250, 250, 253));
        header.setPreferredSize(new Dimension(0, 39));
        header.setReorderingAllowed(false);

        DefaultTableCellRenderer basic = new DefaultTableCellRenderer();
        basic.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
        table.setDefaultRenderer(Object.class, basic);
        table.setDefaultRenderer(Integer.class, basic);
    }

    public static JScrollPane scroll(Component content) {
        JScrollPane sp = new JScrollPane(content);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.getViewport().setBackground(SURFACE);
        sp.getVerticalScrollBar().setUnitIncrement(20);
        return sp;
    }

    public static void styleField(JTextField field) {
        field.setFont(new Font("SansSerif", Font.PLAIN, 13));
        field.setPreferredSize(new Dimension(100, 38));
        field.putClientProperty("JTextField.placeholderText", "");
    }

    public static void styleCombo(JComboBox<?> combo) {
        combo.setFont(new Font("SansSerif", Font.PLAIN, 13));
        combo.setPreferredSize(new Dimension(120, 38));
    }

    public static Button button(String text, boolean primary) {
        return new Button(text, primary);
    }

    public static String displayStatus(String status) {
        if (status == null) return "UNKNOWN";
        return switch (status.toUpperCase()) {
            case "UP" -> "●  UP";
            case "DOWN" -> "●  DOWN";
            case "DISABLED" -> "●  PAUSED";
            case "ENABLED" -> "●  Enabled";
            case "INFO" -> "●  INFO";
            case "WARN" -> "●  WARN";
            case "ERROR" -> "●  ERROR";
            case "DEBUG" -> "●  DEBUG";
            default -> "●  " + status;
        };
    }

    public static Color statusColor(String value) {
        if (value == null) return MUTED;
        return switch (value.toUpperCase()) {
            case "UP", "ENABLED", "INFO" -> GREEN;
            case "DOWN", "ERROR" -> RED;
            case "WARN" -> AMBER;
            case "DEBUG" -> PRIMARY;
            default -> MUTED;
        };
    }

    public static class StatusCellRenderer extends DefaultTableCellRenderer {
        public StatusCellRenderer() {
            setBorder(BorderFactory.createEmptyBorder(0, 13, 0, 5));
            setFont(new Font("SansSerif", Font.BOLD, 12));
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value,
                                                       boolean selected, boolean focus,
                                                       int row, int column) {
            super.getTableCellRendererComponent(table, value, selected, focus, row, column);
            String s = value == null ? "UNKNOWN" : String.valueOf(value);
            setText(displayStatus(s));
            setForeground(statusColor(s));
            setBackground(selected ? PRIMARY_SOFT : SURFACE);
            return this;
        }
    }


    /** Flow layout that reports extra height when controls wrap onto new lines. */
    public static class WrapLayout extends FlowLayout {
        public WrapLayout(int alignment, int hgap, int vgap) {
            super(alignment, hgap, vgap);
        }

        @Override public Dimension preferredLayoutSize(Container target) {
            return layoutSize(target, true);
        }
        @Override public Dimension minimumLayoutSize(Container target) {
            Dimension d = layoutSize(target, false);
            d.width = Math.max(1, d.width - (getHgap() + 1));
            return d;
        }
        private Dimension layoutSize(Container target, boolean preferred) {
            synchronized (target.getTreeLock()) {
                int maxWidth = target.getWidth();
                if (maxWidth <= 0) maxWidth = 740;
                Insets insets = target.getInsets();
                int available = Math.max(1, maxWidth - insets.left - insets.right - getHgap() * 2);
                int rowWidth = 0, rowHeight = 0, height = 0, widest = 0;
                for (Component c : target.getComponents()) {
                    if (!c.isVisible()) continue;
                    Dimension d = preferred ? c.getPreferredSize() : c.getMinimumSize();
                    int nextWidth = rowWidth == 0 ? d.width : rowWidth + getHgap() + d.width;
                    if (rowWidth > 0 && nextWidth > available) {
                        height += rowHeight + getVgap();
                        widest = Math.max(widest, rowWidth);
                        rowWidth = d.width;
                        rowHeight = d.height;
                    } else {
                        rowWidth = nextWidth;
                        rowHeight = Math.max(rowHeight, d.height);
                    }
                }
                height += rowHeight;
                widest = Math.max(widest, rowWidth);
                return new Dimension(
                        Math.min(maxWidth, widest + insets.left + insets.right + getHgap() * 2),
                        height + insets.top + insets.bottom + getVgap() * 2);
            }
        }
    }

    /** Scrollable form/content panel that follows viewport width. */
    public static class WidthTrackingPanel extends JPanel implements Scrollable {
        public WidthTrackingPanel(LayoutManager layout) { super(layout); }
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) { return 24; }
        @Override public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) { return 100; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }

    public static class CardPanel extends JPanel {
        public CardPanel(LayoutManager layout) {
            super(layout);
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D gg = (Graphics2D) g.create();
            gg.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON);
            gg.setColor(SURFACE);
            gg.fillRoundRect(1, 1, getWidth() - 2, getHeight() - 2, 20, 20);
            gg.setColor(BORDER);
            gg.setStroke(new BasicStroke(1f));
            gg.drawRoundRect(1, 1, getWidth() - 2, getHeight() - 2, 20, 20);
            gg.dispose();
            super.paintComponent(g);
        }
    }

    public static class Button extends JButton {
        private final boolean primary;
        private boolean hovered;
        private boolean selected;

        public Button(String text, boolean primary) {
            super(text);
            this.primary = primary;
            setFont(new Font("SansSerif", Font.BOLD, 12));
            setFocusPainted(false);
            setBorderPainted(false);
            setContentAreaFilled(false);
            setOpaque(false);
            setForeground(primary ? Color.WHITE : INK);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setMargin(new Insets(10, 16, 10, 16));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hovered = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hovered = false; repaint(); }
            });
        }

        public void setNavSelected(boolean value) {
            selected = value;
            setForeground(value ? PRIMARY : MUTED);
            repaint();
        }

        @Override
        public Dimension getPreferredSize() {
            Dimension d = super.getPreferredSize();
            return new Dimension(Math.max(d.width + 12, 115), Math.max(d.height + 5, 39));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D gg = (Graphics2D) g.create();
            gg.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON);
            Color bg;
            if (!isEnabled()) bg = new Color(221, 223, 234);
            else if (primary) bg = hovered ? new Color(91, 76, 218) : PRIMARY;
            else if (selected) bg = PRIMARY_SOFT;
            else bg = hovered ? new Color(242, 241, 250) : Color.WHITE;
            gg.setColor(bg);
            gg.fill(new RoundRectangle2D.Double(1, 1, getWidth() - 2, getHeight() - 2, 13, 13));
            if (!primary && !selected) {
                gg.setColor(BORDER);
                gg.draw(new RoundRectangle2D.Double(1, 1, getWidth() - 2, getHeight() - 2, 13, 13));
            }
            gg.dispose();
            super.paintComponent(g);
        }
    }
}
