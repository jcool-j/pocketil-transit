package io.github.jcool_j.pocketil.transittool;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.util.Log;

import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import static org.junit.Assert.assertTrue;

/**
 * The tool's real build, run on the device it is installed on: the same entry the
 * button calls, with no screen and no taps, so the whole chain can be proved in CI.
 * It writes the pack into the tool's external files directory for the harness to
 * pull, and logs where the time, the memory and the bytes go.
 *
 * Run with:
 *   adb shell am instrument -w -e class \
 *     io.github.jcool_j.pocketil.transittool.PackBuildTest \
 *     io.github.jcool_j.pocketil.transittool.test/androidx.test.runner.AndroidJUnitRunner
 */
public final class PackBuildTest {

    private static final String TAG = "PackBuild";

    @Test
    public void buildsThePackOnTheDevice() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        // Simulate a process death midway through writing the resume marker.
        File work = new File(context.getExternalFilesDir(null), "build");
        File incomplete = new File(work, "pack");
        assertTrue(incomplete.isDirectory() || incomplete.mkdirs());
        java.nio.file.Files.write(new File(work, "build.txt").toPath(), new byte[]{'2', '0'});
        java.nio.file.Files.write(new File(incomplete, "timetable.sqlite").toPath(), new byte[]{0});
        List<String> phases = new ArrayList<>();
        final long started = System.currentTimeMillis();
        final long[] peakHeap = {0};
        final long[] last = {started};

        File zip = PackWork.build(context, text -> {
            long now = System.currentTimeMillis();
            Runtime runtime = Runtime.getRuntime();
            long used = runtime.totalMemory() - runtime.freeMemory();
            peakHeap[0] = Math.max(peakHeap[0], used);
            String line = "phase " + (now - started) / 1000 + "s (+" + (now - last[0]) + "ms) heap "
                    + used / (1024 * 1024) + "MB " + text;
            last[0] = now;
            phases.add(line);
            Log.i(TAG, line);
            System.out.println("TOOL " + line);
        });
        assertTrue("retry did not detect the interrupted build",
                phases.stream().anyMatch(line -> line.contains("נקטעה")));
        assertTrue("cannot reopen export after restarting the activity", zip.equals(PackWork.previousExport(context)));
        long elapsed = System.currentTimeMillis() - started;
        for (String line : phases) System.out.println("TOOL " + line);
        System.out.println("TOOL build: " + elapsed / 1000 + "s total, peak heap " + peakHeap[0] / (1024 * 1024) + "MB");

        assertTrue("the tool wrote no pack", zip.isFile() && zip.length() > 0);
        System.out.println("TOOL pack: " + zip.length() + " bytes");

        // Without the transfer links the router can only continue on the stop it
        // alighted at, so a journey that changes line would be unreachable.
        int links = transferLinks(context, zip);
        System.out.println("TOOL transfers: " + links + " links");
        assertTrue("the pack carries no transfer links", links > 0);

        File out = new File(context.getExternalFilesDir(null), "pack.zip");
        copy(zip, out);
        System.out.println("TOOL ready: " + out.getPath() + " " + out.length() + " bytes");
        assertTrue("the pack was not written for the harness", out.length() > 0);
    }

    private int transferLinks(Context context, File pack) throws Exception {
        File timetable = new File(context.getCacheDir(), "timetable-check.sqlite");
        try (ZipFile archive = new ZipFile(pack)) {
            ZipEntry entry = archive.getEntry("timetable.sqlite");
            assertTrue("the pack carries no timetable", entry != null);
            try (InputStream in = archive.getInputStream(entry);
                 OutputStream out = new FileOutputStream(timetable)) {
                byte[] buffer = new byte[1 << 16];
                int count;
                while ((count = in.read(buffer)) > 0) out.write(buffer, 0, count);
            }
        }
        SQLiteDatabase db = SQLiteDatabase.openDatabase(timetable.getPath(), null, SQLiteDatabase.OPEN_READONLY);
        try (Cursor cursor = db.rawQuery("SELECT count(*) FROM transfers", null)) {
            return cursor.moveToFirst() ? cursor.getInt(0) : -1;
        } finally {
            db.close();
            timetable.delete();
        }
    }

    private static void copy(File from, File to) throws Exception {
        try (InputStream in = new FileInputStream(from); OutputStream out = new FileOutputStream(to)) {
            byte[] buffer = new byte[1 << 16];
            int count;
            while ((count = in.read(buffer)) > 0) out.write(buffer, 0, count);
        }
    }
}
