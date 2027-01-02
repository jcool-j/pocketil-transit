package io.github.jcool_j.pocketil.transittool;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashSet;
import java.util.zip.ZipFile;
import android.provider.MediaStore;

import io.github.jcool_j.pocketil.transit.build.AndroidDb;
import io.github.jcool_j.pocketil.transit.build.TransferBinder;
import io.github.jcool_j.pocketil.transit.build.TransitPackBuilder;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Downloads the ministry feed and the walking graph, builds the pack on the
 * device and turns it into a zip that PocketIL imports. */
final class PackWork {

    static final String FEED = "https://gtfs.mot.gov.il/gtfsfiles/israel-public-transportation.zip";
    static final String FOOT = "https://github.com/jcool-j/pocketil-transit/releases/download/foot-latest/foot.zip";

    private static final Set<String> GRAPH = new HashSet<>(Arrays.asList("nodes", "edges", "properties", "location_index",
            "geometry", "edgekv_keys", "edgekv_vals", "nodes_ch_foot", "shortcuts_foot", "turn_costs"));

    interface Status {
        void update(String text);
    }

    static final String UPDATE = "pocketil-transit-schedule.zip";
    private static final String EXPORT = "pocketil-transit-pack.zip";

    static File previousExport(Context context) {
        File full = fullExport(context);
        File base = context.getExternalFilesDir(null);
        if (base == null) return null;
        File update = new File(base, "build/" + UPDATE);
        return full != null && update.isFile() && update.lastModified() > full.lastModified() ? update : full;
    }

    static File fullExport(Context context) {
        File base = context.getExternalFilesDir(null);
        if (base == null) return null;
        File file = new File(base, "build/" + EXPORT);
        try (ZipFile zip = new ZipFile(file)) {
            return zip.getEntry("generation.manifest") != null ? file : null;
        } catch (IOException invalid) {
            return null;
        }
    }

    // Interrupted writes and stale records must not permanently trap Retry.
    static String[] resumeRecord(File info, File pack) throws IOException {
        if (!info.isFile() || info.length() > 2048) return null;
        String[] parts = new String(Files.readAllBytes(info.toPath()),
                java.nio.charset.StandardCharsets.US_ASCII).split(" ");
        if (parts.length != 4 || !parts[2].matches("[1-9][0-9]{0,6}")) return null;
        try {
            long days = java.time.LocalDate.parse(parts[1]).toEpochDay()
                    - java.time.LocalDate.parse(parts[0]).toEpochDay();
            if (days < 0 || days > 99 || !parts[3].equals(componentSizes(pack))) return null;
        } catch (java.time.DateTimeException | IOException invalid) {
            return null;
        }
        return parts;
    }

    private static String componentSizes(File pack) throws IOException {
        StringBuilder sizes = new StringBuilder();
        for (String name : new File(pack, "foot").isDirectory() ? TransitPackBuilder.packPaths(pack) :
                Arrays.asList("fares.pifr", "geometry.bin", "timetable.sqlite")) {
            File f = new File(pack, name);
            if (!f.isFile() || f.length() == 0) throw new IOException("Incomplete pack");
            sizes.append(name).append('=').append(f.length()).append(',');
        }
        return sizes.toString();
    }

    static synchronized File build(Context context, Status status) throws Exception {
        return build(context, status, false);
    }

    static synchronized File build(Context context, Status status, boolean scheduleOnly) throws Exception {
        File previous = scheduleOnly ? fullExport(context) : null;
        if (scheduleOnly && previous == null) throw new IOException("נדרשת חבילה מלאה");
        File base = context.getExternalFilesDir(null);
        if (base == null) throw new IOException("האחסון אינו זמין");
        File work = new File(base, "build");
        if (!work.isDirectory() && !work.mkdirs()) throw new IOException("cannot create " + work);
        File pack = new File(work, "pack");
        File footZip = new File(work, "foot.zip");
        File feed = new File(work, "feed.zip");
        File info = new File(work, "build.txt");
        File[] interrupted = work.listFiles((dir, name) -> name.startsWith("transit-") && name.endsWith(".part"));
        if (interrupted != null) for (File part : interrupted) part.delete();
        // An earlier version unpacked the graph next to the pack and left it there.
        deleteTree(new File(work, "graph"));

        // A feed and a graph handed to the app from outside (the CI harness seeds
        // them through the app's own private directory, which is the only place
        // another user cannot write into) are copied into the work directory, so the
        // two downloads are skipped. A real user has nothing here and downloads.
        File seed = new File(context.getFilesDir(), "seed");
        for (String name : new String[]{"foot.zip", "feed.zip"}) {
            File target = new File(work, name);
            File source = new File(seed, name);
            if (!target.isFile() && source.isFile()) copy(source, target);
        }

        String[] parts = resumeRecord(info, pack);
        if (parts == null || scheduleOnly == new File(pack, "foot").isDirectory()) {
            if (pack.exists() || info.exists()) status.update("הבנייה הקודמת נקטעה. מתחילים מחדש");
            deleteTree(pack);
            info.delete();
            try {
                buildPack(pack, footZip, feed, info, status, scheduleOnly);
                parts = resumeRecord(info, pack);
                if (parts == null) throw new IOException("רישום הבנייה אינו תקין");
            } catch (Throwable failure) {
                deleteTree(pack);
                info.delete();
                throw failure;
            }
        } else {
            status.update("ממשיך באריזת החבילה מהבנייה הקודמת");
        }
        feed.delete();
        File zip = new File(work, scheduleOnly ? UPDATE : EXPORT);
        status.update("בודק ואורז את החבילה לקובץ אחד");
        TransitPackBuilder.sealAndZip(pack, zip, parts[0], parts[1], Long.parseLong(parts[2]), 1, previous);
        info.delete();
        deleteTree(pack);
        return zip;
    }

    private static void buildPack(File pack, File footZip, File feed, File info, Status status, boolean scheduleOnly)
            throws Exception {
        if (scheduleOnly) {
            status.update("מעדכן לוחות זמנים בלבד ללא הורדת גרף");
            if (!pack.isDirectory() && !pack.mkdirs()) throw new IOException("Cannot create build folder");
        } else {
            File footDir = new File(pack, "foot");
            if (!footDir.isDirectory() && !footDir.mkdirs()) throw new IOException("cannot create " + footDir);
            if (!new File(footDir, "nodes").isFile()) {
                if (!footZip.isFile()) {
                    download(FOOT, footZip, status, "מוריד את גרף ההליכה");
                }
                // Unpacked straight into the pack. Unpacking into a second folder and then
                // copying the graph across wrote and read 126MB twice on the phone.
                status.update("פותח את גרף ההליכה");
                try {
                    unzip(footZip, pack, GRAPH);
                    for (String name : GRAPH)
                        if (!"turn_costs".equals(name) && !new File(footDir, name).isFile())
                            throw new IOException("גרף ההליכה אינו שלם");
                } catch (IOException invalid) {
                    footZip.delete();
                    throw invalid;
                }
            }

        }
        if (!feed.isFile()) {
            download(FEED, feed, status, "מוריד את נתוני משרד התחבורה");
        }
        status.update("בונה את לוח הזמנים, המחירים והגיאומטריה");
        File timetable = new File(pack, "timetable.sqlite");
        if (timetable.exists() && !timetable.delete()) throw new IOException("cannot replace the timetable");
        SQLiteDatabase db = SQLiteDatabase.openOrCreateDatabase(timetable, null);
        TransitPackBuilder.Pack result;
        try {
            AndroidDb adapter = new AndroidDb(db);
            db.beginTransaction();
            try {
                try {
                    result = TransitPackBuilder.build(feed, adapter, pack, status::update);
                } catch (IOException invalid) {
                    feed.delete();
                    throw invalid;
                }
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
            // The ministry feed has no transfers.txt: link the stops that are a
            // short walk apart, or no journey can change line.
            TransferBinder.bind(adapter, status::update);
        } finally {
            db.close();
        }
        // The feed has been read; it does not stay on the phone for a retry.
        feed.delete();
        for (String sidecar : new String[]{"-journal", "-wal", "-shm"})
            new File(pack, "timetable.sqlite" + sidecar).delete();
        Files.write(info.toPath(),
                (result.firstDay + " " + result.lastDay + " " + result.stops + " " + componentSizes(pack))
                        .getBytes(java.nio.charset.StandardCharsets.US_ASCII));
    }

    /** Copies the finished zip into the phone's Downloads folder. */
    static String saveToDownloads(Context context, File zip) throws IOException {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentResolver resolver = context.getContentResolver();
            ContentValues values = new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME, zip.getName());
            values.put(MediaStore.Downloads.MIME_TYPE, "application/zip");
            values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
            values.put(MediaStore.Downloads.IS_PENDING, 1);
            Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri == null) throw new IOException("cannot create the download entry");
            try {
                save(context, zip, uri);
                values.clear();
                values.put(MediaStore.Downloads.IS_PENDING, 0);
                if (resolver.update(uri, values, null, null) != 1) throw new IOException("לא ניתן להשלים שמירה");
                return "הקובץ נשמר בהורדות: " + zip.getName();
            } catch (IOException | RuntimeException failure) {
                resolver.delete(uri, null, null);
                throw failure;
            }
        }
        throw new IOException("יש לבחור קובץ לשמירה");
    }

    static void save(Context context, File zip, Uri uri) throws IOException {
        try (InputStream in = new FileInputStream(zip);
             OutputStream out = context.getContentResolver().openOutputStream(uri, "wt")) {
            if (out == null) throw new IOException("cannot write the download");
            copy(in, out);
        }
    }

    /** Downloads to a temporary name and only then takes the target's place, so a
     * connection that drops half way cannot leave a file that looks finished. */
    private static void download(String url, File target, Status status, String stage) throws IOException {
        status.update(stage);
        File part = new File(target.getPath() + ".part");
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", "pocketil-transit-tool");
        c.setConnectTimeout(30_000);
        c.setReadTimeout(60_000);
        try {
            int code = c.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code + " עבור " + url);
            long total = c.getContentLengthLong();
            long done = 0;
            long lastUpdate = 0;
            try (InputStream in = new BufferedInputStream(c.getInputStream(), 1 << 16);
                 OutputStream out = new BufferedOutputStream(new FileOutputStream(part), 1 << 16)) {
                byte[] buffer = new byte[256 * 1024];
                int n;
                while ((n = in.read(buffer)) > 0) {
                    out.write(buffer, 0, n);
                    done += n;
                    if (done - lastUpdate >= 4L * 1024 * 1024 || done == total) {
                        lastUpdate = done;
                        String amount = total > 0 ? (100L * done / total) + "%" : (done / (1024 * 1024)) + " MiB";
                        status.update(stage + " · " + amount);
                    }
                }
            }
            if (total > 0 && done != total) {
                throw new IOException("ההורדה נקטעה: " + done + " מתוך " + total + " בייט");
            }
            if (target.exists() && !target.delete()) throw new IOException("cannot replace " + target);
            if (!part.renameTo(target)) throw new IOException("cannot finish " + target);
        } finally {
            c.disconnect();
            if (part.exists()) part.delete();
        }
    }

    /** Unpacks the wanted files of a zip, by their plain name, into {@code pack/foot}. */
    static void unzip(File zip, File pack, Set<String> wanted) throws IOException {
        File footDir = new File(pack, "foot");
        if (!footDir.isDirectory() && !footDir.mkdirs()) throw new IOException("cannot create " + footDir);
        try (ZipInputStream in = new ZipInputStream(new BufferedInputStream(new FileInputStream(zip), 1 << 16))) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                String name = entry.getName();
                int slash = name.lastIndexOf('/');
                if (slash >= 0) name = name.substring(slash + 1);
                if (entry.isDirectory() || !wanted.contains(name)) continue;
                try (OutputStream o = new BufferedOutputStream(new FileOutputStream(new File(footDir, name)), 1 << 16)) {
                    copy(in, o);
                }
            }
        }
    }

    private static void copy(File from, File to) throws IOException {
        try (InputStream in = new FileInputStream(from); OutputStream out = new FileOutputStream(to)) {
            copy(in, out);
        }
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[256 * 1024];
        int n;
        while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
    }

    static void deleteTree(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteTree(child);
        file.delete();
    }

    private PackWork() { }
}
