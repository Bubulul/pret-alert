package ro.pretalert;

import android.content.Context;

import java.util.List;

/** Reverifică toate produsele și trimite notificări când prețul scade. */
public final class PriceChecker {
    /** Scăderi mai mici de atât sunt ignorate (zgomot, rotunjiri). */
    private static final double MIN_DROP_RON = 1.0;

    private PriceChecker() {}

    /** @return câte produse au scăzut de preț */
    public static int checkAll(Context ctx) {
        List<Product> list = ProductStore.load(ctx);
        int drops = 0;
        for (Product p : list) {
            if (checkOne(ctx, p)) drops++;
            ProductStore.updateChecked(ctx, p);
            try {
                Thread.sleep(1500); // nu bombardăm magazinele cu cereri
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        return drops;
    }

    /** Actualizează produsul; întoarce true dacă a trimis o alertă de scădere. */
    public static boolean checkOne(Context ctx, Product p) {
        long now = System.currentTimeMillis();
        try {
            WebFetcher.Page page = WebFetcher.get(p.url);
            PriceParser.Result r = PriceParser.parse(page.html, page.finalUrl);
            if (r.price <= 0) {
                p.lastError = "Nu am mai găsit prețul pe pagină (poate produsul s-a epuizat)";
                p.lastChecked = now;
                return false;
            }
            double previous = p.currentPrice;
            p.recordPrice(r.price, now);

            boolean dropped = previous > 0 && previous - r.price >= MIN_DROP_RON;
            boolean hitTarget = p.targetPrice > 0 && r.price <= p.targetPrice
                    && (previous <= 0 || previous > p.targetPrice);
            if (hitTarget) {
                Notifier.priceAlert(ctx, p, previous, true);
            } else if (dropped) {
                Notifier.priceAlert(ctx, p, previous, false);
            }
            return dropped || hitTarget;
        } catch (Exception e) {
            p.lastError = e.getMessage() == null ? "Eroare de rețea" : e.getMessage();
            p.lastChecked = now;
            return false;
        }
    }
}
