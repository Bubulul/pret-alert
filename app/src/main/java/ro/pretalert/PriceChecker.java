package ro.pretalert;

import android.content.Context;

import org.json.JSONObject;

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
            double price = -1;
            String httpError = null;
            // 1. cerere simplă (rapidă)
            try {
                WebFetcher.Page page = WebFetcher.get(p.url);
                PriceParser.Result r = PriceParser.parse(page.html, page.finalUrl);
                price = r.price;
            } catch (Exception e) {
                httpError = e.getMessage();
            }
            // 2. dacă site-ul cere JavaScript sau verificare anti-robot: browserul intern
            if (price <= 0) {
                JSONObject r = PageLoader.loadBlocking(ctx, p.url, 30000);
                if (r != null) {
                    price = r.optDouble("price", -1);
                    if (price > 0 && (p.imageUrl == null || p.imageUrl.isEmpty())) {
                        String img = r.optString("img", "");
                        if (!img.isEmpty()) p.imageUrl = img;
                    }
                    if (price > 0) p.oldPrice = r.optDouble("old", -1);
                    if (price <= 0 && "challenge".equals(r.optString("state"))) {
                        httpError = "Magazinul cere verificare anti-robot; deschide produsul o dată în aplicație";
                    }
                }
            }
            if (price <= 0) {
                p.lastError = httpError != null ? httpError : "Nu am mai găsit prețul pe pagină (poate produsul s-a epuizat)";
                p.lastChecked = now;
                return false;
            }
            double previous = p.currentPrice;
            p.recordPrice(price, now);
            PriceParser.Result r = new PriceParser.Result();
            r.price = price;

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
