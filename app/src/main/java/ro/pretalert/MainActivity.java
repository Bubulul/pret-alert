package ro.pretalert;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.WebView;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int WEB_WORKERS = 4;
    private SearchRunner runner;

    private final Handler ui = new Handler(Looper.getMainLooper());

    // căutare
    private EditText searchBox;
    private LinearLayout statusRow;
    private HorizontalScrollView statusScroll;
    private TextView summary, accessoryToggle;
    private ListView resultsList;
    private View intro;
    private final List<SearchResult> rawResults = new ArrayList<>();
    private final List<SearchResult> shown = new ArrayList<>();
    private ResultsAdapter resultsAdapter;
    private boolean showAccessories;
    private String query;
    private int searchGen;
    private final Map<Store, TextView> chips = new HashMap<>();
    private final List<WebView> workers = new ArrayList<>();
    private int pending;

    // urmărite
    private final List<Product> tracked = new ArrayList<>();
    private TrackedAdapter trackedAdapter;
    private TextView trackedHeader;
    private boolean checking;

    private View searchPage, trackedPage;
    private TextView tabSearch, tabTracked;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setStatusBarColor(Ui.PRIMARY_DARK);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);

        root.addView(header());

        FrameLayout content = new FrameLayout(this);
        // Browserele ascunse care fac căutările stau sub pagini, nevăzute.
        FrameLayout webHost = new FrameLayout(this);
        content.addView(webHost, new FrameLayout.LayoutParams(Ui.dp(this, 412), Ui.dp(this, 900)));
        for (int i = 0; i < WEB_WORKERS; i++) {
            WebView w = PageLoader.newWebView(this, false);
            webHost.addView(w, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            workers.add(w);
        }
        runner = new SearchRunner(workers);
        searchPage = buildSearchPage();
        trackedPage = buildTrackedPage();
        content.addView(searchPage, new FrameLayout.LayoutParams(-1, -1));
        content.addView(trackedPage, new FrameLayout.LayoutParams(-1, -1));
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1f));

        root.addView(bottomNav());
        setContentView(root);
        selectTab(0);

        Notifier.ensureChannel(this);
        PriceCheckJobService.schedule(this);
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshTracked();
        if (resultsAdapter != null) resultsAdapter.notifyDataSetChanged();
    }

    /* ======================= antet ======================= */

    private View header() {
        LinearLayout h = new LinearLayout(this);
        h.setOrientation(LinearLayout.VERTICAL);
        h.setBackgroundColor(Ui.PRIMARY);
        h.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 14));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Ui.text(this, "Preț Alert", 20, Color.WHITE, true);
        top.addView(title, Ui.lpWeight());
        final TextView menu = Ui.text(this, "⋮", 22, Color.WHITE, true);
        menu.setGravity(Gravity.CENTER);
        menu.setBackground(Ui.pressable(this, Color.TRANSPARENT, 24));
        menu.setClickable(true);
        menu.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showMainMenu(menu);
            }
        });
        top.addView(menu, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        h.addView(top);

        LinearLayout box = new LinearLayout(this);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setBackground(Ui.round(this, Color.WHITE, 26));
        box.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 4), 0);
        searchBox = new EditText(this);
        searchBox.setHint("Caută în toate magazinele…");
        searchBox.setTextSize(16);
        searchBox.setTextColor(Ui.TEXT);
        searchBox.setHintTextColor(Ui.MUTED);
        searchBox.setBackground(null);
        searchBox.setSingleLine(true);
        searchBox.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchBox.setInputType(InputType.TYPE_CLASS_TEXT);
        searchBox.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                startSearch(searchBox.getText().toString());
                return true;
            }
        });
        box.addView(searchBox, Ui.lpWeight());
        TextView go = Ui.text(this, "🔍", 18, Color.WHITE, false);
        go.setGravity(Gravity.CENTER);
        go.setBackground(Ui.pressable(this, Ui.ACCENT, 22));
        go.setClickable(true);
        go.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startSearch(searchBox.getText().toString());
            }
        });
        box.addView(go, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 52));
        blp.topMargin = Ui.dp(this, 8);
        blp.rightMargin = Ui.dp(this, 8);
        h.addView(box, blp);
        return h;
    }

    private View bottomNav() {
        LinearLayout nav = new LinearLayout(this);
        nav.setBackgroundColor(Color.WHITE);
        nav.setElevation(Ui.dp(this, 10));
        tabSearch = navItem("🔍\nCaută");
        tabTracked = navItem("🔔\nUrmărite");
        tabSearch.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                selectTab(0);
            }
        });
        tabTracked.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                selectTab(1);
            }
        });
        nav.addView(tabSearch, new LinearLayout.LayoutParams(0, Ui.dp(this, 60), 1f));
        nav.addView(tabTracked, new LinearLayout.LayoutParams(0, Ui.dp(this, 60), 1f));
        return nav;
    }

    private TextView navItem(String s) {
        TextView t = Ui.text(this, s, 12, Ui.MUTED, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.pressable(this, Color.WHITE, 0));
        t.setClickable(true);
        return t;
    }

    private void selectTab(int i) {
        searchPage.setVisibility(i == 0 ? View.VISIBLE : View.GONE);
        trackedPage.setVisibility(i == 1 ? View.VISIBLE : View.GONE);
        tabSearch.setTextColor(i == 0 ? Ui.PRIMARY : Ui.MUTED);
        tabTracked.setTextColor(i == 1 ? Ui.PRIMARY : Ui.MUTED);
        if (i == 1) {
            refreshTracked();
            hideKeyboard();
        }
    }

    /* ======================= pagina Caută ======================= */

    private View buildSearchPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Ui.BG);
        page.setClickable(true); // acoperă complet browserele ascunse

        statusScroll = new HorizontalScrollView(this);
        statusScroll.setHorizontalScrollBarEnabled(false);
        statusRow = new LinearLayout(this);
        statusRow.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 2));
        statusScroll.addView(statusRow);
        statusScroll.setVisibility(View.GONE);
        page.addView(statusScroll);

        LinearLayout sumRow = new LinearLayout(this);
        sumRow.setGravity(Gravity.CENTER_VERTICAL);
        sumRow.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 4));
        summary = Ui.text(this, "", 13, Ui.MUTED, false);
        sumRow.addView(summary, Ui.lpWeight());
        accessoryToggle = Ui.chip(this, "", Ui.PRIMARY, Color.parseColor("#E3ECFA"));
        accessoryToggle.setVisibility(View.GONE);
        accessoryToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAccessories = !showAccessories;
                rerank();
            }
        });
        sumRow.addView(accessoryToggle);
        page.addView(sumRow);

        FrameLayout listArea = new FrameLayout(this);
        resultsList = new ListView(this);
        resultsList.setDivider(null);
        resultsList.setDividerHeight(0);
        resultsList.setClipToPadding(false);
        resultsList.setPadding(0, 0, 0, Ui.dp(this, 12));
        resultsAdapter = new ResultsAdapter();
        resultsList.setAdapter(resultsAdapter);
        resultsList.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                openResult(shown.get(position));
            }
        });
        listArea.addView(resultsList);
        intro = buildIntro();
        listArea.addView(intro);
        page.addView(listArea, new LinearLayout.LayoutParams(-1, 0, 1f));
        return page;
    }

    private View buildIntro() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(Ui.dp(this, 24), Ui.dp(this, 28), Ui.dp(this, 24), Ui.dp(this, 24));
        v.addView(Ui.text(this, "Ce vrei să cumperi?", 22, Ui.TEXT, true));
        TextView d = Ui.text(this, "Recunosc ce cauți (electronice, auto, băuturi, cosmetice, bricolaj, sport, cărți, jucării, modă, animale, supermarket) și caut deodată în magazinele de profil, în cele mari și în comparatoare (Compari.ro, Google Shopping). Îți arăt toate ofertele de la cel mai mic preț, cu siguranța fiecărui magazin.",
                15, Ui.MUTED, false);
        d.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 20));
        v.addView(d);
        v.addView(Ui.text(this, "Încearcă:", 13, Ui.MUTED, true));
        String[] ex = {"iPhone 15 128GB", "baterie auto Varta 74Ah", "whisky Jameson 0.7", "parfum Lattafa Asad", "bormasina Bosch"};
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        for (final String e : ex) {
            TextView c = Ui.chip(this, "🔍  " + e, Ui.PRIMARY, Color.WHITE);
            c.setTextSize(14);
            c.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            c.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10));
            c.setBackground(Ui.pressable(this, Color.WHITE, 12));
            c.setClickable(true);
            c.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    searchBox.setText(e);
                    startSearch(e);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = Ui.dp(this, 8);
            col.addView(c, lp);
        }
        v.addView(col);
        TextView tip = Ui.text(this, "\nPoți adăuga produse și din alte aplicații: Distribuie → Preț Alert.", 13, Ui.MUTED, false);
        v.addView(tip);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(v);
        return sv;
    }

    private void startSearch(String q) {
        q = q == null ? "" : q.trim();
        if (q.length() < 2) {
            Toast.makeText(this, "Scrie ce produs cauți.", Toast.LENGTH_SHORT).show();
            return;
        }
        hideKeyboard();
        selectTab(0);
        cancelSearch();
        searchGen++;
        query = q;
        rawResults.clear();
        shown.clear();
        showAccessories = false;
        resultsAdapter.notifyDataSetChanged();
        intro.setVisibility(View.GONE);

        List<Store> stores = Store.forQuery(this, q);
        List<String> cats = Store.categoriesFor(q);
        categoryNote = cats.isEmpty() ? "" : "Domeniu: " + joinLabels(cats) + " · ";
        pending = stores.size();
        chips.clear();
        statusRow.removeAllViews();
        for (Store s : stores) {
            TextView c = Ui.chip(this, "⏳ " + s.name, Ui.MUTED, Color.WHITE);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = Ui.dp(this, 6);
            statusRow.addView(c, lp);
            chips.put(s, c);
        }
        statusScroll.setVisibility(View.VISIBLE);
        statusScroll.scrollTo(0, 0);
        updateSummary();
        final int gen = searchGen;
        runner.start(q, stores, new SearchRunner.Listener() {
            @Override
            public void onStore(Store store, JSONObject result, List<SearchResult> items) {
                if (gen != searchGen) return;
                onStoreResult(store, result, items);
            }

            @Override
            public void onFinished() {
                if (gen != searchGen) return;
                pending = 0;
                updateSummary();
            }
        });
    }

    private String categoryNote = "";

    private static String joinLabels(List<String> cats) {
        StringBuilder sb = new StringBuilder();
        for (String c : cats) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(Store.categoryLabel(c));
        }
        return sb.toString();
    }

    private void onStoreResult(final Store s, JSONObject r, List<SearchResult> items) {
        pending = Math.max(0, pending - 1);
        TextView chip = chips.get(s);
        String state = r == null ? "error" : r.optString("state");
        rawResults.addAll(items);
        checkSellers(items);
        int relevant = 0;
        for (SearchResult x : SearchResult.rank(rawResults, query, true)) if (x.store == s) relevant++;
        final String pageUrl = r != null && r.optString("url", "").startsWith("http") ? r.optString("url") : s.homeUrl();
        if (chip != null) {
            if ("challenge".equals(state)) {
                chip.setText("⚠ " + s.name + ": verificare");
                chip.setTextColor(Ui.YELLOW);
                chip.setBackground(Ui.round(this, Ui.YELLOW_BG, 14));
                chip.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        // utilizatorul trece o dată de verificare; cookie-ul rămâne pentru data viitoare
                        Toast.makeText(MainActivity.this, s.name + " cere o verificare (anti-robot sau acord cookie-uri). Treci de ea o dată, apoi caută din nou.", Toast.LENGTH_LONG).show();
                        openUrl(pageUrl, null, -1, null);
                    }
                });
            } else if (!items.isEmpty()) {
                chip.setText("✓ " + s.name + " · " + relevant);
                chip.setTextColor(relevant > 0 ? Ui.GREEN : Ui.MUTED);
                chip.setBackground(Ui.round(this, relevant > 0 ? Ui.GREEN_BG : Color.parseColor("#EEF0F3"), 14));
                chip.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openUrl(pageUrl, null, -1, null);
                    }
                });
            } else {
                chip.setText((r == null ? "✕ " : "– ") + s.name + (r == null ? "" : " · 0"));
                chip.setTextColor(Ui.MUTED);
                chip.setBackground(Ui.round(this, Color.parseColor("#EEF0F3"), 14));
                final String st = state;
                if (r != null && s.learned(this) != null && !"challenge".equals(st)) {
                    // poate adresa învățată nu mai e bună: o reiau de la zero data viitoare
                    s.forget(this);
                }
                chip.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Toast.makeText(MainActivity.this, "error".equals(st)
                                ? s.name + " nu a răspuns la timp. Caută din nou ca să reîncerci."
                                : s.name + ": n-am găsit oferte. Îți deschid pagina ca să vezi.", Toast.LENGTH_SHORT).show();
                        openUrl(pageUrl, null, -1, null);
                    }
                });
            }
        }
        rerank();
    }

    /** Verific rapid, în fundal, magazinele necunoscute care apar în rezultate. */
    private final java.util.Set<String> checkingHosts = new java.util.HashSet<>();

    private void checkSellers(List<SearchResult> items) {
        for (SearchResult r : items) {
            final String host = r.seller;
            if (host == null || SafetyChecker.cachedLevel(host) != null || !checkingHosts.add(host)) continue;
            Executors.newSingleThreadExecutor().execute(new Runnable() {
                @Override
                public void run() {
                    SafetyChecker.quickLevel(host);
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            resultsAdapter.notifyDataSetChanged();
                        }
                    });
                }
            });
        }
    }

    private void rerank() {
        shown.clear();
        shown.addAll(SearchResult.rank(rawResults, query, showAccessories));
        resultsAdapter.notifyDataSetChanged();
        int acc = SearchResult.countAccessories(rawResults, query);
        if (acc > 0) {
            accessoryToggle.setVisibility(View.VISIBLE);
            accessoryToggle.setText(showAccessories ? "Ascunde accesoriile" : "+ " + acc + " accesorii");
        } else {
            accessoryToggle.setVisibility(View.GONE);
        }
        updateSummary();
    }

    private void updateSummary() {
        if (query == null) {
            summary.setText("");
            return;
        }
        String s = shown.size() == 0
                ? (pending > 0 ? "Caut „" + query + "”…" : "Niciun rezultat pentru „" + query + "”. Încearcă alte cuvinte.")
                : categoryNote + shown.size() + " oferte, de la cel mai mic preț" + (pending > 0 ? " · mai caut în " + pending + " magazine…" : "");
        summary.setText(s);
    }

    private void cancelSearch() {
        if (runner != null) runner.cancel();
    }

    private void openResult(SearchResult r) {
        openUrl(r.url, r.title, r.priceIsFrom ? -1 : r.price, r.imageUrl);
    }

    private void openUrl(String url, String title, double price, String img) {
        Intent i = new Intent(this, ProductActivity.class);
        if (query != null) i.putExtra(ProductActivity.EXTRA_QUERY, query);
        i.putExtra(ProductActivity.EXTRA_URL, url);
        if (title != null) i.putExtra(ProductActivity.EXTRA_TITLE, title);
        if (price > 0) i.putExtra(ProductActivity.EXTRA_PRICE, price);
        if (img != null) i.putExtra(ProductActivity.EXTRA_IMG, img);
        startActivity(i);
    }

    /** Urmărește direct din lista de rezultate, fără să deschizi pagina. */
    private void quickTrack(SearchResult r) {
        String url = ProductActivity.clean(r.url);
        Product existing = ProductStore.findByUrl(this, url);
        if (existing != null) {
            ProductStore.delete(this, existing.id);
            Toast.makeText(this, "Nu mai urmăresc acest produs.", Toast.LENGTH_SHORT).show();
        } else {
            Product p = new Product();
            p.id = UUID.randomUUID().toString();
            p.url = url;
            p.addedAt = System.currentTimeMillis();
            p.title = r.title;
            p.store = WebFetcher.hostOf(url);
            p.imageUrl = r.imageUrl;
            p.oldPrice = r.oldPrice;
            p.query = query;
            p.recordPrice(r.price, System.currentTimeMillis());
            fillOffersFromResults(p);
            String lvl = SafetyChecker.cachedLevel(r.seller);
            if (lvl != null) {
                p.safetyLevel = lvl;
                p.safetySummary = SafetyChecker.LEVEL_OK.equals(lvl)
                        ? "✓ Magazin cunoscut (" + r.seller + ")"
                        : "Verificare rapidă: " + SafetyChecker.labelFor(lvl) + ". Deschide produsul pentru raportul complet.";
            }
            ProductStore.upsert(this, p);
            PriceCheckJobService.schedule(this);
            Toast.makeText(this, "Urmăresc prețul. Te anunț când scade.", Toast.LENGTH_SHORT).show();
        }
        resultsAdapter.notifyDataSetChanged();
    }

    /** Ofertele pentru același produs din căutarea curentă: minimul se știe imediat. */
    private void fillOffersFromResults(Product p) {
        try {
            JSONArray offers = new JSONArray();
            java.util.Set<String> seen = new java.util.HashSet<>();
            long now = System.currentTimeMillis();
            for (SearchResult r : SearchResult.rank(rawResults, query, false)) {
                if (!SearchResult.sameProduct(p.title, r.title) || !seen.add(r.seller != null ? r.seller : r.store.id)) continue;
                JSONObject o = new JSONObject();
                String sellerHost = r.seller != null ? r.seller : WebFetcher.hostOf(r.url);
                o.put("store", r.seller != null ? Store.nameForHost(r.seller) : r.store.name);
                o.put("host", sellerHost);
                o.put("title", r.title);
                o.put("price", r.price);
                o.put("url", r.url);
                o.put("from", r.priceIsFrom);
                offers.put(o);
                if (!r.priceIsFrom) p.considerBest(r.price, sellerHost, r.url, now);
            }
            if (offers.length() > 0) {
                p.offersJson = offers.toString();
                p.offersAt = now;
            }
        } catch (Exception ignored) {
        }
    }

    private class ResultsAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return shown.size();
        }

        @Override
        public Object getItem(int i) {
            return shown.get(i);
        }

        @Override
        public long getItemId(int i) {
            return i;
        }

        @Override
        public View getView(int i, View convert, ViewGroup parent) {
            Holder h = convert != null ? (Holder) convert.getTag() : new Holder(MainActivity.this);
            final SearchResult r = shown.get(i);
            ImageLoader.load(h.img, r.imageUrl);
            h.title.setText(r.title);
            h.price.setText((r.priceIsFrom ? "de la " : "") + Notifier.money(r.price, "RON"));
            Ui.strike(h.old);
            h.meta.setMaxLines(1);
            if (r.oldPrice > r.price) {
                h.old.setVisibility(View.VISIBLE);
                h.old.setText(Notifier.money(r.oldPrice, "RON"));
                int pct = (int) Math.round((r.oldPrice - r.price) * 100 / r.oldPrice);
                h.badge2.setVisibility(pct >= 3 ? View.VISIBLE : View.GONE);
                h.badge2.setText("−" + pct + "%");
            } else {
                h.old.setVisibility(View.GONE);
                h.badge2.setVisibility(View.GONE);
            }
            String level = SafetyChecker.cachedLevel(r.seller);
            String where;
            if (r.store.aggregator) {
                where = (r.seller != null ? Store.nameForHost(r.seller) + " · prin " : "prin ") + r.store.name;
            } else {
                where = r.store.name;
            }
            String warn = SafetyChecker.LEVEL_RISK.equals(level) ? "  ·  magazin riscant!"
                    : SafetyChecker.LEVEL_WARN.equals(level) ? "  ·  magazin necunoscut" : "";
            h.meta.setText(SafetyChecker.emojiFor(level) + " " + where + warn
                    + (Boolean.FALSE.equals(r.inStock) ? "  ·  stoc epuizat" : ""));
            h.meta.setTextColor(SafetyChecker.LEVEL_RISK.equals(level) ? Ui.RED : Ui.MUTED);
            h.badge.setVisibility(i == 0 ? View.VISIBLE : View.GONE);
            boolean isTracked = ProductStore.findByUrl(MainActivity.this, ProductActivity.clean(r.url)) != null;
            h.bell.setText(isTracked ? "🔔" : "🔕");
            h.bell.setAlpha(isTracked ? 1f : 0.55f);
            h.bell.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    quickTrack(r);
                }
            });
            return h.root;
        }
    }

    /** Un rând de rezultat: poză, titlu, preț, magazin, clopoțel. */
    private static class Holder {
        final LinearLayout root;
        final ImageView img;
        final TextView title, price, old, meta, badge, badge2, bell;

        Holder(Context c) {
            root = new LinearLayout(c);
            root.setTag(this);
            LinearLayout card = new LinearLayout(c);
            card.setBackground(Ui.pressable(c, Color.WHITE, 14));
            card.setPadding(Ui.dp(c, 12), Ui.dp(c, 12), Ui.dp(c, 6), Ui.dp(c, 12));
            card.setDuplicateParentStateEnabled(true);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
            clp.setMargins(Ui.dp(c, 12), Ui.dp(c, 5), Ui.dp(c, 12), Ui.dp(c, 5));
            root.addView(card, clp);

            img = Ui.thumb(c, 84);
            card.addView(img);

            LinearLayout col = new LinearLayout(c);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(Ui.dp(c, 12), 0, Ui.dp(c, 4), 0);
            badge = Ui.chip(c, "CEL MAI MIC PREȚ", Ui.GREEN, Ui.GREEN_BG);
            badge.setTextSize(10);
            badge.setPadding(Ui.dp(c, 8), Ui.dp(c, 2), Ui.dp(c, 8), Ui.dp(c, 2));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, -2);
            blp.bottomMargin = Ui.dp(c, 4);
            col.addView(badge, blp);
            title = Ui.ellipsize(Ui.text(c, "", 14, Ui.TEXT, false), 2);
            col.addView(title);
            LinearLayout pr = new LinearLayout(c);
            pr.setGravity(Gravity.CENTER_VERTICAL);
            pr.setPadding(0, Ui.dp(c, 4), 0, 0);
            price = Ui.text(c, "", 18, Ui.PRIMARY, true);
            pr.addView(price);
            old = Ui.text(c, "", 12, Ui.MUTED, false);
            Ui.strike(old);
            old.setPadding(Ui.dp(c, 8), 0, 0, 0);
            pr.addView(old);
            badge2 = Ui.chip(c, "", Color.WHITE, Ui.RED);
            badge2.setTextSize(10);
            badge2.setPadding(Ui.dp(c, 6), Ui.dp(c, 1), Ui.dp(c, 6), Ui.dp(c, 1));
            LinearLayout.LayoutParams b2 = new LinearLayout.LayoutParams(-2, -2);
            b2.leftMargin = Ui.dp(c, 6);
            pr.addView(badge2, b2);
            col.addView(pr);
            meta = Ui.ellipsize(Ui.text(c, "", 12, Ui.MUTED, false), 1);
            col.addView(meta);
            card.addView(col, Ui.lpWeight());

            bell = Ui.text(c, "🔕", 20, Ui.TEXT, false);
            bell.setGravity(Gravity.CENTER);
            bell.setBackground(Ui.pressable(c, Color.TRANSPARENT, 22));
            bell.setClickable(true);
            card.addView(bell, new LinearLayout.LayoutParams(Ui.dp(c, 44), Ui.dp(c, 44)));
        }
    }

    /* ======================= pagina Urmărite ======================= */

    private View buildTrackedPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Ui.BG);
        page.setClickable(true);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 6));
        trackedHeader = Ui.text(this, "", 13, Ui.MUTED, false);
        head.addView(trackedHeader, Ui.lpWeight());
        TextView check = Ui.chip(this, "↻ Verifică acum", Ui.PRIMARY, Color.parseColor("#E3ECFA"));
        check.setClickable(true);
        check.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                checkNow();
            }
        });
        head.addView(check);
        page.addView(head);

        FrameLayout area = new FrameLayout(this);
        ListView list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(0);
        trackedAdapter = new TrackedAdapter();
        list.setAdapter(trackedAdapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                showOffers(tracked.get(position));
            }
        });
        list.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id) {
                productMenu(tracked.get(position));
                return true;
            }
        });
        area.addView(list);
        TextView empty = Ui.text(this, "Nu urmărești încă niciun produs.\n\nCaută un produs și apasă 🔕 lângă o ofertă sau „Urmărește prețul” pe pagina produsului. Te anunț când se ieftinește.",
                15, Ui.MUTED, false);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(Ui.dp(this, 32), 0, Ui.dp(this, 32), Ui.dp(this, 60));
        area.addView(empty, new FrameLayout.LayoutParams(-1, -1));
        list.setEmptyView(empty);
        page.addView(area, new LinearLayout.LayoutParams(-1, 0, 1f));
        return page;
    }

    private String nowStoreName;

    /** Cel mai mic preț de acum: din ofertele comparate sau de la magazinul produsului. */
    private double[] bestOfferNow(Product p) {
        double best = p.currentPrice;
        nowStoreName = p.currentPrice > 0 ? Store.nameForHost(p.store) : null;
        if (p.offersJson != null) {
            try {
                JSONArray a = new JSONArray(p.offersJson);
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i);
                    if (o.optBoolean("from")) continue;
                    double v = o.optDouble("price", -1);
                    if (v > 0 && (best <= 0 || v < best)) {
                        best = v;
                        nowStoreName = o.optString("store");
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return new double[]{best};
    }

    /** Ofertele pe magazine pentru un produs urmărit. */
    private void showOffers(final Product p) {
        final List<String> labels = new ArrayList<>();
        final List<String> urls = new ArrayList<>();
        final List<Double> prices = new ArrayList<>();
        labels.add("🏬 " + Store.nameForHost(p.store) + " (magazinul tău): "
                + (p.currentPrice > 0 ? Notifier.money(p.currentPrice, p.currency) : "—"));
        urls.add(p.url);
        prices.add(p.currentPrice);
        if (p.offersJson != null) {
            try {
                JSONArray a = new JSONArray(p.offersJson);
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i);
                    String u = o.optString("url");
                    if (ProductActivity.clean(u).equals(p.url)) continue;
                    labels.add((o.optBoolean("from") ? "🔎 " : "🏬 ") + o.optString("store") + ": "
                            + (o.optBoolean("from") ? "de la " : "") + Notifier.money(o.optDouble("price"), p.currency));
                    urls.add(u);
                    prices.add(o.optDouble("price"));
                }
            } catch (Exception ignored) {
            }
        }
        StringBuilder head = new StringBuilder();
        if (p.bestPrice > 0) {
            head.append("⭐ Cel mai mic preț găsit vreodată: ").append(Notifier.money(p.bestPrice, p.currency))
                    .append(" la ").append(Store.nameForHost(p.bestStore != null ? p.bestStore : p.store));
            if (p.bestAt > 0) head.append(", pe ").append(android.text.format.DateFormat.format("d MMM yyyy", p.bestAt));
        }
        if (p.offersAt > 0) {
            head.append("\nOferte comparate ").append(DateUtils.getRelativeTimeSpanString(p.offersAt,
                    System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)).append(". Apasă pe una ca s-o deschizi.");
        } else {
            head.append("\nCompar prețul în toate magazinele la următoarea verificare (sau apasă „Verifică acum”).");
        }
        // titlul dialogului poartă rezumatul; lista e ordonată cum a venit (de la cel mai mic)
        TextView t = Ui.text(this, Notifier.shortTitle(p.title, 90) + "\n\n" + head, 14, Ui.TEXT, false);
        t.setPadding(Ui.dp(this, 22), Ui.dp(this, 18), Ui.dp(this, 22), Ui.dp(this, 6));
        new AlertDialog.Builder(this)
                .setCustomTitle(t)
                .setItems(labels.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        openUrl(urls.get(which), p.title, prices.get(which), p.imageUrl);
                    }
                })
                .setNeutralButton("Mai multe", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        productMenu(p);
                    }
                })
                .setPositiveButton("Închide", null)
                .show();
    }

    private void refreshTracked() {
        tracked.clear();
        tracked.addAll(ProductStore.load(this));
        if (trackedAdapter != null) trackedAdapter.notifyDataSetChanged();
        if (trackedHeader != null) {
            long last = 0;
            for (Product p : tracked) last = Math.max(last, p.lastChecked);
            trackedHeader.setText(tracked.isEmpty() ? "" : tracked.size() + " produse · verific la "
                    + PriceCheckJobService.getIntervalHours(this) + " ore"
                    + (last > 0 ? " · ultima: " + DateUtils.getRelativeTimeSpanString(last, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS) : ""));
        }
    }

    private void checkNow() {
        if (checking) return;
        if (tracked.isEmpty()) {
            Toast.makeText(this, "Nu urmărești încă niciun produs.", Toast.LENGTH_SHORT).show();
            return;
        }
        checking = true;
        trackedHeader.setText("Verific " + tracked.size() + " produse…");
        Executors.newSingleThreadExecutor().execute(new Runnable() {
            @Override
            public void run() {
                final int drops = PriceChecker.checkAll(getApplicationContext());
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        checking = false;
                        refreshTracked();
                        Toast.makeText(MainActivity.this, drops == 0 ? "Gata. Niciun preț nu a scăzut acum."
                                : "Gata. " + drops + " produse s-au ieftinit!", Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
    }

    private void productMenu(final Product p) {
        new AlertDialog.Builder(this)
                .setTitle(Notifier.shortTitle(p.title, 70))
                .setItems(new String[]{"Deschide", "Setează prețul dorit", "Istoric preț", "Raport de siguranță", "Nu mai urmări"},
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int which) {
                                switch (which) {
                                    case 0:
                                        openUrl(p.url, p.title, p.currentPrice, p.imageUrl);
                                        break;
                                    case 1:
                                        setTarget(p);
                                        break;
                                    case 2:
                                        showHistory(p);
                                        break;
                                    case 3:
                                        new AlertDialog.Builder(MainActivity.this)
                                                .setTitle(SafetyChecker.emojiFor(p.safetyLevel) + " " + SafetyChecker.labelFor(p.safetyLevel))
                                                .setMessage(p.store + "\n\n" + (p.safetySummary != null ? p.safetySummary
                                                        : "Deschide produsul ca să verific magazinul."))
                                                .setPositiveButton("OK", null).show();
                                        break;
                                    case 4:
                                        ProductStore.delete(MainActivity.this, p.id);
                                        refreshTracked();
                                        break;
                                }
                            }
                        })
                .show();
    }

    private void setTarget(final Product p) {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        if (p.targetPrice > 0) input.setText(String.valueOf((int) p.targetPrice));
        input.setHint("lei");
        FrameLayout wrap = new FrameLayout(this);
        wrap.setPadding(Ui.dp(this, 20), Ui.dp(this, 8), Ui.dp(this, 20), 0);
        wrap.addView(input);
        new AlertDialog.Builder(this)
                .setTitle("Anunță-mă când ajunge sub")
                .setView(wrap)
                .setNeutralButton("Fără țintă", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        p.targetPrice = -1;
                        ProductStore.upsert(MainActivity.this, p);
                        refreshTracked();
                    }
                })
                .setPositiveButton("Salvează", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        double v = PriceParser.parseNumber(input.getText().toString());
                        p.targetPrice = v > 0 ? v : -1;
                        ProductStore.upsert(MainActivity.this, p);
                        refreshTracked();
                    }
                })
                .show();
    }

    private void showHistory(Product p) {
        StringBuilder sb = new StringBuilder();
        for (int i = p.history.size() - 1; i >= 0; i--) {
            double[] h = p.history.get(i);
            sb.append(DateUtils.formatDateTime(this, (long) h[0],
                    DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_ABBREV_MONTH))
                    .append("   ").append(Notifier.money(h[1], p.currency)).append('\n');
        }
        new AlertDialog.Builder(this)
                .setTitle("Istoric preț")
                .setMessage(sb.length() == 0 ? "Încă nu există." : "Cel mai mic preț văzut: "
                        + Notifier.money(p.lowestPrice, p.currency) + "\n\n" + sb.toString().trim())
                .setPositiveButton("OK", null)
                .show();
    }

    private class TrackedAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return tracked.size();
        }

        @Override
        public Object getItem(int i) {
            return tracked.get(i);
        }

        @Override
        public long getItemId(int i) {
            return i;
        }

        @Override
        public View getView(int i, View convert, ViewGroup parent) {
            Holder h = convert != null ? (Holder) convert.getTag() : new Holder(MainActivity.this);
            final Product p = tracked.get(i);
            ImageLoader.load(h.img, p.imageUrl);
            h.title.setText(p.title);
            double[] now = bestOfferNow(p);
            String nowStore = nowStoreName;
            h.price.setText(now[0] > 0 ? Notifier.money(now[0], p.currency) : "—");
            h.old.setVisibility(View.VISIBLE);
            Ui.unstrike(h.old);
            h.old.setText(nowStore != null ? "acum la " + nowStore : "");
            h.badge.setVisibility(View.GONE);
            if (p.initialPrice > 0 && now[0] > 0 && Math.abs(now[0] - p.initialPrice) >= 1) {
                double diff = now[0] - p.initialPrice;
                int pct = (int) Math.round(Math.abs(diff) * 100 / p.initialPrice);
                h.badge2.setVisibility(View.VISIBLE);
                h.badge2.setText((diff < 0 ? "▼ " : "▲ ") + pct + "%");
                h.badge2.setBackground(Ui.round(MainActivity.this, diff < 0 ? Ui.GREEN : Ui.RED, 14));
            } else {
                h.badge2.setVisibility(View.GONE);
            }
            StringBuilder meta = new StringBuilder();
            if (p.bestPrice > 0) {
                meta.append("⭐ Minim: ").append(Notifier.money(p.bestPrice, p.currency))
                        .append(" la ").append(Store.nameForHost(p.bestStore != null ? p.bestStore : p.store));
                if (p.bestAt > 0) meta.append(", ").append(android.text.format.DateFormat.format("d MMM", p.bestAt));
            }
            if (p.targetPrice > 0) meta.append(" · țintă ").append(Notifier.money(p.targetPrice, p.currency));
            if (p.lastError != null && nowStore == null) meta.append(" · ⚠ ").append(p.lastError);
            h.meta.setText(meta);
            h.meta.setMaxLines(2);
            h.meta.setTextColor(Ui.MUTED);
            h.bell.setText("⋮");
            h.bell.setAlpha(1f);
            h.bell.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    productMenu(p);
                }
            });
            return h.root;
        }
    }

    /* ======================= meniu și setări ======================= */

    private void showMainMenu(View anchor) {
        PopupMenu m = new PopupMenu(this, anchor);
        m.getMenu().add(0, 1, 0, "Magazine în care caut");
        m.getMenu().add(0, 2, 1, "Cât de des verific prețurile");
        m.getMenu().add(0, 3, 2, "Cum funcționează");
        m.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            @Override
            public boolean onMenuItemClick(android.view.MenuItem item) {
                if (item.getItemId() == 1) chooseStores();
                else if (item.getItemId() == 2) chooseInterval();
                else showAbout();
                return true;
            }
        });
        m.show();
    }

    private void chooseStores() {
        final List<Store> all = Store.unique();
        String[] names = new String[all.size()];
        final boolean[] on = new boolean[all.size()];
        for (int i = 0; i < all.size(); i++) {
            names[i] = all.get(i).name + "  (" + (all.get(i).aggregator ? "comparator" : Store.categoryLabel(all.get(i).category)) + ")";
            on[i] = Store.isEnabled(this, all.get(i));
        }
        new AlertDialog.Builder(this)
                .setTitle("Magazine în care caut")
                .setMultiChoiceItems(names, on, new DialogInterface.OnMultiChoiceClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which, boolean isChecked) {
                        on[which] = isChecked;
                    }
                })
                .setPositiveButton("Salvează", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        for (int i = 0; i < all.size(); i++) Store.setEnabled(MainActivity.this, all.get(i), on[i]);
                    }
                })
                .setNegativeButton("Anulează", null)
                .show();
    }

    private void chooseInterval() {
        final int[] hours = {1, 2, 4, 8, 12, 24};
        String[] labels = {"La fiecare oră", "La 2 ore", "La 4 ore", "La 8 ore", "La 12 ore", "O dată pe zi"};
        int current = PriceCheckJobService.getIntervalHours(this);
        int sel = 2;
        for (int i = 0; i < hours.length; i++) if (hours[i] == current) sel = i;
        new AlertDialog.Builder(this)
                .setTitle("Cât de des verific prețurile")
                .setSingleChoiceItems(labels, sel, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        PriceCheckJobService.setIntervalHours(MainActivity.this, hours[which]);
                        refreshTracked();
                        d.dismiss();
                    }
                })
                .show();
    }

    private void showAbout() {
        new AlertDialog.Builder(this)
                .setTitle("Cum funcționează")
                .setMessage("• Caută: scrii produsul; recunosc domeniul (auto, băuturi, cosmetice etc.) și caut în paralel în magazinele de profil, în cele mari și în comparatoare (Compari.ro, Google Shopping), apoi ordonez ofertele după preț. Accesoriile sunt ascunse; le poți afișa.\n\n"
                        + "• 🟢 magazin cunoscut · 🟡 necunoscut, verifică înainte · 🔴 semne de risc (domeniu nou, nume care imită alt magazin). Raportul complet apare când deschizi oferta.\n\n"
                        + "• Apasă pe o ofertă ca s-o deschizi aici, în aplicație. Jos vezi prețul și dacă magazinul e sigur.\n\n"
                        + "• 🔕 / Urmărește prețul: verific periodic produsul în TOATE magazinele și țin minte cel mai mic preț găsit vreodată, cu magazinul și data. Te anunț când apare un minim nou sau când ajunge la prețul dorit.\n\n"
                        + "• În Urmărite, apasă pe un produs ca să vezi ofertele pe magazine.\n\n"
                        + "• Siguranța: HTTPS, vechimea domeniului, CUI și Reg. Com., trimiterea la ANPC și SOL, politica de retur, nume care imită magazine cunoscute. Nu e o garanție. Pe eMAG, verifică și cine vinde efectiv (eMAG sau un partener).\n\n"
                        + "• Dacă un magazin arată „⚠ verificare”, apasă pe el și treci o dată de verificarea anti-robot.\n\n"
                        + "• Pe Motorola: Setări → Aplicații → Preț Alert → Baterie → Fără restricții, ca verificările din fundal să ruleze.\n\n"
                        + "• Totul rămâne pe telefon. Nu ai nevoie de cont.")
                .setPositiveButton("OK", null)
                .show();
    }

    private void hideKeyboard() {
        InputMethodManager imm = getSystemService(InputMethodManager.class);
        if (imm != null && searchBox != null) imm.hideSoftInputFromWindow(searchBox.getWindowToken(), 0);
        if (searchBox != null) searchBox.clearFocus();
    }

    @Override
    public void onBackPressed() {
        if (trackedPage.getVisibility() == View.VISIBLE) {
            selectTab(0);
        } else if (query != null) {
            cancelSearch();
            query = null;
            rawResults.clear();
            shown.clear();
            resultsAdapter.notifyDataSetChanged();
            statusScroll.setVisibility(View.GONE);
            accessoryToggle.setVisibility(View.GONE);
            summary.setText("");
            searchBox.setText("");
            intro.setVisibility(View.VISIBLE);
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        cancelSearch();
        for (WebView w : workers) w.destroy();
        super.onDestroy();
    }
}
