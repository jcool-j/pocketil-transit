package io.github.jcool_j.pocketil.transit.desktop;

import io.github.jcool_j.pocketil.transit.build.JdbcDb;
import io.github.jcool_j.pocketil.transit.build.TransferBinder;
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
    private static final String PACK_ZIP = "pocketil-transit-pack.zip";

    static final String FEED = "https://gtfs.mot.gov.il/gtfsfiles/israel-public-transportation.zip";
    static final String FOOT = "https://github.com/jcool-j/pocketil-transit/releases/download/foot-latest/foot.zip";

    private final DesktopUi ui = new DesktopUi();
    private final JLabel state = ui.body("מוכן", DesktopUi.TEXT_PRIMARY, 15f);
    private final DesktopUi.LogCard log = new DesktopUi.LogCard(ui.font(ui.regular, 13f));
    private final DesktopUi.Pill download = new DesktopUi.Pill("הורדה ובנייה",
            ui.font(ui.bold, 17f), true, DesktopUi.Glyph.DOWNLOAD);
    private final DesktopUi.Pill open = new DesktopUi.Pill("פתיחת החבילה",
            ui.font(ui.bold, 17f), false, DesktopUi.Glyph.FOLDER);
    private File work;
    private volatile boolean busy;

    public static void main(String[] args) throws Exception {
        if (args.length >= 2 && "--cli".equals(args[0])) {
            File out = new File(args[1]);
            File feed = null;
            File foot = null;
            for (int i = 2; i + 1 < args.length; i += 2) {
                if ("--feed".equals(args[i])) feed = new File(args[i + 1]);
                else if ("--foot".equals(args[i])) foot = new File(args[i + 1]);
            }
            System.out.println(run(out, s -> System.out.println("[status] " + s), feed, foot));
            return;
        }
        if (args.length >= 2 && "--screenshot".equals(args[0])) {
            new TransitPackDesktop().screenshot(new File(args[1]));
            return;
        }
        UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        SwingUtilities.invokeLater(() -> new TransitPackDesktop().show());
    }

    private void show() {
        JFrame frame = new JFrame("PocketIL · בונה חבילת הניווט בתחבורה ציבורית");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setContentPane(screen());
        frame.setSize(560, 760);
        frame.setMinimumSize(new Dimension(480, 620));
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
    }

    /** The whole screen, built the same way the window and the screenshot use it. */
    private JPanel screen() {
        download.addActionListener(e -> runAsync(() -> {
            work = Files.createTempDirectory("pocketil-transit").toFile();
            say(run(new File(work, "pack"), line -> {
                say(line);
                state.setText(line);
            }));
            open.setEnabled(true);
        }));
        open.addActionListener(e -> {
            try {
                File pack = new File(work, PACK_ZIP);
                if (!pack.isFile()) throw new IllegalStateException("החבילה עוד לא נבנתה");
                if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(pack.getParentFile());
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(null, ex.getMessage(), "שגיאה", JOptionPane.ERROR_MESSAGE);
            }
        });
        open.setEnabled(false);
        DesktopUi.Card status = ui.statusCard("מצב החבילה", state);
        return ui.screen("בונה חבילת תחבורה ציבורית",
                "הכלי מוריד את נתוני משרד התחבורה, בונה מהם את חבילת הניווט בתחבורה ציבורית "
                        + "ושומר תיקייה. את התיקייה מייבאים ב-PocketIL: הגדרות · ניווט ותחבורה ציבורית · ייבוא.",
                status, state, download, open, log);
    }

    /** Paints the same screen to a PNG, so the design can be checked without a display. */
    private void screenshot(File file) throws IOException {
        JPanel panel = screen();
        int width = 520;
        int height = 820;
        panel.setSize(width, height);
        layoutTree(panel);
        java.awt.image.BufferedImage image =
                new java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = image.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING,
                java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        panel.printAll(g);
        g.dispose();
        File parent = file.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException("cannot create " + parent);
        }
        javax.imageio.ImageIO.write(image, "png", file);
    }

    private static void layoutTree(java.awt.Container container) {
        container.doLayout();
        for (java.awt.Component child : container.getComponents()) {
            if (child instanceof java.awt.Container) layoutTree((java.awt.Container) child);
        }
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
        if (!on) open.setEnabled(false);
    }

    private void say(String line) {
        SwingUtilities.invokeLater(() -> log.append(line));
    }

    private interface Throwing {
        void run() throws Exception;
    }

    /** Downloads the feed and builds a sealed pack in {@code packDir}. */
    static String run(File packDir, TransitPackBuilder.Progress status) throws Exception {
        return run(packDir, status, null, null);
    }

    /** The same, with the feed and the walking graph already on disk: a slow line
     * or an unreachable ministry host must not stop a build the user has the files
     * for, and CI has to be able to build from a file it fetched itself. */
    static String run(File packDir, TransitPackBuilder.Progress status, File localFeed, File localFoot)
            throws Exception {
        File tmp = Files.createTempDirectory("pocketil-transit").toFile();
        File zip = localFeed != null ? localFeed : new File(tmp, "israel-public-transportation.zip");
        if (localFeed == null) {
            status.status("מוריד את נתוני משרד התחבורה");
            fetch(FEED, zip, p -> { });
        }
        File footZip = localFoot != null ? localFoot : new File(tmp, "foot.zip");
        if (localFoot == null) {
            status.status("מוריד את גרף ההליכה");
            fetch(FOOT, footZip, p -> { });
        }
        if (!packDir.isDirectory() && !packDir.mkdirs()) throw new IOException("cannot create " + packDir);
        File footTarget = new File(packDir, "foot");
        if (footTarget.exists()) deleteTree(footTarget);
        // Only the graph files the pack carries, unpacked straight into the pack.
        unzip(footZip, footTarget, GRAPH);
        if (!new File(footTarget, "nodes").isFile()) throw new IOException("foot graph missing from the download");
        File timetable = new File(packDir, "timetable.sqlite");
        if (timetable.exists() && !timetable.delete()) throw new IOException("cannot replace " + timetable);

        status.status("בונה את לוח הזמנים, המחירים והגיאומטריה");
        Class.forName("org.sqlite.JDBC");
        TransitPackBuilder.Pack pack;
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + timetable.getAbsolutePath())) {
            c.setAutoCommit(false);
            JdbcDb adapter = new JdbcDb(c);
            pack = TransitPackBuilder.build(zip, adapter, packDir, status);
            // The ministry feed has no transfers.txt: link the stops that are a short
            // walk apart, or no journey can change line.
            TransferBinder.bind(adapter, status);
        }
        status.status("חותם את החבילה");
        String sha = TransitPackBuilder.seal(packDir, pack.firstDay, pack.lastDay, pack.stops);
        // PocketIL imports one file, not a folder: the pack goes out as a zip whose
        // entries sit at the root, which is what the app's import reads.
        status.status("אורז לקובץ אחד לייבוא");
        File zipOut = new File(packDir.getParentFile(), PACK_ZIP);
        if (zipOut.exists() && !zipOut.delete()) throw new IOException("cannot replace " + zipOut);
        zipFolder(packDir, zipOut);
        return "החבילה מוכנה: " + zipOut + "\n"
                + "תקופת תוקף: " + pack.firstDay + " עד " + pack.lastDay + "\n"
                + "נסיעות: " + pack.trips + ", תחנות: " + pack.stops + ", קווים: " + pack.routes + "\n"
                + "generation.manifest SHA-256: " + sha + "\n"
                + "מעבירים את הקובץ לטלפון ומייבאים אותו ב-PocketIL: הגדרות · ניווט ותחבורה ציבורית · ייבוא.";
    }

    /** The pack as the single file PocketIL imports, entries at the root. */
    static void zipFolder(File dir, File zip) throws IOException {
        try (java.util.zip.ZipOutputStream out =
                     new java.util.zip.ZipOutputStream(new java.io.FileOutputStream(zip))) {
            File[] children = dir.listFiles();
            if (children == null) throw new IOException("cannot list " + dir);
            java.util.Arrays.sort(children, java.util.Comparator.comparing(File::getName));
            for (File child : children) {
                if (child.isDirectory()) {
                    File[] nested = child.listFiles();
                    if (nested == null) throw new IOException("cannot list " + child);
                    java.util.Arrays.sort(nested, java.util.Comparator.comparing(File::getName));
                    for (File file : nested) {
                        put(out, child.getName() + "/" + file.getName(), file);
                    }
                } else {
                    put(out, child.getName(), child);
                }
            }
        }
    }

    private static void put(java.util.zip.ZipOutputStream out, String name, File file) throws IOException {
        out.putNextEntry(new java.util.zip.ZipEntry(name));
        try (java.io.InputStream in = new java.io.FileInputStream(file)) {
            byte[] buffer = new byte[1 << 16];
            int count;
            while ((count = in.read(buffer)) > 0) out.write(buffer, 0, count);
        }
        out.closeEntry();
    }

    /** Downloads to a temporary name and only then takes the target's place, so an
     * interrupted download cannot leave a file that looks complete. */
    static void fetch(String url, File target, Consumer<Integer> percent) throws IOException {
        File part = new File(target.getPath() + ".part");
        HttpURLConnection c = (HttpURLConnection) URI.create(url).toURL().openConnection();
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", "pocketil-transit-tool");
        c.setConnectTimeout(30_000);
        c.setReadTimeout(60_000);
        try {
            int code = c.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code + " for " + url);
            long total = c.getContentLengthLong();
            long done = 0;
            try (InputStream in = c.getInputStream();
                 FileOutputStream out = new FileOutputStream(part)) {
                byte[] buffer = new byte[256 * 1024];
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
            if (total > 0 && done != total) {
                throw new IOException("the download stopped after " + done + " of " + total + " bytes");
            }
            if (target.exists() && !target.delete()) throw new IOException("cannot replace " + target);
            if (!part.renameTo(target)) throw new IOException("cannot finish " + target);
        } finally {
            if (part.exists()) part.delete();
        }
    }

    /** Unpacks the wanted entries of a zip, by their plain name, into {@code dir}. */
    static void unzip(File zip, File dir, java.util.Set<String> wanted) throws IOException {
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("cannot create " + dir);
        try (ZipInputStream in = new ZipInputStream(new java.io.FileInputStream(zip))) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                String name = entry.getName();
                int slash = name.lastIndexOf('/');
                if (slash >= 0) name = name.substring(slash + 1);
                if (entry.isDirectory() || !wanted.contains(name)) continue;
                Files.copy(in, new File(dir, name).toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    /** The pack carries only the graph files the reader expects; the release zip
     * also ships a human-readable properties.txt that must not be unpacked. */
    private static final java.util.Set<String> GRAPH = java.util.Set.of(
            "nodes", "edges", "properties", "location_index", "geometry",
            "edgekv_keys", "edgekv_vals", "nodes_ch_foot", "shortcuts_foot", "turn_costs");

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
