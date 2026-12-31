package io.github.jcool_j.pocketil.transittool;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.method.ScrollingMovementMethod;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;

/** One screen: download the ministry data, build the pack, save the zip that
 * PocketIL imports. */
public final class MainActivity extends Activity {

    private final Handler main = new Handler(Looper.getMainLooper());
    private TextView status;
    private TextView log;
    private Button build;
    private Button save;
    private File zip;
    private boolean busy;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackgroundColor(Color.WHITE);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("בונה חבילת תחבורה ציבורית");
        title.setTextSize(22f);
        title.setTextColor(Color.BLACK);
        root.addView(title);

        TextView explain = new TextView(this);
        explain.setText("הכלי מוריד את נתוני משרד התחבורה, בונה מהם את חבילת הניווט בתחבורה ציבורית "
                + "ושומר קובץ ZIP. את הקובץ מייבאים ב-PocketIL: הגדרות ← ניווט ותחבורה ציבורית ← ייבוא.");
        explain.setTextSize(15f);
        explain.setTextColor(Color.DKGRAY);
        explain.setPadding(0, pad / 2, 0, pad);
        root.addView(explain);

        build = new Button(this);
        build.setText("1. הורדה ובנייה");
        build.setTextSize(17f);
        root.addView(build);

        save = new Button(this);
        save.setText("2. שמירה להורדות");
        save.setTextSize(17f);
        save.setEnabled(false);
        root.addView(save);

        status = new TextView(this);
        status.setTextSize(16f);
        status.setTextColor(Color.BLACK);
        status.setPadding(0, pad / 2, 0, pad / 2);
        root.addView(status);

        log = new TextView(this);
        log.setTextSize(13f);
        log.setTextColor(Color.DKGRAY);
        log.setMovementMethod(new ScrollingMovementMethod());
        ScrollView scroll = new ScrollView(this);
        scroll.addView(log);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);

        build.setOnClickListener(v -> run(this::buildPack));
        save.setOnClickListener(v -> run(() -> {
            String message = PackWork.saveToDownloads(this, zip);
            say(message);
        }));
    }

    private interface Work {
        void run() throws Exception;
    }

    private void run(Work work) {
        if (busy) return;
        busy = true;
        build.setEnabled(false);
        save.setEnabled(false);
        new Thread(() -> {
            try {
                work.run();
            } catch (Throwable t) {
                say("שגיאה: " + t);
            } finally {
                busy = false;
                main.post(() -> {
                    build.setEnabled(true);
                    save.setEnabled(zip != null && zip.isFile());
                });
            }
        }, "pack").start();
    }

    private void buildPack() throws Exception {
        zip = PackWork.build(this, text -> main.post(() -> {
            status.setText(text);
            log.append(text + "\n");
        }));
        main.post(() -> {
            status.setText("החבילה מוכנה. אפשר לשמור אותה להורדות ולייבא ב-PocketIL.");
            log.append("ZIP: " + zip + " (" + zip.length() + " בייט)\n");
            save.setEnabled(true);
        });
    }

    private void say(String line) {
        main.post(() -> {
            status.setText(line);
            log.append(line + "\n");
        });
    }
}
