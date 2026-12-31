package io.github.jcool_j.pocketil.transittool;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import io.github.jcool_j.pocketil.transit.build.AndroidDb;
import io.github.jcool_j.pocketil.transit.build.TransferBinder;
import io.github.jcool_j.pocketil.transit.build.TransitPackBuilder;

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
import java.util.zip.ZipOutputStream;

/** Downloads the ministry feed and the walking graph, builds the pack on the
 * device and turns it into a zip that PocketIL imports. */
final class PackWork {

    static final String FEED = "https://gtfs.mot.gov.il/gtfsfiles/israel-public-transportation.zip";
    static final String FOOT = "https://github.com/jcool-j/pocketil-transit/releases/download/foot-latest/foot.zip";

    private static final Set<String> GRAPH = Set.of("nodes", "edges", "properties", "location_index",
            "geometry", "edgekv_keys", "edgekv_vals", "nodes_ch_foot", "shortcuts_foot", "turn_costs");

    interface Status {
        void update(String text);
    }

    /** Builds the pack and returns the zip that PocketIL imports.
     *
     * Nothing is thrown away on a failed attempt: the walking graph stays cached
     * and a finished build is kept, so a retry does not spend the user's data on
     * the same two downloads. The ministry feed is deleted as soon as it is read. */
    static File build(Context context, Status status) throws Exception {
        File work = new File(context.getExternalFilesDir(null), "build");
        if (!work.isDirectory() && !work.mkdirs()) throw new IOException("cannot create " + work);
        File pack = new File(work, "pack");
        File footZip = new File(work, "foot.zip");
        File feed = new File(work, "feed.zip");
        File info = new File(work, "build.txt");

        // A build that was interrupted leaves a timetable but no build record. That
        // state used to fail forever with "the build record is missing"; a build that
        // never finished is simply started again from a clean pack directory.
        if (new File(pack, "timetable.sqlite").isFile() && !info.isFile()) {
            deleteTree(pack);
        }
        if (!new File(pack, "timetable.sqlite").isFile()) {
            if (!footZip.isFile()) {
                status.update("מוריד את גרף ההליכה (כ-64MB)");
                download(FOOT, footZip);
            }
            File graph = new File(work, "graph");
            if (!new File(graph, "nodes").isFile()) {
                if (graph.isDirectory()) deleteTree(graph);
                unzip(footZip, graph);
                File nested = new File(graph, "foot");
                if (nested.isDirectory()) graph = nested;
            }
            File footDir = new File(pack, "foot");
            if (!footDir.isDirectory() && !footDir.mkdirs()) throw new IOException("cannot create " + footDir);
            File[] files = graph.listFiles();
            if (files == null) throw new IOException("cannot list the walking graph");
            for (File f : files) {
                if (f.isFile() && GRAPH.contains(f.getName())) copy(f, new File(footDir, f.getName()));
            }

            if (!feed.isFile()) {
                status.update("מוריד את נתוני משרד התחבורה (כ-150MB)");
                download(FEED, feed);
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
                    result = TransitPackBuilder.build(feed, adapter, pack, status::update);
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
            java.nio.file.Files.write(info.toPath(),
                    (result.firstDay + " " + result.lastDay + " " + result.stops)
                            .getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        }
        feed.delete();

        // Android leaves a journal next to the database; the pack format has no
        // room for it and would reject the directory.
        for (String sidecar : new String[]{"-journal", "-wal", "-shm"}) {
            new File(pack, "timetable.sqlite" + sidecar).delete();
        }
        String[] parts = info.isFile() ? new String(java.nio.file.Files.readAllBytes(info.toPath()),
                java.nio.charset.StandardCharsets.US_ASCII).trim().split(" ") : new String[0];
        if (parts.length != 3) throw new IOException("the build record is missing");
        status.update("חותם את החבילה");
        TransitPackBuilder.seal(pack, parts[0], parts[1], Long.parseLong(parts[2]));

        File zip = new File(work, "pocketil-transit-pack.zip");
        status.update("אורז לקובץ אחד לייבוא");
        if (zip.exists()) zip.delete();
        zipFolder(pack, zip);
        info.delete();
        deleteTree(pack);
        return zip;
    }

    /** Copies the finished zip into the phone's Downloads folder. */
    static String saveToDownloads(Context context, File zip) throws IOException {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentResolver resolver = context.getContentResolver();
            ContentValues values = new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME, zip.getName());
            values.put(MediaStore.Downloads.MIME_TYPE, "application/zip");
            values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
            Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri == null) throw new IOException("cannot create the download entry");
            try (InputStream in = new FileInputStream(zip); OutputStream out = resolver.openOutputStream(uri)) {
                if (out == null) throw new IOException("cannot write the download");
                copy(in, out);
            }
            return "הקובץ נשמר בהורדות: " + zip.getName();
        }
        File target = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), zip.getName());
        copy(zip, target);
        return "הקובץ נשמר ב-" + target;
    }

    static void download(String url, File target) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", "pocketil-transit-tool");
        c.setConnectTimeout(30_000);
        c.setReadTimeout(60_000);
        int code = c.getResponseCode();
        if (code != 200) throw new IOException("HTTP " + code + " עבור " + url);
        try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(target)) {
            copy(in, out);
        }
    }

    static void unzip(File zip, File dir) throws IOException {
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("cannot create " + dir);
        try (ZipInputStream in = new ZipInputStream(new FileInputStream(zip))) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                File out = new File(dir, entry.getName());
                if (entry.isDirectory()) {
                    if (!out.isDirectory() && !out.mkdirs()) throw new IOException("cannot create " + out);
                } else {
                    File parent = out.getParentFile();
                    if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                        throw new IOException("cannot create " + parent);
                    }
                    try (OutputStream o = new FileOutputStream(out)) {
                        copy(in, o);
                    }
                }
            }
        }
    }

    static void zipFolder(File dir, File zip) throws IOException {
        try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(zip))) {
            zipInto(dir, "", out);
        }
    }

    private static void zipInto(File dir, String prefix, ZipOutputStream out) throws IOException {
        File[] children = dir.listFiles();
        if (children == null) throw new IOException("cannot list " + dir);
        java.util.Arrays.sort(children, java.util.Comparator.comparing(File::getName));
        for (File child : children) {
            String name = prefix + child.getName();
            if (child.isDirectory()) {
                zipInto(child, name + "/", out);
            } else {
                out.putNextEntry(new ZipEntry(name));
                try (InputStream in = new FileInputStream(child)) {
                    copy(in, out);
                }
                out.closeEntry();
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
