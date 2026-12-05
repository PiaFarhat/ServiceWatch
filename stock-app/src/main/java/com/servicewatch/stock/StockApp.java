package com.servicewatch.stock;

import com.servicewatch.sdk.ServiceWatchClient;

import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.RoundRectangle2D;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;

/** Responsive desktop demo that embeds the same reusable ServiceWatch SDK JAR. */
public class StockApp {
    private static final Color BG = new Color(247, 248, 252);
    private static final Color INK = new Color(39, 41, 66);
    private static final Color MUTED = new Color(115, 123, 148);
    private static final Color BORDER = new Color(228, 231, 241);
    private static final Color ACCENT = new Color(14, 151, 130);
    private static final Color ACCENT_DARK = new Color(24, 100, 110);
    private static final Color GOOD = new Color(23, 141, 109);
    private static final Color WARN = new Color(178, 122, 28);
    private static final Color ERROR = new Color(209, 76, 102);

    public static void main(String[] args) {
        try {
            // Start listener for PING and a nonblocking background log sender.
            ServiceWatchClient monitor = new ServiceWatchClient(
                    "stock", "localhost", 9000, 9002);
            SwingUtilities.invokeLater(() -> createWindow(monitor));
        } catch (IOException e) {
            SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(null,
                    "Cannot start Stock App: " + e.getMessage(),
                    "Startup error", JOptionPane.ERROR_MESSAGE));
        }
    }

    private static void createWindow(ServiceWatchClient monitor) {
        JFrame frame = new JFrame("ServiceWatch  /  Stock App");
        frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        frame.getContentPane().setBackground(BG);
        Rectangle usable = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        frame.setSize(Math.min(550, Math.max(330, usable.width - 28)),
                Math.min(710, Math.max(400, usable.height - 28)));
        frame.setMinimumSize(new Dimension(Math.min(350, usable.width),
                Math.min(400, usable.height)));
        frame.setLocationRelativeTo(null);

        JPanel shell = new JPanel(new BorderLayout());
        shell.setBackground(BG);
        frame.setContentPane(shell);

        JPanel brand = new JPanel(new BorderLayout());
        brand.setOpaque(false);
        brand.setBorder(BorderFactory.createEmptyBorder(17, 22, 14, 22));
        JLabel brandLabel = new JLabel("◈  servicewatch");
        brandLabel.setForeground(ACCENT);
        brandLabel.setFont(new Font("SansSerif", Font.BOLD, 18));
        JLabel demoLabel = new JLabel("DEMO APPLICATION");
        demoLabel.setForeground(MUTED);
        demoLabel.setFont(new Font("SansSerif", Font.BOLD, 10));
        brand.add(brandLabel, BorderLayout.WEST);
        brand.add(demoLabel, BorderLayout.EAST);
        shell.add(brand, BorderLayout.NORTH);

        ScrollableBody body = new ScrollableBody();
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setBackground(BG);
        body.setBorder(BorderFactory.createEmptyBorder(5, 20, 24, 20));

        GradientHero hero = new GradientHero();
        hero.setLayout(new BorderLayout());
        hero.setBorder(BorderFactory.createEmptyBorder(24, 23, 24, 23));
        hero.setAlignmentX(Component.LEFT_ALIGNMENT);
        hero.setMaximumSize(new Dimension(Integer.MAX_VALUE, 160));
        hero.setPreferredSize(new Dimension(350, 160));

        JLabel eyebrow = new JLabel("INVENTORY  /  LIVE DEMO");
        eyebrow.setForeground(new Color(230, 228, 255));
        eyebrow.setFont(new Font("SansSerif", Font.BOLD, 11));
        JLabel heroTitle = new JLabel("Stock workspace");
        heroTitle.setForeground(Color.WHITE);
        heroTitle.setFont(new Font("SansSerif", Font.BOLD, 26));
        JLabel subtitle = new JLabel("Stay on top of your inventory events.");
        subtitle.setForeground(new Color(240, 238, 255));
        subtitle.setFont(new Font("SansSerif", Font.PLAIN, 12));
        JPanel heroWords = new JPanel(new GridLayout(3, 1, 0, 8));
        heroWords.setOpaque(false);
        heroWords.add(eyebrow);
        heroWords.add(heroTitle);
        heroWords.add(subtitle);
        hero.add(heroWords, BorderLayout.CENTER);
        body.add(hero);
        body.add(Box.createVerticalStrut(23));

        JLabel sectionTitle = new JLabel("Quick actions");
        sectionTitle.setFont(new Font("SansSerif", Font.BOLD, 19));
        sectionTitle.setForeground(INK);
        sectionTitle.setAlignmentX(Component.LEFT_ALIGNMENT);
        body.add(sectionTitle);
        body.add(Box.createVerticalStrut(5));

        JLabel helper = new JLabel("Generate events and watch them appear in the monitor.");
        helper.setFont(new Font("SansSerif", Font.PLAIN, 12));
        helper.setForeground(MUTED);
        helper.setAlignmentX(Component.LEFT_ALIGNMENT);
        body.add(helper);
        body.add(Box.createVerticalStrut(17));

        JLabel feedback = new JLabel("Waiting for an action.");
        feedback.setForeground(MUTED);
        feedback.setFont(new Font("SansSerif", Font.PLAIN, 12));

        ActionTile infoTile = new ActionTile("INFO", "Update stock", "Record a successful stock change", GOOD);
        ActionTile warnTile = new ActionTile("WARN", "Low stock alert", "Flag stock below minimum", WARN);
        ActionTile errorTile = new ActionTile("ERROR", "Stock update failed", "Record an inventory error", ERROR);

        infoTile.addActionListener(e -> report(feedback, monitor.info("Stock quantity updated successfully"), "INFO"));
        warnTile.addActionListener(e -> report(feedback, monitor.warn("Product stock below minimum level"), "WARN"));
        errorTile.addActionListener(e -> report(feedback, monitor.error("Stock update failed"), "ERROR"));

        for (ActionTile tile : new ActionTile[]{infoTile, warnTile, errorTile}) {
            tile.setAlignmentX(Component.LEFT_ALIGNMENT);
            body.add(tile);
            body.add(Box.createVerticalStrut(12));
        }
        body.add(Box.createVerticalStrut(10));
        JLabel footnote = new JLabel("Log methods return immediately; delivery happens in the background.");
        footnote.setForeground(MUTED);
        footnote.setFont(new Font("SansSerif", Font.PLAIN, 11));
        footnote.setAlignmentX(Component.LEFT_ALIGNMENT);
        body.add(footnote);

        JScrollPane scroller = new JScrollPane(body);
        scroller.setBorder(null);
        scroller.getViewport().setBackground(BG);
        scroller.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroller.getVerticalScrollBar().setUnitIncrement(20);
        shell.add(scroller, BorderLayout.CENTER);

        JPanel bottom = new JPanel(new BorderLayout(12, 0));
        bottom.setBackground(Color.WHITE);
        bottom.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, BORDER),
                BorderFactory.createEmptyBorder(15, 22, 15, 22)));
        JLabel statusDot = new JLabel("●  SDK running");
        statusDot.setForeground(GOOD);
        statusDot.setFont(new Font("SansSerif", Font.BOLD, 12));
        bottom.add(statusDot, BorderLayout.WEST);
        bottom.add(feedback, BorderLayout.CENTER);
        shell.add(bottom, BorderLayout.SOUTH);

        AtomicBoolean closing = new AtomicBoolean(false);
        frame.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) {
                if (!closing.compareAndSet(false, true)) return;
                frame.setEnabled(false);
                new Thread(() -> {
                    monitor.close();
                    SwingUtilities.invokeLater(frame::dispose);
                }, "stock-shutdown").start();
            }
        });
        frame.setVisible(true);
    }

    private static void report(JLabel feedback, boolean queued, String level) {
        feedback.setForeground(queued ? GOOD : ERROR);
        feedback.setText(queued ? level + " queued for delivery" : "Could not queue " + level + " log");
    }

    /** Paints a soft brand gradient behind the hero content. */
    private static final class GradientHero extends JPanel {
        GradientHero() { setOpaque(false); }
        @Override protected void paintComponent(Graphics g) {
            Graphics2D x = (Graphics2D) g.create();
            x.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            x.setPaint(new GradientPaint(0, 0, ACCENT, getWidth(), getHeight(), ACCENT_DARK));
            x.fillRoundRect(1, 1, getWidth() - 2, getHeight() - 2, 22, 22);
            x.dispose();
            super.paintComponent(g);
        }
    }

    /** Keyboard- and mouse-operable action card. */
    private static final class ActionTile extends JButton {
        private final String tag;
        private final String title;
        private final String description;
        private final Color accent;
        private boolean hover;

        ActionTile(String tag, String title, String description, Color accent) {
            this.tag = tag;
            this.title = title;
            this.description = description;
            this.accent = accent;
            setText("");
            getAccessibleContext().setAccessibleName(title + ", " + tag);
            setFocusable(true);
            setOpaque(false);
            setFocusPainted(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
            });
        }
        @Override public Dimension getPreferredSize() { return new Dimension(350, 92); }
        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, 92); }
        @Override protected void paintComponent(Graphics g) {
            Graphics2D x = (Graphics2D) g.create();
            x.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            x.setColor(hover ? new Color(253, 252, 255) : Color.WHITE);
            x.fillRoundRect(1, 1, w - 2, h - 2, 17, 17);
            x.setColor(hover ? ACCENT : BORDER);
            x.setStroke(new BasicStroke(hover ? 1.8f : 1f));
            x.drawRoundRect(1, 1, w - 2, h - 2, 17, 17);
            x.setColor(accent);
            x.fillRoundRect(18, 19, 61, 24, 10, 10);
            x.setColor(Color.WHITE);
            x.setFont(new Font("SansSerif", Font.BOLD, 10));
            FontMetrics f = x.getFontMetrics();
            x.drawString(tag, 18 + (61 - f.stringWidth(tag)) / 2, 35);
            x.setColor(INK);
            x.setFont(new Font("SansSerif", Font.BOLD, 16));
            x.drawString(ellipsis(x.getFontMetrics(), title, w - 112), 92, 34);
            x.setColor(MUTED);
            x.setFont(new Font("SansSerif", Font.PLAIN, 12));
            x.drawString(ellipsis(x.getFontMetrics(), description, w - 112), 92, 59);
            x.setColor(ACCENT);
            x.setFont(new Font("SansSerif", Font.BOLD, 16));
            x.drawString("›", Math.max(99, w - 28), 53);
            if (isFocusOwner()) {
                x.setStroke(new BasicStroke(1.4f));
                x.setColor(ACCENT);
                x.drawRoundRect(4, 4, w - 8, h - 8, 15, 15);
            }
            x.dispose();
            super.paintComponent(g);
        }
        private String ellipsis(FontMetrics f, String text, int maxWidth) {
            if (maxWidth < 20) return "";
            if (f.stringWidth(text) <= maxWidth) return text;
            while (!text.isEmpty() && f.stringWidth(text + "...") > maxWidth) {
                text = text.substring(0, text.length() - 1);
            }
            return text + "...";
        }
    }

    private static final class ScrollableBody extends JPanel implements Scrollable {
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return 24; }
        @Override public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return 100; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }
}
