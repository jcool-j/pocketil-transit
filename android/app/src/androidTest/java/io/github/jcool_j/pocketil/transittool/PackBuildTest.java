package io.github.jcool_j.pocketil.transittool;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.content.Intent;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import static org.junit.Assert.assertTrue;

/**
 * The tool's real build, run on the device it is installed on: launch the real activity
 * and click the Hebrew build button, including font loading and recovery.
 * It writes the pack into the tool's external files directory for the harness to
 * pull, and logs where the time, the memory and the bytes go.
 *
 * Run with:
 *   adb shell am instrument -w -e class \
 *     io.github.jcool_j.pocketil.transittool.PackBuildTest \
 *     io.github.jcool_j.pocketil.transittool.test/androidx.test.runner.AndroidJUnitRunner
 */
public final class PackBuildTest {

    private static TextView find(View v, String label) {
        if (v instanceof TextView text && label.contentEquals(text.getText())) return text;
        if (v instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView result = find(group.getChildAt(i), label);
                if (result != null) return result;
            }
        }
        return null;
    }

    @Test
    public void buildsThePackOnTheDevice() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        // Simulate a process death midway through writing the resume marker.
        File work = new File(context.getExternalFilesDir(null), "build");
        File incomplete = new File(work, "pack");
        assertTrue(incomplete.isDirectory() || incomplete.mkdirs());
        java.nio.file.Files.write(new File(work, "build.txt").toPath(), new byte[]{'2', '0'});
        java.nio.file.Files.write(new File(incomplete, "timetable.sqlite").toPath(), new byte[]{0});
        var driver = InstrumentationRegistry.getInstrumentation();
        var activity = (MainActivity) driver.startActivitySync(new Intent(context, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        long started = SystemClock.elapsedRealtime();
        long peakHeap = 0;
        try {
            View root = activity.findViewById(android.R.id.content);
            TextView build = find(root, "הורדה ובנייה");
            TextView save = find(root, android.os.Build.VERSION.SDK_INT >= 29 ? "שמירה להורדות" : "שמירת קובץ");
            assertTrue("missing helper buttons", build != null && save != null);
            driver.runOnMainSync(build::performClick);
            boolean[] state = new boolean[2];
            while (SystemClock.elapsedRealtime() - started < 2400000) {
                SystemClock.sleep(500);
                Runtime runtime = Runtime.getRuntime();
                peakHeap = Math.max(peakHeap, runtime.totalMemory() - runtime.freeMemory());
                driver.runOnMainSync(() -> {
                    state[0] = build.isEnabled();
                    state[1] = save.isEnabled();
                });
                if (state[0]) break;
            }
            assertTrue("build did not finish", state[0]);
            assertTrue("save not enabled after retry", state[1]);
            assertTrue("interrupted record not cleared", !new File(work, "build.txt").exists());
            TextView update = find(root, "עדכון לוחות זמנים בלבד");
            assertTrue("missing update control", update != null && update.isEnabled());
            driver.runOnMainSync(update::performClick);
            long until = SystemClock.elapsedRealtime() + 2400000;
            do {
                SystemClock.sleep(500);
                driver.runOnMainSync(() -> state[0] = build.isEnabled());
            } while (!state[0] && SystemClock.elapsedRealtime() < until);
            File delta = new File(work, PackWork.UPDATE);
            assertTrue("update did not finish", state[0] && delta.isFile());
            try (ZipFile archive = new ZipFile(delta)) {
                assertTrue("missing delta marker", archive.getEntry("schedule-only") != null);
                assertTrue("unexpected graph", archive.getEntry("foot/nodes") == null);
            }
            copy(delta, new File(context.getExternalFilesDir(null), "schedule.zip"));
        } finally {
            driver.runOnMainSync(activity::finish);
        }
        File zip = PackWork.fullExport(context);
        assertTrue("export did not survive leaving activity", zip != null);
        long elapsed = SystemClock.elapsedRealtime() - started;
        System.out.println("TOOL full plus update: " + elapsed / 1000 + "s total, peak heap " + peakHeap / (1024 * 1024) + "MB");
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
