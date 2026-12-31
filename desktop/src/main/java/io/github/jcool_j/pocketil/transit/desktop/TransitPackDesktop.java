package io.github.jcool_j.pocketil.transit.desktop;

import io.github.jcool_j.pocketil.transit.build.JdbcDb;
import io.github.jcool_j.pocketil.transit.build.TransitPackBuilder;

import java.awt.BorderLayout;
import java.awt.ComponentOrientation;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.Font;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/**
 * Standalone desktop tool: downloads the Ministry of Transport feed and the
 * pedestrian graph, builds the PocketIL offline transit pack, and leaves the
 * pack folder ready to copy to the phone and import in PocketIL.
 *
 * <p>Run without arguments for the window, or with {@code --cli <folder>} for a
 * headless build into that folder.
 */
public final class TransitPackDesktop {

    static final String FEED = "https://gtfs.mot.gov.il/gtfsfiles/israel-public-transportation.zip";
    static final String FOOT = "https://github.com/jcool-j/pocketil-transit/releases/download/foot-latest/foot.zip";

    private final JTextArea log = new JTextArea(18, 64);
    private final JLabel state = new JLabel("מוכן");
    private final JButton download = new JButton("1. הורדת נתוני משרד התחבורה");
    private final JButton build = new JButton("2. בניית חבילת הניווט");
    private final JButton open = new JButton("3. פתיחת התיקייה לייבוא");
    private File work;
    private volatile boolean busy;

    public static void main(String[] args) throws Exception {
        if (args.length >= 2 && "--cli".equals(args[0])) {
            File out = new File(args[1]);
            System.out.println(run(out, s -> System.out.println("[status] " + s)));
            return;
        }
        UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        SwingUtilities.invokeLater(() -> new TransitPackDesktop().show());
    }

    private void show() {
        JFrame frame = new JFrame("PocketIL · בונה חבילת הניווט בתחבורה ציבורית");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.applyComponentOrientation(ComponentOrientation.RIGHT_TO_LEFT);

        JPanel buttons = new JPanel();
        buttons.setLayout(new BoxLayout(buttons, BoxLayout.Y_AXIS));
        buttons.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        for (JButton b : new JButton[]{download, build, open}) {
            b.setAlignmentX(JButton.CENTER_ALIGNMENT);
            b.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
            b.setFont(b.getFont().deriveFont(Font.PLAIN, 15f));
            buttons.add(b);
            buttons.add(javax.swing.Box.createVerticalStrut(8));
        }

        log.setEditable(false);
        log.setComponentOrientation(ComponentOrientation.RIGHT_TO_LEFT);
        log.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));

        JPanel top = new JPanel(new BorderLayout());
        top.add(buttons, BorderLayout.NORTH);
        top.add(state, BorderLayout.SOUTH);
        state.setBorder(BorderFactory.createEmptyBorder(4, 12, 10, 12));

        frame.add(top, BorderLayout.NORTH);
        frame.add(new JScrollPane(log), BorderLayout.CENTER);

        download.addActionListener(e -> runAsync(() -> {
            work = Files.createTempDirectory("pocketil-transit").toFile();
            File zip = new File(work, "israel-public-transportation.zip");
            say("מוריד את נתוני משרד התחבורה (כ-150MB)...");
            fetch(FEED, zip, p -> state.setText("הורדה: " + p + "%"));
            say("נשמר: " + zip + " (" + zip.length() + " בייט)");
            File footZip = new File(work, "foot.zip");
            say("מוריד את גרף ההליכה...");
            fetch(FOOT, footZip, p -> state.setText("גרף הליכה: " + p + "%"));
            File unpacked = new File(work, "foot-unpacked");
            unzip(footZip, unpacked);
            File foot = new File(unpacked, "foot");
            if (!foot.isDirectory()) foot = unpacked;
            File target = new File(work, "foot");
            if (!target.exists()) foot.renameTo(target);
            say("גרף ההליכה מוכן: " + new File(work, "foot"));
            state.setText("ההורדה הושלמה");
        }));

        build.addActionListener(e -> runAsync(() -> {
            if (work == null) work = Files.createTempDirectory("pocketil-transit").toFile();
            File zip = new File(work, "israel-public-transportation.zip");
            if (!zip.isFile()) throw new IllegalStateException("צריך קודם להוריד את הנתונים");
            File pack = new File(work, "pack");
            say(run(pack, this::say));
            state.setText("החבילה מוכנה");
            if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(pack);
        }));

        open.addActionListener(e -> {
            try {
                File pack = new File(work, "pack");
                if (!pack.isDirectory()) throw new IllegalStateException("החבילה עוד לא נבנתה");
                if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(pack);
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(frame, ex.getMessage(), "שגיאה", JOptionPane.ERROR_MESSAGE);
            }
        });

        frame.pack();
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
    }

    private void runAsync(Throwing task) {
        if (busy) return;
        busy = true;
        setEnabled(false);
        new Thread(() -> {
            try {
                task.run();
            } catch (Throwable t) {
                say("שגיאה: " + t);
                state.setText("נכשל");
                SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(null,
                        String.valueOf(t.getMessage()), "שגיאה", JOptionPane.ERROR_MESSAGE));
            } finally {
                busy = false;
                SwingUtilities.invokeLater(() -> setEnabled(true));
            }
        }, "pocketil-transit-tool").start();
    }

    private void setEnabled(boolean on) {
        download.setEnabled(on);
        build.setEnabled(on);
        open.setEnabled(on);
    }

    private void say(String line) {
        SwingUtilities.invokeLater(() -> {
            log.append(line + "\n");
            log.setCaretPosition(log.getDocument().getLength());
        });
    }

    private interface Throwing {
        void run() throws Exception;
    }

    /** Downloads the feed and builds a sealed pack in {@code packDir}. */
    static String run(File packDir, TransitPackBuilder.Progress status) throws Exception {
        File tmp = Files.createTempDirectory("pocketil-transit").toFile();
        File zip = new File(tmp, "israel-public-transportation.zip");
        status.status("מוריד את נתוני משרד התחבורה");
        fetch(FEED, zip, p -> { });
        File footZip = new File(tmp, "foot.zip");
        status.status("מוריד את גרף ההליכה");
        fetch(FOOT, footZip, p -> { });
        File unpacked = new File(tmp, "unpacked");
        unzip(footZip, unpacked);
        File foot = new File(unpacked, "foot");
        if (!foot.isDirectory()) foot = unpacked;
        if (!new File(foot, "nodes").isFile()) throw new IOException("foot graph missing from the download");

        if (!packDir.isDirectory() && !packDir.mkdirs()) throw new IOException("cannot create " + packDir);
        File footTarget = new File(packDir, "foot");
        if (footTarget.exists()) deleteTree(footTarget);
        copyGraph(foot, footTarget);
        File timetable = new File(packDir, "timetable.sqlite");
        if (timetable.exists() && !timetable.delete()) throw new IOException("cannot replace " + timetable);

        status.status("בונה את לוח הזמנים, המחירים והגיאומטריה");
        Class.forName("org.sqlite.JDBC");
        TransitPackBuilder.Pack pack;
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + timetable.getAbsolutePath())) {
            c.setAutoCommit(false);
            pack = TransitPackBuilder.build(zip, new JdbcDb(c), packDir, status);
        }
        status.status("חותם את החבילה");
        String sha = TransitPackBuilder.seal(packDir, pack.firstDay, pack.lastDay, pack.stops);
        return "החבילה מוכנה ב-" + packDir + "\n"
                + "תקופת תוקף: " + pack.firstDay + " עד " + pack.lastDay + "\n"
                + "נסיעות: " + pack.trips + ", תחנות: " + pack.stops + ", קווים: " + pack.routes + "\n"
                + "generation.manifest SHA-256: " + sha + "\n"
                + "כעת אפשר להעביר את התיקייה לטלפון ולייבא אותה ב-PocketIL: הגדרות ← ניווט ותחבורה ציבורית ← ייבוא.";
    }

    static void fetch(String url, File target, Consumer<Integer> percent) throws IOException {
        HttpURLConnection c = (HttpURLConnection) URI.create(url).toURL().openConnection();
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", "pocketil-transit-tool");
        c.setConnectTimeout(30_000);
        c.setReadTimeout(60_000);
        int code = c.getResponseCode();
        if (code != 200) throw new IOException("HTTP " + code + " for " + url);
        long total = c.getContentLengthLong();
        try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(target)) {
            byte[] buffer = new byte[256 * 1024];
            long done = 0;
            int last = -1;
            int n;
            while ((n = in.read(buffer)) > 0) {
                out.write(buffer, 0, n);
                done += n;
                if (total > 0) {
                    int p = (int) (done * 100 / total);
                    if (p != last) { last = p; percent.accept(p); }
                }
            }
        }
    }

    static void unzip(File zip, File dir) throws IOException {
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("cannot create " + dir);
        try (ZipInputStream in = new ZipInputStream(new java.io.FileInputStream(zip))) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                File out = new File(dir, entry.getName());
                if (entry.isDirectory()) {
                    if (!out.isDirectory() && !out.mkdirs()) throw new IOException("cannot create " + out);
                    continue;
                }
                File parent = out.getParentFile();
                if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                    throw new IOException("cannot create " + parent);
                }
                Files.copy(in, out.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    /** The pack carries only the graph files the reader expects; the release zip
     * also ships a human-readable properties.txt that must not be copied. */
    private static final java.util.Set<String> GRAPH = java.util.Set.of(
            "nodes", "edges", "properties", "location_index", "geometry",
            "edgekv_keys", "edgekv_vals", "nodes_ch_foot", "shortcuts_foot", "turn_costs");

    static void copyGraph(File from, File to) throws IOException {
        if (!to.isDirectory() && !to.mkdirs()) throw new IOException("cannot create " + to);
        File[] children = from.listFiles();
        if (children == null) throw new IOException("cannot list " + from);
        for (File child : children) {
            if (!child.isFile() || !GRAPH.contains(child.getName())) continue;
            Files.copy(child.toPath(), new File(to, child.getName()).toPath(),
                    StandardCopyOption.REPLACE_EXISTING);
        }
    }

    static void copyTree(File from, File to) throws IOException {
        if (!to.isDirectory() && !to.mkdirs()) throw new IOException("cannot create " + to);
        File[] children = from.listFiles();
        if (children == null) throw new IOException("cannot list " + from);
        for (File child : children) {
            Path target = new File(to, child.getName()).toPath();
            if (child.isDirectory()) copyTree(child, target.toFile());
            else Files.copy(child.toPath(), target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    static void deleteTree(File file) {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteTree(child);
        file.delete();
    }

    private TransitPackDesktop() { }
}
