package io.github.jcool_j.pocketil.transit.desktop;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.ComponentOrientation;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.io.IOException;
import java.io.InputStream;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;

/**
 * The PocketIL look on the desktop: the app's palette, Heebo faces, rounded
 * cards and pill buttons, right to left. The same values as the Android tool
 * and the app itself, so the three read as one product.
 */
final class DesktopUi {

    private static boolean dark() {
        String setting = System.getProperty("pocketil.dark");
        if (setting != null) return Boolean.parseBoolean(setting);
        Color background = javax.swing.UIManager.getColor("Panel.background");
        return background != null && background.getRed() + background.getGreen() + background.getBlue() < 384;
    }
    private static final boolean DARK = dark();
    static final Color SURFACE = new Color(DARK ? 0x1C252B : 0xFFFFFF);
    static final Color MENU_SURFACE = new Color(DARK ? 0x1C252B : 0xF1F5F7);
    static final Color TEXT_PRIMARY = new Color(DARK ? 0xE9F1F4 : 0x19282E);
    static final Color TEXT_SECONDARY = new Color(DARK ? 0xBBCBD1 : 0x4C5D63);
    static final Color HAIRLINE = new Color(DARK ? 0x414E55 : 0xDBE3E6);
    static final Color ACCENT = new Color(DARK ? 0x85DAE9 : 0x006273);
    static final Color ON_ACCENT = new Color(DARK ? 0x85DAE9 : 0xFFFFFF);
    static final Color ACCENT_SURFACE = new Color(DARK ? 0x1C252B : 0xC8EFF5);
    static final Color DESTRUCTIVE = new Color(DARK ? 0xFFB4AB : 0xB3261E);

    final Font regular;
    final Font medium;
    final Font bold;

    DesktopUi() {
        regular = load("fonts/heebo_regular.ttf", Font.PLAIN);
        medium = load("fonts/heebo_medium.ttf", Font.PLAIN);
        bold = load("fonts/heebo_bold.ttf", Font.BOLD);
    }

    private static Font load(String resource, int style) {
        try (InputStream in = DesktopUi.class.getResourceAsStream("/" + resource)) {
            if (in != null) return Font.createFont(Font.TRUETYPE_FONT, in);
        } catch (IOException | FontFormatException ignored) {
            // Fall through to the platform face rather than failing to start.
        }
        return new Font(Font.SANS_SERIF, style, 14);
    }

    Font font(Font family, float size) {
        return family.deriveFont(size);
    }

    void rtl(java.awt.Component component) {
        component.setComponentOrientation(ComponentOrientation.RIGHT_TO_LEFT);
    }

    JLabel title(String text) {
        JLabel label = new JLabel(text);
        label.setFont(font(bold, 22f));
        label.setForeground(TEXT_PRIMARY);
        rtl(label);
        return label;
    }

    /** Wrapping body text: a label with HTML clips the start of the first line in RTL. */
    JTextArea paragraph(String text, Color color, float size) {
        JTextArea area = new JTextArea(text);
        area.setEditable(false);
        area.setOpaque(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setFont(font(regular, size));
        area.setForeground(color);
        area.setBorder(null);
        area.setRows(3);
        rtl(area);
        return area;
    }

    JLabel body(String text, Color color, float size) {
        JLabel label = new JLabel(text);
        label.setFont(font(regular, size));
        label.setForeground(color);
        rtl(label);
        return label;
    }

    /** A rounded, filled panel: the app's card. */
    static class Card extends JPanel {
        private final Color fill;
        private final int radius;

        Card(Color fill, int radius) {
            this.fill = fill;
            this.radius = radius;
            setOpaque(false);
            setLayout(new GridBagLayout());
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(fill);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), radius * 2, radius * 2);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    enum Glyph { NONE, DOWNLOAD, FOLDER }

    /** A pill button: the app's primary and secondary actions. */
    static final class Pill extends JButton {
        private final boolean primary;
        private final Glyph glyph;

        Pill(String text, Font font, boolean primary, Glyph glyph) {
            super(text);
            this.primary = primary;
            this.glyph = glyph;
            setFont(font);
            setForeground(primary ? ON_ACCENT : ACCENT);
            setOpaque(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setBorder(BorderFactory.createEmptyBorder(14, 18, 14, 18));
            setComponentOrientation(ComponentOrientation.RIGHT_TO_LEFT);
            setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color fill = primary ? ACCENT : ACCENT_SURFACE;
            if (!isEnabled()) fill = blend(fill, MENU_SURFACE, 0.55f);
            g2.setColor(fill);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), getHeight(), getHeight());
            g2.setColor(primary && isEnabled() ? ON_ACCENT : ACCENT);
            g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            int glyphX = 26;
            int mid = getHeight() / 2;
            if (glyph == Glyph.DOWNLOAD) {
                g2.drawLine(glyphX, mid - 8, glyphX, mid + 5);
                Path2D arrow = new Path2D.Double();
                arrow.moveTo(glyphX - 6, mid - 1);
                arrow.lineTo(glyphX, mid + 6);
                arrow.lineTo(glyphX + 6, mid - 1);
                g2.draw(arrow);
                g2.drawLine(glyphX - 7, mid + 9, glyphX + 7, mid + 9);
            } else if (glyph == Glyph.FOLDER) {
                g2.drawRoundRect(glyphX - 8, mid - 6, 16, 13, 4, 4);
                g2.drawLine(glyphX - 8, mid - 2, glyphX + 8, mid - 2);
            }
            g2.dispose();
            super.paintComponent(g);
        }

        private static Color blend(Color a, Color b, float amount) {
            return new Color(
                    Math.round(a.getRed() + (b.getRed() - a.getRed()) * amount),
                    Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * amount),
                    Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * amount));
        }
    }

    /** The log, in a card that only appears once there is something to say. */
    static final class LogCard extends Card {
        final JTextArea area = new JTextArea(8, 40);

        LogCard(Font font) {
            super(SURFACE, 20);
            area.setEditable(false);
            area.setOpaque(false);
            area.setLineWrap(true);
            area.setWrapStyleWord(true);
            area.setFont(font);
            area.setForeground(TEXT_SECONDARY);
            area.setComponentOrientation(ComponentOrientation.RIGHT_TO_LEFT);
            setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
            JScrollPane scroll = new JScrollPane(area);
            scroll.setOpaque(false);
            scroll.getViewport().setOpaque(false);
            scroll.setBorder(BorderFactory.createEmptyBorder());
            scroll.setPreferredSize(new Dimension(460, 150));
            add(scroll);
            setVisible(false);
        }

        void append(String line) {
            area.append(line + "\n");
            area.setCaretPosition(area.getDocument().getLength());
            setVisible(true);
        }
    }

    /** Lays the screen out the way the app lays out a settings page. */
    JPanel screen(String titleText, String explanation, Card status, JLabel state,
                  Pill primary, Pill secondary, LogCard log) {
        JPanel root = new JPanel(new GridBagLayout());
        root.setBackground(MENU_SURFACE);
        root.setComponentOrientation(ComponentOrientation.RIGHT_TO_LEFT);
        root.setBorder(BorderFactory.createEmptyBorder(24, 22, 22, 22));

        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.anchor = GridBagConstraints.NORTH;
        c.insets = new Insets(0, 0, 0, 0);

        c.gridy = 0;
        root.add(title(titleText), c);
        c.gridy = 1;
        c.insets = new Insets(8, 0, 16, 0);
        root.add(paragraph(explanation, TEXT_SECONDARY, 14f), c);

        c.gridy = 2;
        c.insets = new Insets(0, 0, 16, 0);
        root.add(status, c);

        c.gridy = 3;
        c.insets = new Insets(0, 0, 8, 0);
        root.add(primary, c);

        c.gridy = 4;
        c.insets = new Insets(0, 0, 16, 0);
        root.add(secondary, c);

        c.gridy = 5;
        c.weighty = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(0, 0, 0, 0);
        root.add(log, c);

        // Keeps the content at the top instead of letting the layout centre it.
        c.gridy = 6;
        c.weighty = 1;
        c.fill = GridBagConstraints.BOTH;
        root.add(javax.swing.Box.createVerticalGlue(), c);
        return root;
    }

    /** The status card: a heading and the state, exactly as the app shows it. */
    Card statusCard(String heading, JLabel state) {
        Card card = new Card(ACCENT_SURFACE, 20);
        card.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
        JPanel lines = new JPanel();
        lines.setOpaque(false);
        lines.setLayout(new javax.swing.BoxLayout(lines, javax.swing.BoxLayout.Y_AXIS));
        JLabel head = body(heading, TEXT_PRIMARY, 16f);
        head.setFont(font(bold, 16f));
        lines.add(head);
        lines.add(javax.swing.Box.createVerticalStrut(6));
        lines.add(state);
        card.add(lines);
        return card;
    }
}
