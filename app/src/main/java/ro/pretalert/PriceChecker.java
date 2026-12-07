package ro.pretalert;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

/**
 * Reverifică produsele urmărite:
 * 1. prețul la magazinul de unde l-ai adăugat;
 * 2. același produs în toate magazinele (căutare), ca să afle cel mai mic preț
 *    de acum și să țină minte minimul istoric și magazinul.
 */
public final class PriceChecker {
    /** Scăderi mai mici de atât sunt ignorate (zgomot, rotunjiri). */
    private static final double MIN_DROP_RON = 1.0;

    private PriceChecker() {}

    /** @return câte produse au avut o alertă */
    public static int checkAll(Context ctx) {
        List<Product> list = ProductStore.load(ctx);
        int alerts = 0;
        for (Product p : list) {
            if (Thread.currentThread().isInterrupted()) break;
            if (checkOne(ctx, p)) alerts++;
            ProductStore.updateChecked(ctx, p);
        }
        return alerts;
    }

    /** Actualizează produsul; întoarce true dacă a trimis o alertă. */
    public static boolean checkOne(Context ctx, Product p) {
        long now = System.currentTimeMillis();
        double previous = p.currentPrice;
        double previousBest = p.bestPrice;
        String previousBestStore = p.bestStore;
        long previousBestAt = p.bestAt;

        // 1. magazinul produsului
        double price = directPrice(ctx, p);
        if (price > 0) {
            p.recordPrice(price, now);
            p.considerBest(price, p.store, p.url, now);
        } else {
            p.lastChecked = now;
        }

        // 2. toate magazinele
        compareStores(ctx, p, now);

        // 3. alerte (cel mult una pe produs, cea mai importantă)
        boolean newLow = p.bestPrice > 0 && previousBest > 0 && p.bestPrice < previousBest - MIN_DROP_RON;
        boolean hitTarget = p.targetPrice > 0 && p.bestPrice > 0 && p.bestPrice <= p.targetPrice
                && (previousBest <= 0 || previousBest > p.targetPrice);
        boolean dropped = price > 0 && previous > 0 && previous - price >= MIN_DROP_RON;

        if (hitTarget) {
            Notifier.bestAlert(ctx, p, previousBest, previousBestStore, previousBestAt, true);
            return true;
        }
        if (newLow) {
            Notifier.bestAlert(ctx, p, previousBest, previousBestStore, previousBestAt, false);
            return true;
        }
        if (dropped) {
            Notifier.priceAlert(ctx, p, previous, false);
            return true;
        }
        return false;
    }

    private static double directPrice(Context ctx, Product p) {
        String error = null;
        try {
            WebFetcher.Page page = WebFetcher.get(p.url);
            PriceParser.Result r = PriceParser.parse(page.html, page.finalUrl);
            if (r.price > 0) return r.price;
        } catch (Exception e) {
            error = e.getMessage();
        }
        // site-ul cere JavaScript sau verificare anti-robot: browserul intern
        JSONObject r = PageLoader.loadBlocking(ctx, p.url, 30000);
        if (r != null && r.optDouble("price", -1) > 0) {
            if (p.imageUrl == null || p.imageUrl.isEmpty()) {
                String img = r.optString("img", "");
                if (!img.isEmpty()) p.imageUrl = img;
            }
            p.oldPrice = r.optDouble("old", -1);
            return r.optDouble("price");
        }
        if (r != null && "challenge".equals(r.optString("state"))) {
            error = "Magazinul cere o verificare anti-robot. Deschide produsul o dată în aplicație.";
        }
        p.lastError = error != null ? error : "Nu am găsit prețul pe pagină (poate produsul s-a epuizat)";
        return -1;
    }

    /** Caută produsul în toate magazinele și păstrează ofertele care sunt același produs. */
    static void compareStores(Context ctx, Product p, long now) {
        String q = p.query != null && !p.query.isEmpty() ? p.query : SearchResult.queryFromTitle(p.title);
        if (q.length() < 3) return;
        List<SearchResult> raw = SearchRunner.searchBlocking(ctx, q, Store.forQuery(ctx, q));
        if (raw.isEmpty()) return;
        List<SearchResult> ranked = SearchResult.rank(raw, q, false);
        JSONArray offers = new JSONArray();
        java.util.Set<String> storesSeen = new java.util.HashSet<>();
        try {
            for (SearchResult r : ranked) {
                if (!SearchResult.sameProduct(p.title, r.title)) continue;
                if (Boolean.FALSE.equals(r.inStock)) continue;
                // cel mai ieftin din fiecare magazin (lista e deja ordonată după preț)
                if (!storesSeen.add(r.seller != null ? r.seller : r.store.id)) continue;
                JSONObject o = new JSONObject();
                String sellerHost0 = r.seller != null ? r.seller : WebFetcher.hostOf(r.url);
                SafetyChecker.quickLevel(sellerHost0); // ca alerta să poată avertiza la magazine riscante
                String sellerHost = r.seller != null ? r.seller : WebFetcher.hostOf(r.url);
                o.put("store", r.seller != null ? Store.nameForHost(r.seller) : r.store.name);
                o.put("host", sellerHost);
                o.put("title", r.title);
                o.put("price", r.price);
                o.put("url", r.url);
                o.put("from", r.priceIsFrom);
                offers.put(o);
                // prețurile „de la” ale comparatorului nu sunt oferte sigure: nu le iau ca minim
                if (!r.priceIsFrom) p.considerBest(r.price, sellerHost, r.url, now);
            }
        } catch (Exception ignored) {
        }
        if (offers.length() > 0) {
            p.offersJson = offers.toString();
            p.offersAt = now;
        }
    }
}
