package ro.pretalert;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;

/**
 * Browserul din aplicație: arată pagina magazinului și, jos, prețul citit,
 * cât de sigur e magazinul și butonul „Urmărește prețul”.
 */
public class ProductActivity extends Activity {
    public static final String EXTRA_URL = "url";
    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_PRICE = "price";
    public static final String EXTRA_IMG = "img";
    public static final String EXTRA_QUERY = "query";

    /** Rezultatele verificării de siguranță, pe domeniu, cât timp rulează aplicația. */
    private static final Map<String, SafetyChecker.Report> SAFETY_CACHE = new HashMap<>();

    private final Handler ui = new Handler(Looper.getMainLooper());
    private WebView web;
    private ProgressBar bar;
    private TextView titleView, hostView, priceView, oldView, safetyChip, trackBtn;
    private String currentHost;
    private SafetyChecker.Report safety;
    private JSONObject info;      // ultimul rezultat __pa.product()
    private String infoUrl;
    private int extractGen;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setStatusBarColor(Ui.PRIMARY_DARK);

        String url = getIntent().getStringExtra(EXTRA_URL);
        if (url == null) {
            finish();
            return;
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);

        // bara de sus
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setBackgroundColor(Ui.PRIMARY);
        top.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6));
        TextView back = iconButton("←");
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        top.addView(back);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titleView = Ui.ellipsize(Ui.text(this, getIntent().getStringExtra(EXTRA_TITLE) != null
                ? getIntent().getStringExtra(EXTRA_TITLE) : "Se încarcă…", 15, Color.WHITE, true), 1);
        hostView = Ui.ellipsize(Ui.text(this, "", 12, Color.parseColor("#D6E2F5"), false), 1);
        titles.addView(titleView);
        titles.addView(hostView);
        top.addView(titles, Ui.lpWeight());
        final TextView more = iconButton("⋮");
        more.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showMenu(more);
            }
        });
        top.addView(more);
        root.addView(top);

        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
        root.addView(bar, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 3)));

        web = PageLoader.newWebView(this, true);
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int p) {
                bar.setProgress(p);
                bar.setVisibility(p >= 100 ? View.INVISIBLE : View.VISIBLE);
            }

            @Override
            public void onReceivedTitle(WebView view, String t) {
                if (info == null && t != null && !t.isEmpty()) titleView.setText(t);
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                String s = req.getUrl().getScheme();
                if ("http".equals(s) || "https".equals(s)) return false;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, req.getUrl()));
                } catch (Exception ignored) {
                }
                return true;
            }

            @Override
            public void onPageStarted(WebView view, String u, Bitmap favicon) {
                onUrl(u);
            }

            @Override
            public void onPageFinished(WebView view, String u) {
                scheduleExtract(800);
            }

            @Override
            public void doUpdateVisitedHistory(WebView view, String u, boolean isReload) {
                onUrl(u); // site-urile care schimbă pagina fără reîncărcare
            }
        });
        root.addView(web, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        root.addView(bottomPanel());
        setContentView(root);

        double price = getIntent().getDoubleExtra(EXTRA_PRICE, -1);
        if (price > 0) priceView.setText(Notifier.money(price, "RON"));
        web.loadUrl(url);
    }

    private View bottomPanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(Color.WHITE);
        panel.setElevation(Ui.dp(this, 12));
        panel.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 12));

        safetyChip = Ui.chip(this, "⏳ Verific dacă magazinul e sigur…", Ui.MUTED, Ui.safetyBg(null));
        safetyChip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSafety();
            }
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = Ui.dp(this, 8);
        panel.addView(safetyChip, clp);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout prices = new LinearLayout(this);
        prices.setOrientation(LinearLayout.VERTICAL);
        priceView = Ui.text(this, "—", 22, Ui.PRIMARY, true);
        oldView = Ui.text(this, "", 13, Ui.MUTED, false);
        Ui.strike(oldView);
        prices.addView(priceView);
        prices.addView(oldView);
        row.addView(prices, Ui.lpWeight());

        trackBtn = Ui.button(this, "🔔 Urmărește prețul", Color.WHITE, Ui.ACCENT);
        trackBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onTrackClicked();
            }
        });
        row.addView(trackBtn);
        panel.addView(row);
        return panel;
    }

    private TextView iconButton(String s) {
        TextView t = Ui.text(this, s, 22, Color.WHITE, true);
        t.setGravity(Gravity.CENTER);
        t.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        t.setBackground(Ui.pressable(this, Color.TRANSPARENT, 24));
        t.setClickable(true);
        return t;
    }

    /* ---------- schimbare de pagină ---------- */

    private void onUrl(String u) {
        if (u == null || u.equals(infoUrl)) return;
        infoUrl = u;
        info = null;
        extractGen++;
        String host = WebFetcher.hostOf(u);
        hostView.setText(Store.nameForHost(host) + " · " + host);
        if (!host.equals(currentHost)) {
            currentHost = host;
            checkSafety(u);
        }
        updateTrackButton();
        scheduleExtract(2500);
    }

    private void scheduleExtract(long delay) {
        final int gen = extractGen;
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                extract(gen, 0);
            }
        }, delay);
    }

    /** Citește prețul din pagină; reîncearcă de câteva ori cât pagina se încarcă. */
    private void extract(final int gen, final int attempt) {
        if (gen != extractGen || isFinishing()) return;
        String js = PageLoader.script(this) + "\n;JSON.stringify(__pa.product())";
        web.evaluateJavascript(js, new android.webkit.ValueCallback<String>() {
            @Override
            public void onReceiveValue(String value) {
                if (gen != extractGen) return;
                JSONObject r = PageLoader.decode(value);
                if (r != null && r.optDouble("price", -1) > 0) {
                    info = r;
                    showInfo();
                } else if (attempt < 6) {
                    ui.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            extract(gen, attempt + 1);
                        }
                    }, 1500);
                } else if (info == null) {
                    priceView.setText("Preț negăsit");
                    oldView.setText("Deschide pagina unui singur produs");
                }
            }
        });
    }

    private void showInfo() {
        double p = info.optDouble("price", -1);
        String cur = info.optString("currency", "RON");
        priceView.setText(Notifier.money(p, cur));
        double old = info.optDouble("old", -1);
        oldView.setText(old > p ? Notifier.money(old, cur) : "");
        String t = info.optString("title", "");
        if (!t.isEmpty()) titleView.setText(t);
        updateTrackButton();
    }

    /* ---------- siguranță ---------- */

    private void checkSafety(final String url) {
        final String host = WebFetcher.hostOf(url);
        SafetyChecker.Report cached = SAFETY_CACHE.get(host);
        if (cached != null) {
            showSafetyChip(cached);
            return;
        }
        safety = null;
        safetyChip.setText("⏳ Verific dacă magazinul e sigur…");
        safetyChip.setTextColor(Ui.MUTED);
        safetyChip.setBackground(Ui.round(this, Ui.safetyBg(null), 14));
        // așteaptă să se încarce pagina, ca să vadă și subsolul (CUI, ANPC)
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!host.equals(currentHost)) return;
                web.evaluateJavascript(PageLoader.script(ProductActivity.this)
                        + "\n;JSON.stringify(__pa.safetyText())", new android.webkit.ValueCallback<String>() {
                    @Override
                    public void onReceiveValue(String value) {
                        String text = null;
                        try {
                            text = new org.json.JSONArray("[" + value + "]").getString(0);
                            text = new org.json.JSONArray("[" + text + "]").getString(0);
                        } catch (Exception ignored) {
                        }
                        final String pageText = text;
                        Executors.newSingleThreadExecutor().execute(new Runnable() {
                            @Override
                            public void run() {
                                final SafetyChecker.Report r = SafetyChecker.check(url, pageText);
                                ui.post(new Runnable() {
                                    @Override
                                    public void run() {
                                        if (pageText != null) SAFETY_CACHE.put(host, r);
                                        if (host.equals(currentHost)) showSafetyChip(r);
                                    }
                                });
                            }
                        });
                    }
                });
            }
        }, 3500);
    }

    private void showSafetyChip(SafetyChecker.Report r) {
        safety = r;
        safetyChip.setText(SafetyChecker.emojiFor(r.level) + " " + r.label() + "  ›");
        safetyChip.setTextColor(Ui.safetyFg(r.level));
        safetyChip.setBackground(Ui.round(this, Ui.safetyBg(r.level), 14));
    }

    private void showSafety() {
        if (safety == null) return;
        new AlertDialog.Builder(this)
                .setTitle(SafetyChecker.emojiFor(safety.level) + " " + safety.label() + " (" + safety.score + "/100)")
                .setMessage(currentHost + "\n\n" + safety.summary()
                        + "\n\nVerificarea caută semnele obișnuite ale unui magazin legitim. Nu e o garanție.")
                .setPositiveButton("OK", null)
                .show();
    }

    /* ---------- urmărire ---------- */

    private Product tracked() {
        return infoUrl == null ? null : ProductStore.findByUrl(this, clean(infoUrl));
    }

    private void updateTrackButton() {
        boolean isTracked = tracked() != null;
        trackBtn.setText(isTracked ? "✓ Urmărit" : "🔔 Urmărește prețul");
        trackBtn.setBackground(Ui.pressable(this, isTracked ? Ui.GREEN : Ui.ACCENT, 12));
    }

    private void onTrackClicked() {
        final Product existing = tracked();
        if (existing != null) {
            new AlertDialog.Builder(this)
                    .setTitle("Urmărești deja acest produs")
                    .setItems(new String[]{"Setează prețul dorit", "Nu mai urmări"}, new android.content.DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(android.content.DialogInterface d, int which) {
                            if (which == 0) askTarget(existing);
                            else {
                                ProductStore.delete(ProductActivity.this, existing.id);
                                updateTrackButton();
                            }
                        }
                    })
                    .show();
            return;
        }
        if (info == null || info.optDouble("price", -1) <= 0) {
            Toast.makeText(this, "Nu am găsit încă prețul pe această pagină. Deschide pagina produsului.", Toast.LENGTH_LONG).show();
            return;
        }
        Product p = new Product();
        p.id = UUID.randomUUID().toString();
        p.url = clean(infoUrl);
        p.addedAt = System.currentTimeMillis();
        p.title = info.optString("title", WebFetcher.hostOf(infoUrl));
        p.store = WebFetcher.hostOf(infoUrl);
        p.currency = info.optString("currency", "RON");
        String img = info.optString("img", "");
        p.imageUrl = img.isEmpty() ? getIntent().getStringExtra(EXTRA_IMG) : img;
        p.oldPrice = info.optDouble("old", -1);
        p.recordPrice(info.optDouble("price"), System.currentTimeMillis());
        if (safety != null) {
            p.safetyLevel = safety.level;
            p.safetySummary = safety.summary();
        }
        p.query = getIntent().getStringExtra(EXTRA_QUERY);
        if (p.query == null || !SearchResult.matches(SearchResult.tokens(p.query), p.title)) {
            p.query = SearchResult.queryFromTitle(p.title);
        }
        ProductStore.upsert(this, p);
        PriceCheckJobService.schedule(this);
        updateTrackButton();
        // compară imediat în toate magazinele, în fundal
        final Product snapshot = p;
        final android.content.Context app = getApplicationContext();
        Executors.newSingleThreadExecutor().execute(new Runnable() {
            @Override
            public void run() {
                PriceChecker.compareStores(app, snapshot, System.currentTimeMillis());
                ProductStore.updateChecked(app, snapshot);
            }
        });
        Toast.makeText(this, "Urmăresc prețul. Te anunț când scade.", Toast.LENGTH_SHORT).show();
        askTarget(p);
    }

    private void askTarget(final Product p) {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setHint("ex. " + (int) Math.floor(p.currentPrice * 0.9) + " lei");
        if (p.targetPrice > 0) input.setText(String.valueOf((int) p.targetPrice));
        FrameLayout wrap = new FrameLayout(this);
        wrap.setPadding(Ui.dp(this, 20), Ui.dp(this, 4), Ui.dp(this, 20), 0);
        wrap.addView(input);
        new AlertDialog.Builder(this)
                .setTitle("Vrei și un preț-țintă?")
                .setMessage("Te anunț la orice scădere. Opțional, îți trimit o alertă separată când ajunge sub:")
                .setView(wrap)
                .setNegativeButton("Nu, mersi", null)
                .setPositiveButton("Salvează", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        double v = PriceParser.parseNumber(input.getText().toString());
                        p.targetPrice = v > 0 ? v : -1;
                        ProductStore.upsert(ProductActivity.this, p);
                    }
                })
                .show();
    }

    static String clean(String u) {
        return u.replaceAll("[?&](utm_[a-z]+|fbclid|gclid|ref|ref_|X-Search-Id|X-Product-Id|X-Search-Page|X-Search-Position|X-Section|X-MB|X-Offer-Id)=[^&#]*", "")
                .replaceFirst("^([^?]*)&", "$1?")
                .replaceAll("#.*$", "");
    }

    /* ---------- meniu ---------- */

    private void showMenu(View anchor) {
        PopupMenu m = new PopupMenu(this, anchor);
        m.getMenu().add(0, 1, 0, "Reîncarcă");
        m.getMenu().add(0, 2, 1, "Deschide în Chrome");
        m.getMenu().add(0, 3, 2, "Partajează linkul");
        m.getMenu().add(0, 4, 3, "Raport de siguranță");
        m.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            @Override
            public boolean onMenuItemClick(android.view.MenuItem item) {
                String u = web.getUrl();
                switch (item.getItemId()) {
                    case 1:
                        web.reload();
                        return true;
                    case 2:
                        try {
                            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u)));
                        } catch (Exception ignored) {
                        }
                        return true;
                    case 3:
                        Intent s = new Intent(Intent.ACTION_SEND);
                        s.setType("text/plain");
                        s.putExtra(Intent.EXTRA_TEXT, u);
                        startActivity(Intent.createChooser(s, "Partajează"));
                        return true;
                    case 4:
                        showSafety();
                        return true;
                }
                return false;
            }
        });
        m.show();
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            web.stopLoading();
            web.destroy();
        }
        super.onDestroy();
    }
}
