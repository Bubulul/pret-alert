package ro.pretalert;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.webkit.WebView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Caută un produs în mai multe magazine deodată, cu câteva browsere interne
 * ascunse. Folosit și de ecranul de căutare, și de verificările din fundal.
 */
public final class SearchRunner {

    public interface Listener {
        /** Pe firul principal, după fiecare magazin. result poate fi null (timeout). */
        void onStore(Store store, JSONObject result, List<SearchResult> items);

        void onFinished();
    }

    private static final long STORE_TIMEOUT_MS = 22000;
    private final List<WebView> workers;
    private final LinkedList<Store> queue = new LinkedList<>();
    private final List<PageLoader.Job> jobs = new ArrayList<>();
    private String query;
    private Listener listener;
    private int gen;
    private int pending;

    public SearchRunner(List<WebView> workers) {
        this.workers = workers;
    }

    /** Pornește o căutare nouă (anulează pe cea în curs). Pe firul principal. */
    public void start(String query, List<Store> stores, Listener l) {
        cancel();
        gen++;
        this.query = query;
        this.listener = l;
        queue.addAll(stores);
        pending = stores.size();
        if (pending == 0) {
            l.onFinished();
            return;
        }
        for (WebView w : workers) next(w, gen);
    }

    public void cancel() {
        for (PageLoader.Job j : jobs) j.cancel();
        jobs.clear();
        queue.clear();
        gen++;
    }

    public int pending() {
        return pending;
    }

    private void next(final WebView w, final int g) {
        if (g != gen) return;
        final Store s = queue.poll();
        if (s == null) return;
        final Context ctx = w.getContext();
        String url = s.searchUrlFor(ctx, query);
        if (url != null) {
            search(w, g, s, url, null);
            return;
        }
        // Magazin nou: îi caut întâi caseta de căutare pe prima pagină și țin minte adresa.
        jobs.add(PageLoader.load(w, s.homeUrl(), "__pa.searchForm()", 16000, new PageLoader.Callback() {
            @Override
            public void onResult(JSONObject r) {
                if (g != gen) return;
                String tpl = r == null ? null : r.optString("template", null);
                if (tpl == null || tpl.isEmpty()) tpl = s.homeUrl() + "search?q={q}";
                boolean sure = r != null && !"guess".equals(r.optString("how"));
                if (sure) s.learn(ctx, tpl);
                search(w, g, s, Store.fill(tpl, query), sure ? null : tpl);
            }
        }));
    }

    /** @param learnIfResults adresa ghicită, de ținut minte doar dacă aduce rezultate */
    private void search(final WebView w, final int g, final Store s, String url, final String learnIfResults) {
        String expr = "__pa.search(" + JSONObject.quote(query) + ")";
        jobs.add(PageLoader.load(w, url, expr, STORE_TIMEOUT_MS, new PageLoader.Callback() {
            @Override
            public void onResult(JSONObject result) {
                if (g != gen) return;
                pending--;
                List<SearchResult> items = toResults(s, result);
                if (learnIfResults != null && !items.isEmpty()) s.learn(w.getContext(), learnIfResults);
                listener.onStore(s, result, items);
                if (pending == 0) listener.onFinished();
                else next(w, g);
            }
        }));
    }

    static List<SearchResult> toResults(Store s, JSONObject r) {
        List<SearchResult> out = new ArrayList<>();
        JSONArray items = r == null ? null : r.optJSONArray("items");
        if (items == null) return out;
        for (int i = 0; i < items.length(); i++) {
            JSONObject o = items.optJSONObject(i);
            if (o == null) continue;
            SearchResult sr = new SearchResult();
            sr.title = o.optString("title");
            sr.url = o.optString("url");
            sr.price = o.optDouble("price", -1);
            sr.oldPrice = o.optDouble("old", -1);
            sr.imageUrl = o.isNull("img") ? null : o.optString("img", null);
            sr.store = s;
            sr.priceIsFrom = o.optBoolean("from", false) && s.aggregator;
            if (o.has("stock") && !o.isNull("stock")) sr.inStock = o.optBoolean("stock");
            String host = WebFetcher.hostOf(sr.url);
            if (s.aggregator) {
                // la comparatoare, magazinul real e scris pe card (ex. „pcgarage.ro”) sau e în link
                String seller = o.isNull("seller") ? null : o.optString("seller", null);
                sr.seller = seller != null ? seller : (host.contains(s.domain) ? null : host);
            } else {
                sr.seller = host;
            }
            out.add(sr);
        }
        return out;
    }

    /**
     * Varianta pentru fundal: blochează firul curent (nu cel principal) până
     * termină toate magazinele. Întoarce toate rezultatele brute.
     */
    public static List<SearchResult> searchBlocking(final Context ctx, final String query, final List<Store> stores) {
        final Handler main = new Handler(Looper.getMainLooper());
        final CountDownLatch latch = new CountDownLatch(1);
        final List<SearchResult> all = new ArrayList<>();
        final List<WebView> views = new ArrayList<>();
        main.post(new Runnable() {
            @Override
            public void run() {
                try {
                    Context app = ctx.getApplicationContext();
                    int px = Math.round(412 * app.getResources().getDisplayMetrics().density);
                    for (int i = 0; i < 3; i++) {
                        WebView w = PageLoader.newWebView(app, false);
                        // dimensiune de telefon, ca paginile să se aranjeze normal deși nu sunt pe ecran
                        w.measure(View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY),
                                View.MeasureSpec.makeMeasureSpec(px * 2, View.MeasureSpec.EXACTLY));
                        w.layout(0, 0, px, px * 2);
                        views.add(w);
                    }
                    new SearchRunner(views).start(query, stores, new Listener() {
                        @Override
                        public void onStore(Store store, JSONObject result, List<SearchResult> items) {
                            all.addAll(items);
                        }

                        @Override
                        public void onFinished() {
                            latch.countDown();
                        }
                    });
                } catch (Throwable t) {
                    latch.countDown();
                }
            }
        });
        try {
            latch.await(stores.size() * STORE_TIMEOUT_MS / 2 + 60000, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        main.post(new Runnable() {
            @Override
            public void run() {
                for (WebView w : views) {
                    w.stopLoading();
                    w.destroy();
                }
            }
        });
        synchronized (all) {
            return new ArrayList<>(all);
        }
    }
}
