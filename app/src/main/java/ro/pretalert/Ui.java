package ro.pretalert;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Culori și elemente vizuale comune. */
public final class Ui {
    public static final int PRIMARY = Color.parseColor("#1E5BB8");
    public static final int PRIMARY_DARK = Color.parseColor("#164A96");
    public static final int ACCENT = Color.parseColor("#E8590C");
    public static final int BG = Color.parseColor("#F3F5F9");
    public static final int CARD = Color.WHITE;
    public static final int TEXT = Color.parseColor("#1B1F24");
    public static final int MUTED = Color.parseColor("#6B7280");
    public static final int LINE = Color.parseColor("#E5E7EB");
    public static final int GREEN = Color.parseColor("#2B8A3E");
    public static final int GREEN_BG = Color.parseColor("#E6F4EA");
    public static final int RED = Color.parseColor("#C92A2A");
    public static final int RED_BG = Color.parseColor("#FDE7E7");
    public static final int YELLOW_BG = Color.parseColor("#FFF4DB");
    public static final int YELLOW = Color.parseColor("#B7791F");

    private Ui() {}

    public static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    public static GradientDrawable round(Context c, int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    public static GradientDrawable outline(Context c, int fill, int stroke, float radiusDp) {
        GradientDrawable g = round(c, fill, radiusDp);
        g.setStroke(dp(c, 1), stroke);
        return g;
    }

    /** Fundal cu efect la atingere. */
    public static RippleDrawable pressable(Context c, int color, float radiusDp) {
        return new RippleDrawable(ColorStateList.valueOf(Color.parseColor("#22000000")),
                round(c, color, radiusDp), round(c, Color.WHITE, radiusDp));
    }

    public static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    public static TextView ellipsize(TextView t, int lines) {
        t.setMaxLines(lines);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    public static void strike(TextView t) {
        t.setPaintFlags(t.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
    }

    public static void unstrike(TextView t) {
        t.setPaintFlags(t.getPaintFlags() & ~Paint.STRIKE_THRU_TEXT_FLAG);
    }

    public static TextView chip(Context c, String s, int fg, int bg) {
        TextView t = text(c, s, 12, fg, true);
        t.setPadding(dp(c, 10), dp(c, 5), dp(c, 10), dp(c, 5));
        t.setBackground(round(c, bg, 14));
        t.setGravity(Gravity.CENTER);
        return t;
    }

    public static TextView button(Context c, String s, int fg, int bg) {
        TextView b = text(c, s, 15, fg, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(c, 18), dp(c, 12), dp(c, 18), dp(c, 12));
        b.setBackground(pressable(c, bg, 12));
        b.setClickable(true);
        return b;
    }

    public static ImageView thumb(Context c, int sizeDp) {
        ImageView iv = new ImageView(c);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setBackground(outline(c, Color.WHITE, LINE, 10));
        int p = dp(c, 4);
        iv.setPadding(p, p, p, p);
        iv.setClipToOutline(true);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        return iv;
    }

    public static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    public static LinearLayout.LayoutParams lpWeight() {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
    }

    public static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(LINE);
        v.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1));
        return v;
    }

    public static int safetyFg(String level) {
        if (SafetyChecker.LEVEL_OK.equals(level)) return GREEN;
        if (SafetyChecker.LEVEL_WARN.equals(level)) return YELLOW;
        if (SafetyChecker.LEVEL_RISK.equals(level)) return RED;
        return MUTED;
    }

    public static int safetyBg(String level) {
        if (SafetyChecker.LEVEL_OK.equals(level)) return GREEN_BG;
        if (SafetyChecker.LEVEL_WARN.equals(level)) return YELLOW_BG;
        if (SafetyChecker.LEVEL_RISK.equals(level)) return RED_BG;
        return Color.parseColor("#EEF0F3");
    }
}
