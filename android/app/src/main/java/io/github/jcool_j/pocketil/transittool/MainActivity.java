package io.github.jcool_j.pocketil.transittool;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.method.ScrollingMovementMethod;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;

/** One screen, in PocketIL's own design: download the ministry data, build the
 * pack, then save the zip that PocketIL imports. */
public final class MainActivity extends Activity {

    private final Handler main = new Handler(Looper.getMainLooper());
    private Ui ui;
    private TextView status;
    private TextView log;
    private LinearLayout logCard;
    private TextView build;
    private TextView schedule;
    private TextView save;
    private File zip;
    private boolean busy;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        ui = new Ui(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackgroundColor(ui.palette.menuSurface);
        int pad = ui.dp(16);
        root.setPadding(pad, ui.dp(24), pad, pad);

        root.addView(ui.title("בונה חבילת תחבורה ציבורית"));
        TextView explain = ui.body("הכלי מוריד את נתוני משרד התחבורה, בונה מהם את חבילת הניווט "
                + "בתחבורה ציבורית ושומר קובץ ZIP. את הקובץ מייבאים ב-PocketIL: "
                + "הגדרות ← ניווט ותחבורה ציבורית ← ייבוא.", ui.palette.textSecondary);
        explain.setPadding(0, ui.dp(8), 0, ui.dp(16));
        root.addView(explain);

        status = ui.body("מוכן", ui.palette.textPrimary);
        LinearLayout card = ui.statusCard("מצב החבילה", status);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cardParams.bottomMargin = ui.dp(16);
        root.addView(card, cardParams);

        build = ui.pill("הורדה ובנייה", R.drawable.ic_download_24, true, () -> run(() -> buildPack(false)));
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        buttonParams.bottomMargin = ui.dp(8);
        root.addView(build, buttonParams);

        schedule = ui.pill("עדכון לוחות זמנים בלבד", R.drawable.ic_download_24, false,
                () -> run(() -> buildPack(true)));
        schedule.setVisibility(PackWork.fullExport(this) == null ? View.GONE : View.VISIBLE);
        root.addView(schedule, new LinearLayout.LayoutParams(buttonParams));
        zip = PackWork.previousExport(this);
        save = ui.pill(Build.VERSION.SDK_INT >= 29 ? "שמירה להורדות" : "שמירת קובץ",
                R.drawable.ic_import_24, false, this::savePack);
        setEnabled(save, zip != null);
        if (zip != null) status.setText("החבילה האחרונה מוכנה לשמירה");
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        saveParams.bottomMargin = ui.dp(16);
        root.addView(save, saveParams);

        logCard = ui.card();
        log = ui.body("", ui.palette.textSecondary);
        log.setTextSize(13f);
        log.setMovementMethod(new ScrollingMovementMethod());
        logCard.addView(log);
        // An empty card reads as a broken control; it appears with the first line.
        logCard.setVisibility(View.GONE);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(logCard);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
    }

    private static final int SAVE = 17;

    private void savePack() {
        stage = "שמירת הקובץ";
        if (Build.VERSION.SDK_INT >= 29) {
            run(() -> say(PackWork.saveToDownloads(this, zip)));
        } else {
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("application/zip")
                    .putExtra(Intent.EXTRA_TITLE, zip.getName()), SAVE);
        }
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code == SAVE && result == RESULT_OK && data != null && data.getData() != null && zip != null)
            run(() -> {
                PackWork.save(this, zip, data.getData());
                say("הקובץ נשמר");
            });
    }

    private volatile String stage = "הכנה";

    private interface Work {
        void run() throws Exception;
    }

    private void run(Work work) {
        if (busy) return;
        busy = true;
        setEnabled(build, false);
        setEnabled(schedule, false);
        setEnabled(save, false);
        new Thread(() -> {
            try {
                work.run();
            } catch (Throwable t) {
                say("שגיאה בשלב " + stage + " — " + t.getMessage() + "\nאפשר לנסות שוב.");
            } finally {
                main.post(() -> {
                    busy = false;
                    setEnabled(build, true);
                    schedule.setVisibility(PackWork.fullExport(this) == null ? View.GONE : View.VISIBLE);
                    setEnabled(schedule, true);
                    setEnabled(save, zip != null && zip.isFile());
                });
            }
        }, "pack").start();
    }

    private void setEnabled(TextView view, boolean on) {
        view.setEnabled(on);
        view.setAlpha(on ? 1f : 0.4f);
    }

    private void buildPack(boolean scheduleOnly) throws Exception {
        stage = "הכנת החבילה";
        zip = PackWork.build(this, text -> {
            stage = text;
            say(text);
        }, scheduleOnly);
        main.post(() -> {
            status.setText(scheduleOnly ? "העדכון מוכן. יש לייבא ב-PocketIL כשהחבילה המלאה מותקנת." :
                    "החבילה מוכנה. אפשר לשמור אותה להורדות ולייבא ב-PocketIL.");
            log.append("ZIP: " + zip + " (" + zip.length() + " בייט)\n");
            setEnabled(save, true);
        });
    }

    private void say(String line) {
        main.post(() -> {
            status.setText(line);
            log.append(line + "\n");
            logCard.setVisibility(View.VISIBLE);
        });
    }
}
