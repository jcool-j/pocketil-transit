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

        // build.txt is written only once a build finished, so it - not the timetable -
        // is what says a pack can be reused. A run that died half way used to leave a
        // timetable behind that every later attempt then trusted, and the app could
        // never finish a build again without its data being cleared.
        if (!info.isFile()) {
            deleteTree(pack);
            info.delete();
            try {
                buildPack(pack, footZip, feed, info, status);
            } catch (Throwable failure) {
                deleteTree(pack);
                info.delete();
                throw failure;
            }
        }
        feed.delete();

        String[] parts = new String(java.nio.file.Files.readAllBytes(info.toPath()),
                java.nio.charset.StandardCharsets.US_ASCII).trim().split(" ");
        if (parts.length != 3) throw new IOException("the build record is missing");
        // Android leaves a journal next to the database; the pack format has no
        // room for it and would reject the directory.
        for (String sidecar : new String[]{"-journal", "-wal", "-shm"}) {
            new File(pack, "timetable.sqlite" + sidecar).delete();
        }

        File zip = new File(work, "pocketil-transit-pack.zip");
        status.update("חותם את החבילה ואורז אותה לקובץ אחד");
        if (zip.exists() && !zip.delete()) throw new IOException("cannot replace " + zip);
        // Sealed and packed in one pass: the pack used to be read once to hash it and
        // again to zip it. Level 1 because the zip is imported straight away and the
        // slow deflate of the 126MB walking graph costs more time than it saves bytes.
        TransitPackBuilder.sealAndZip(pack, zip, parts[0], parts[1], Long.parseLong(parts[2]), 1);
        info.delete();
        deleteTree(pack);
        return zip;
    }

    private static void buildPack(File pack, File footZip, File feed, File info, Status status)
            throws Exception {
        File footDir = new File(pack, "foot");
        if (!footDir.isDirectory() && !footDir.mkdirs()) throw new IOException("cannot create " + footDir);
        if (!new File(footDir, "nodes").isFile()) {
            if (!footZip.isFile()) {
                status.update("מוריד את גרף ההליכה (כ-64MB)");
                download(FOOT, footZip);
            }
            // Unpacked straight into the pack. Unpacking into a second folder and then
            // copying the graph across wrote and read 126MB twice on the phone.
            status.update("פותח את גרף ההליכה");
            unzip(footZip, pack, GRAPH);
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
        // The feed has been read; it does not stay on the phone for a retry.
        feed.delete();
        java.nio.file.Files.write(info.toPath(),
                (result.firstDay + " " + result.lastDay + " " + result.stops)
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

    /** Downloads to a temporary name and only then takes the target's place, so a
     * connection that drops half way cannot leave a file that looks finished. */
    static void download(String url, File target) throws IOException {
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
            try (InputStream in = new BufferedInputStream(c.getInputStream(), 1 << 16);
                 OutputStream out = new BufferedOutputStream(new FileOutputStream(part), 1 << 16)) {
                byte[] buffer = new byte[256 * 1024];
                int n;
                while ((n = in.read(buffer)) > 0) {
                    out.write(buffer, 0, n);
                    done += n;
                }
            }
            if (total > 0 && done != total) {
                throw new IOException("ההורדה נקטעה: " + done + " מתוך " + total + " בייט");
            }
            if (target.exists() && !target.delete()) throw new IOException("cannot replace " + target);
            if (!part.renameTo(target)) throw new IOException("cannot finish " + target);
        } finally {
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
