package ro.pretalert;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.webkit.CookieManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Încarcă o pagină într-un browser intern (WebView), exact ca Chrome, și citește
 * din ea produse și prețuri cu scriptul assets/extract.js. Așa trec și paginile
 * care se construiesc din JavaScript sau care cer o verificare anti-robot.
 */
public final class PageLoader {

    public interface Callback {
        /** result poate fi null dacă pagina nu s-a încărcat deloc. */
        void onResult(JSONObject result);
    }

    private static String script;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private PageLoader() {}

    public static synchronized String script(Context ctx) {
        if (script == null) {
            try {
                InputStream in = ctx.getAssets().open("extract.js");
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                in.close();
                script = out.toString("UTF-8");
            } catch (Exception e) {
                script = "";
            }
        }
        return script;
    }

    @SuppressLint("SetJavaScriptEnabled")
    public static WebView newWebView(Context ctx, boolean images) {
        WebView w = new WebView(ctx);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setBlockNetworkImage(!images);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setMediaPlaybackRequiresUserGesture(true);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, true);
        return w;
    }

    /** O sesiune de încărcare + citire. Se poate anula. */
    public static final class Job {
        private final WebView web;
        private final String expr;
        private final long timeoutMs;
        private final Callback cb;
        private long startedAt;
        private long finishedAt = -1;
        private int polls;
        private int lastCount = -1;
        private int stable;
        private boolean done;
        private JSONObject last;

        Job(WebView web, String expr, long timeoutMs, Callback cb) {
            this.web = web;
            this.expr = expr;
            this.timeoutMs = timeoutMs;
            this.cb = cb;
        }

        public void cancel() {
            if (done) return;
            done = true;
            MAIN.removeCallbacksAndMessages(this);
            try {
                web.stopLoading();
            } catch (Exception ignored) {
            }
        }

        private void start(String url) {
            startedAt = SystemClock.uptimeMillis();
            web.setWebViewClient(new WebViewClient() {
                @Override
                public void onPageStarted(WebView view, String u, Bitmap favicon) {
                    finishedAt = -1;
                }

                @Override
                public void onPageFinished(WebView view, String u) {
                    if (finishedAt < 0) finishedAt = SystemClock.uptimeMillis();
                }

                @Override
                public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                    String s = req.getUrl().getScheme();
                    // nu deschide aplicații externe (intent://, market://) din fundal
                    return !("http".equals(s) || "https".equals(s));
                }
            });
            web.loadUrl(url);
            schedule(1500);
        }

        private void schedule(long delay) {
            MAIN.postAtTime(new Runnable() {
                @Override
                public void run() {
                    poll();
                }
            }, this, SystemClock.uptimeMillis() + delay);
        }

        private void poll() {
            if (done) return;
            polls++;
            final String js = script(web.getContext()) + "\n;JSON.stringify(" + expr + ")";
            if (polls == 3) {
                web.evaluateJavascript("try{window.scrollTo(0,Math.min(document.body.scrollHeight*0.5,4000))}catch(e){}", null);
            }
            web.evaluateJavascript(js, new android.webkit.ValueCallback<String>() {
                @Override
                public void onReceiveValue(String value) {
                    if (done) return;
                    JSONObject r = decode(value);
                    if (r != null) last = r;
                    long now = SystemClock.uptimeMillis();
                    int count = count(r);
                    String state = r == null ? "" : r.optString("state");
                    if (count > 0 && count == lastCount) stable++;
                    else stable = 0;
                    lastCount = count;

                    boolean finish = false;
                    if (count > 0 && stable >= 1 && finishedAt > 0) finish = true;
                    if (count > 0 && stable >= 3) finish = true;
                    if ("empty".equals(state) && finishedAt > 0 && now - finishedAt > 6000) finish = true;
                    if (now - startedAt > timeoutMs) finish = true;

                    if (finish) {
                        done = true;
                        MAIN.removeCallbacksAndMessages(Job.this);
                        cb.onResult(last);
                    } else {
                        schedule(1000);
                    }
                }
            });
        }
    }

    static int count(JSONObject r) {
        if (r == null) return 0;
        JSONArray items = r.optJSONArray("items");
        if (items != null) return items.length();
        return r.optDouble("price", -1) > 0 ? 1 : 0;
    }

    /** evaluateJavascript întoarce un șir JSON care conține alt JSON. */
    static JSONObject decode(String value) {
        if (value == null || "null".equals(value)) return null;
        try {
            String inner = new JSONArray("[" + value + "]").getString(0);
            return new JSONObject(inner);
        } catch (Exception e) {
            return null;
        }
    }

    /** Pornește pe firul principal. */
    public static Job load(WebView web, String url, String expr, long timeoutMs, Callback cb) {
        Job j = new Job(web, expr, timeoutMs, cb);
        j.start(url);
        return j;
    }

    /**
     * Varianta blocantă, pentru verificările din fundal (nu pe firul principal).
     * Creează un browser ascuns, citește prețul și îl distruge.
     */
    public static JSONObject loadBlocking(final Context ctx, final String url, final long timeoutMs) {
        final CountDownLatch latch = new CountDownLatch(1);
        final JSONObject[] out = {null};
        final WebView[] holder = {null};
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                try {
                    holder[0] = newWebView(ctx.getApplicationContext(), false);
                    load(holder[0], url, "__pa.product()", timeoutMs, new Callback() {
                        @Override
                        public void onResult(JSONObject result) {
                            out[0] = result;
                            latch.countDown();
                        }
                    });
                } catch (Throwable t) {
                    latch.countDown();
                }
            }
        });
        try {
            latch.await(timeoutMs + 10000, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                if (holder[0] != null) {
                    holder[0].stopLoading();
                    holder[0].destroy();
                }
            }
        });
        return out[0];
    }
}
