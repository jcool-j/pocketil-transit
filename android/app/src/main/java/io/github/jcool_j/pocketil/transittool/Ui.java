package io.github.jcool_j.pocketil.transittool;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.AssetManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The PocketIL look: same palette, Heebo faces, rounded cards and pill buttons. */
final class Ui {

    static final class Palette {
        final int surface, menuSurface, textPrimary, textSecondary, hairline, accent, onAccent, accentSurface, destructive, ripple;
        Palette(int surface, int menuSurface, int textPrimary, int textSecondary, int hairline,
                int accent, int onAccent, int accentSurface, int destructive, int ripple) {
            this.surface = surface; this.menuSurface = menuSurface; this.textPrimary = textPrimary;
            this.textSecondary = textSecondary; this.hairline = hairline; this.accent = accent;
            this.onAccent = onAccent; this.accentSurface = accentSurface; this.destructive = destructive;
            this.ripple = ripple;
        }
    }

    private static final Palette DAY = new Palette(
            Color.WHITE, 0xFFF1F5F7, 0xFF19282E, 0xFF4C5D63, 0xFFDBE3E6,
            0xFF006273, Color.WHITE, 0xFFC8EFF5, 0xFFB3261E, 0x28006273);
    private static final Palette NIGHT = new Palette(
            0xFF1C252B, 0xFF27333A, 0xFFE9F1F4, 0xFFBBCBD1, 0xFF414E55,
            0xFF85DAE9, 0xFF00363F, 0xFF104650, 0xFFFFB4AB, 0x3385DAE9);

    final Typeface regular, medium, bold;
    private final Context context;
    final Palette palette;

    Ui(Context context) {
        this.context = context;
        AssetManager assets = context.getAssets();
        regular = Typeface.createFromAsset(assets, "fonts/heebo_regular.ttf");
        medium = Typeface.createFromAsset(assets, "fonts/heebo_medium.ttf");
        bold = Typeface.createFromAsset(assets, "fonts/heebo_bold.ttf");
        boolean night = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        palette = night ? NIGHT : DAY;
    }

    int dp(int v) {
        return (int) (v * context.getResources().getDisplayMetrics().density);
    }

    GradientDrawable rounded(int color, float radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radiusDp * context.getResources().getDisplayMetrics().density);
        return drawable;
    }

    TextView title(String text) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextSize(22f);
        view.setTypeface(bold);
        view.setTextColor(palette.textPrimary);
        view.setTextDirection(View.TEXT_DIRECTION_RTL);
        return view;
    }

    TextView body(String text, int color) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextSize(15f);
        view.setTypeface(regular);
        view.setTextColor(color);
        view.setTextDirection(View.TEXT_DIRECTION_RTL);
        return view;
    }

    /** The status card from the app's transit page. */
    LinearLayout statusCard(String heading, TextView body) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(rounded(palette.accentSurface, 20f));
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        TextView headingView = body(heading, palette.textPrimary);
        headingView.setTypeface(bold);
        headingView.setTextSize(16f);
        card.addView(headingView);
        body.setPadding(0, dp(6), 0, 0);
        card.addView(body);
        return card;
    }

    /** The app's pill button: 48dp tall, 32dp corners, Heebo medium. */
    TextView pill(String label, int iconRes, boolean filled, Runnable onTap) {
        TextView view = new TextView(context);
        view.setText(label);
        view.setGravity(Gravity.CENTER);
        view.setTextSize(15f);
        view.setTypeface(medium);
        view.setFocusable(true);
        int fill = filled ? palette.accent : palette.accentSurface;
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(palette.ripple), rounded(fill, 32f), null));
        int foreground = filled ? palette.onAccent : palette.accent;
        view.setTextColor(foreground);
        if (iconRes != 0) {
            view.setCompoundDrawablesRelativeWithIntrinsicBounds(iconRes, 0, 0, 0);
            view.setCompoundDrawableTintList(ColorStateList.valueOf(foreground));
            view.setCompoundDrawablePadding(dp(8));
        }
        view.setPadding(dp(16), 0, dp(16), 0);
        view.setMinHeight(dp(48));
        view.setOnClickListener(v -> onTap.run());
        return view;
    }

    /** A white rounded card that holds a section of the screen. */
    LinearLayout card() {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(rounded(palette.surface, 20f));
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        return card;
    }

    View divider() {
        View view = new View(context);
        view.setBackgroundColor(palette.hairline);
        view.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1));
        return view;
    }

}
