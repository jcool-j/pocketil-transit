package io.github.jcool_j.pocketil.transit.desktop;

import io.github.jcool_j.pocketil.transit.build.JdbcDb;
import io.github.jcool_j.pocketil.transit.build.TransferBinder;
import io.github.jcool_j.pocketil.transit.build.TransitPackBuilder;

import java.awt.ComponentOrientation;
import java.awt.Desktop;
import java.awt.Dimension;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/**
 * Standalone desktop tool: downloads the Ministry of Transport feed and the
 * pedestrian graph, builds the PocketIL offline transit pack, and leaves the
 * single ZIP ready to copy to the phone and import in PocketIL.
 *
 * <p>Run without arguments for the window, or with {@code --cli <folder>} for a
 * headless build into that folder.
 */
public final class TransitPackDesktop {
    private static final String UPDATE = "pocketil-transit-schedule.zip";
    private String lastOutput = TransitPackDesktop.PACK_ZIP;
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
        if (args.length > 0 && "--cli".equals(args[0])) {
            if (args.length < 2 || args.length % 2 != 0)
                throw new IllegalArgumentException("--cli <folder> [--feed <zip>] [--foot <zip> | --base <full-pack.zip>]");
            File out = new File(args[1]);
            File feed = null;
            File foot = null;
            File base = null;
            for (int i = 2; i + 1 < args.length; i += 2) {
                if ("--feed".equals(args[i]) && feed == null) feed = new File(args[i + 1]);
                else if ("--foot".equals(args[i]) && foot == null && base == null) foot = new File(args[i + 1]);
                else if ("--base".equals(args[i]) && foot == null && base == null) base = new File(args[i + 1]);
                else throw new IllegalArgumentException("Unknown or repeated CLI option");
            }
            System.out.println(run(out, s -> System.out.println("[status] " + s), feed, foot, base));
            return;
        }
        if (args.length == 2 && "--screenshot".equals(args[0])) {
            new TransitPackDesktop().screenshot(new File(args[1]));
            return;
        }
        if (args.length != 0) throw new IllegalArgumentException("--cli <folder> [--feed <zip>] [--foot <zip> | --base <full-pack.zip>]");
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
        download.addActionListener(e -> {
            JFileChooser chooser = new JFileChooser();
            chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            chooser.setDialogTitle("בחירת תיקייה לשמירת החבילה");
            chooser.applyComponentOrientation(ComponentOrientation.RIGHT_TO_LEFT);
            if (chooser.showDialog(null, "שמירה כאן") != JFileChooser.APPROVE_OPTION) return;
            File folder = chooser.getSelectedFile();
            File full = new File(folder, PACK_ZIP);
            int option = full.isFile() ? JOptionPane.showOptionDialog(null,
                    "יש בתיקייה חבילה מלאה. איזה קובץ להכין?", "עדכון נתוני תחבורה",
                    JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null,
                    new String[]{"לוחות זמנים בלבד", "חבילה מלאה", "ביטול"}, null) : 1;
            if (option != 0 && option != 1) return;
            String output = option == 0 ? UPDATE : PACK_ZIP;
            if (new File(folder, output).exists() && JOptionPane.showConfirmDialog(null,
                    "להחליף את החבילה הקיימת לאחר הצלחת הבנייה?", "שמירה",
                    JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
            runAsync(() -> {
                say(run(folder, line -> SwingUtilities.invokeLater(() -> {
                    log.append(line);
                    state.setText(line);
                }), null, null, option == 0 ? full : null));
                SwingUtilities.invokeLater(() -> {
                    work = folder;
                    lastOutput = output;
                    state.setText("החבילה מוכנה לייבוא ב־PocketIL");
                });
            });
        });
        open.addActionListener(e -> {
            try {
                File pack = new File(work, lastOutput);
                if (!pack.isFile()) throw new IllegalStateException("החבילה עוד לא נבנתה");
                if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN))
                    Desktop.getDesktop().open(pack.getParentFile());
                else JOptionPane.showMessageDialog(null, pack.getAbsolutePath());
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(null, ex.getMessage(), "שגיאה", JOptionPane.ERROR_MESSAGE);
            }
        });
        open.setEnabled(false);
        DesktopUi.Card status = ui.statusCard("מצב החבילה", state);
        return ui.screen("בונה חבילת תחבורה ציבורית",
                "הכלי מוריד את נתוני משרד התחבורה, בונה מהם את חבילת הניווט בתחבורה ציבורית "
                        + "ושומר קובץ ZIP. את הקובץ מייבאים ב-PocketIL: הגדרות · ניווט ותחבורה ציבורית · ייבוא.",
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
                SwingUtilities.invokeLater(() -> state.setText("נכשל בשלב " + state.getText()));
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
        open.setEnabled(on && work != null && new File(work, lastOutput).isFile());
    }

    private void say(String line) {
        SwingUtilities.invokeLater(() -> log.append(line));
    }

    private interface Throwing {
        void run() throws Exception;
    }

    /** Build in isolation. Never delete a user's existing files in the chosen directory. */
    static String run(File destination, TransitPackBuilder.Progress status, File localFeed, File localFoot)
            throws Exception {
        return run(destination, status, localFeed, localFoot, null);
    }

    static String run(File destination, TransitPackBuilder.Progress status, File localFeed, File localFoot,
                      File base) throws Exception {
        Files.createDirectories(destination.toPath());
        File output = new File(destination, base == null ? PACK_ZIP : UPDATE);
        if (base != null && (!base.isFile() || output.getCanonicalFile().equals(base.getCanonicalFile())))
            throw new IOException("נדרש קובץ חבילה מלאה נפרד");
        if (output.getCanonicalFile().equals(localFeed == null ? null : localFeed.getCanonicalFile())
                || output.getCanonicalFile().equals(localFoot == null ? null : localFoot.getCanonicalFile()))
            throw new IOException("Output would replace an input file");
        File tmp = Files.createTempDirectory("pocketil-transit").toFile();
        try {
            return build(tmp, output, status, localFeed, localFoot, base);
        } finally {
            deleteTree(tmp);
        }
    }

    private static String build(File tmp, File zipOut, TransitPackBuilder.Progress status,
                                File localFeed, File localFoot, File base) throws Exception {
        File packDir = new File(tmp, "pack");
        File zip = localFeed != null ? localFeed : new File(tmp, "israel-public-transportation.zip");
        if (localFeed == null) {
            status.status("מוריד את נתוני משרד התחבורה");
            fetch(FEED, zip, p -> status.status("הורדת נתוני משרד התחבורה " + p + "%"));
        }
        File footZip = localFoot != null ? localFoot : new File(tmp, "foot.zip");
        if (base == null && localFoot == null) {
            status.status("מוריד את גרף ההליכה");
            fetch(FOOT, footZip, p -> status.status("הורדת גרף ההליכה " + p + "%"));
        }
        if (!packDir.isDirectory() && !packDir.mkdirs()) throw new IOException("cannot create " + packDir);
        if (base == null) {
            File footTarget = new File(packDir, "foot");
            status.status("פותח את גרף ההליכה");
            // Only the graph files the pack carries, unpacked straight into the pack.
            unzip(footZip, footTarget, GRAPH);
            if (!new File(footTarget, "nodes").isFile()) throw new IOException("foot graph missing from the download");
        } else status.status("עדכון לוחות זמנים בלבד, עם גרף ההליכה מהחבילה המלאה");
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
        status.status("בודק ואורז לקובץ אחד לייבוא");
        String sha = TransitPackBuilder.sealAndZip(packDir, zipOut, pack.firstDay, pack.lastDay, pack.stops, 6, base);
        return "החבילה מוכנה: " + zipOut + "\n"
                + "תקופת תוקף: " + pack.firstDay + " עד " + pack.lastDay + "\n"
                + "נסיעות: " + pack.trips + ", תחנות: " + pack.stops + ", קווים: " + pack.routes + "\n"
                + "generation.manifest SHA-256: " + sha + "\n"
                + "מעבירים את הקובץ לטלפון ומייבאים אותו ב-PocketIL: הגדרות · ניווט ותחבורה ציבורית · ייבוא.";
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
            c.disconnect();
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

    static void deleteTree(File file) {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteTree(child);
        file.delete();
    }

    private TransitPackDesktop() { }
}
