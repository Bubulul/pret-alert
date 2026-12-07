package ro.pretalert;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import java.text.NumberFormat;
import java.util.Locale;

public final class Notifier {
    private static final String CHANNEL = "price_drops";

    private Notifier() {}

    public static void ensureChannel(Context ctx) {
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Scăderi de preț",
                    NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("Te anunță când un produs urmărit se ieftinește");
            nm.createNotificationChannel(ch);
        }
    }

    public static void priceAlert(Context ctx, Product p, double oldPrice, boolean target) {
        ensureChannel(ctx);
        Intent open = new Intent(Intent.ACTION_VIEW, Uri.parse(p.url));
        PendingIntent pi = PendingIntent.getActivity(ctx, p.id.hashCode(), open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        String title = target
                ? "🎯 A ajuns la prețul dorit: " + money(p.currentPrice, p.currency)
                : "📉 Preț scăzut: " + money(p.currentPrice, p.currency);
        StringBuilder body = new StringBuilder(shortTitle(p.title, 80));
        if (oldPrice > 0) {
            double diff = oldPrice - p.currentPrice;
            int pct = (int) Math.round(diff * 100 / oldPrice);
            body.append("\nÎnainte: ").append(money(oldPrice, p.currency));
            if (diff > 0) body.append(" (−").append(pct).append("%)");
        }
        body.append("\n").append(p.store);
        if (p.safetyLevel != null && !SafetyChecker.LEVEL_OK.equals(p.safetyLevel)) {
            body.append("  ").append(SafetyChecker.emojiFor(p.safetyLevel)).append(' ')
                    .append(SafetyChecker.labelFor(p.safetyLevel));
        }

        Notification n = new Notification.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_price)
                .setContentTitle(title)
                .setContentText(shortTitle(p.title, 60))
                .setStyle(new Notification.BigTextStyle().bigText(body.toString()))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
        try {
            ctx.getSystemService(NotificationManager.class).notify(p.id.hashCode(), n);
        } catch (SecurityException ignored) {
            // permisiunea de notificări a fost refuzată
        }
    }

    public static String money(double v, String currency) {
        NumberFormat f = NumberFormat.getNumberInstance(new Locale("ro", "RO"));
        f.setMinimumFractionDigits(v == Math.floor(v) ? 0 : 2);
        f.setMaximumFractionDigits(2);
        String cur = "RON".equalsIgnoreCase(currency) ? "lei" : currency;
        return f.format(v) + " " + cur;
    }

    static String shortTitle(String t, int max) {
        if (t == null) return "";
        return t.length() <= max ? t : t.substring(0, max - 1) + "…";
    }
}
