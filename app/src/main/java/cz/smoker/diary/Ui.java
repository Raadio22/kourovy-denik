package cz.smoker.diary;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.util.Locale;

final class Ui {
    static final int PAPER = 0xfff8f5ed,
            SURFACE = 0xfffffcf6,
            INK = 0xff382b1d,
            MUTED = 0xff655849,
            BRONZE = 0xff725321,
            CHAMPAGNE = 0xffdbcaa6,
            LINE = 0xffded4c2,
            SAND = 0xfff1e9d7,
            PRESSED = 0x28725321;
    static final Locale CS = Locale.forLanguageTag("cs-CZ");
    static final int MATCH = -1, WRAP = -2;

    static int dp(Context c, float n) {
        return Math.round(c.getResources().getDisplayMetrics().density * n);
    }

    static TextView text(Context c, String label, float size, int color) {
        TextView t = new TextView(c);
        t.setText(label);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }

    static TextView bold(Context c, String label, float size, int color) {
        TextView t = text(c, label, size, color);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    static GradientDrawable bg(int color, float radiusDp, Context c) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(c, radiusDp));
        return d;
    }

    static void click(View view, int color, float radius, View.OnClickListener action) {
        view.setBackground(
                new RippleDrawable(
                        ColorStateList.valueOf(PRESSED),
                        bg(color, radius, view.getContext()),
                        bg(SURFACE, radius, view.getContext())));
        view.setOnClickListener(action);
        view.setFocusable(true);
    }

    static String money(BigDecimal halere) {
        NumberFormat f = NumberFormat.getNumberInstance(CS);
        f.setMaximumFractionDigits(2);
        f.setRoundingMode(RoundingMode.HALF_UP);
        return f.format(halere.movePointLeft(2)) + " Kč";
    }

    static String unitCost(long priceHalere, int pieces) {
        return money(
                BigDecimal.valueOf(priceHalere)
                        .divide(BigDecimal.valueOf(pieces), MathContext.DECIMAL128));
    }

    static LinearLayout col(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static void pad(View v, int x, int y) {
        v.setPadding(
                dp(v.getContext(), x),
                dp(v.getContext(), y),
                dp(v.getContext(), x),
                dp(v.getContext(), y));
    }

    static LinearLayout.LayoutParams weight() {
        return new LinearLayout.LayoutParams(0, WRAP, 1);
    }

    static void space(LinearLayout l, int n) {
        int s = dp(l.getContext(), n);
        l.addView(new View(l.getContext()), s, s);
    }

    static ImageView icon(Context c, int resource, int color, int inset) {
        ImageView v = new ImageView(c);
        v.setImageResource(resource);
        v.setColorFilter(color);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        pad(v, inset, inset);
        return v;
    }

    static ImageView iconButton(
            Context c, int resource, String label, View.OnClickListener action) {
        ImageView v = icon(c, resource, INK, 12);
        v.setContentDescription(label);
        click(v, Color.TRANSPARENT, 16, action);
        return v;
    }

    static LinearLayout button(
            Context c, int resource, String label, int fill, int ink, View.OnClickListener action) {
        LinearLayout b = row(c);
        b.setGravity(Gravity.CENTER);
        pad(b, 12, 12);
        b.setMinimumHeight(dp(c, 48));
        click(b, fill, 15, action);
        b.addView(icon(c, resource, ink, 0), dp(c, 20), dp(c, 20));
        space(b, 8);
        b.addView(bold(c, label, 16, ink));
        b.setContentDescription(label);
        b.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        return b;
    }
}
