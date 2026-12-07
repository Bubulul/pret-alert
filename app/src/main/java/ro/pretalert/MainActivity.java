package ro.pretalert;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int MENU_ADD = 1, MENU_CHECK = 2, MENU_INTERVAL = 3, MENU_ABOUT = 4;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<Product> items = new ArrayList<>();
    private Adapter adapter;
    private TextView empty;
    private boolean checking;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        FrameLayout root = new FrameLayout(this);
        ListView list = new ListView(this);
        list.setDividerHeight(1);
        adapter = new Adapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                showProductMenu(items.get(position));
            }
        });
        root.addView(list);

        empty = new TextView(this);
        empty.setText("Niciun produs urmărit încă.\n\n"
                + "Cum adaugi unul:\n"
                + "1. Deschide produsul în browser sau în aplicația magazinului (eMAG, Altex, Flanco etc.)\n"
                + "2. Apasă „Distribuie”\n"
                + "3. Alege „Urmărește prețul”\n\n"
                + "Sau copiază linkul și apasă ＋ sus.");
        empty.setTextSize(16);
        empty.setGravity(Gravity.CENTER_VERTICAL);
        int pad = dp(28);
        empty.setPadding(pad, pad, pad, pad);
        root.addView(empty);
        list.setEmptyView(empty);

        setContentView(root);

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
        refresh();
    }

    private void refresh() {
        items.clear();
        items.addAll(ProductStore.load(this));
        adapter.notifyDataSetChanged();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(0, MENU_ADD, 0, "＋ Adaugă").setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        menu.add(0, MENU_CHECK, 1, "Verifică acum").setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        menu.add(0, MENU_INTERVAL, 2, "Cât de des verific");
        menu.add(0, MENU_ABOUT, 3, "Cum funcționează");
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case MENU_ADD:
                askForLink();
                return true;
            case MENU_CHECK:
                checkNow();
                return true;
            case MENU_INTERVAL:
                chooseInterval();
                return true;
            case MENU_ABOUT:
                showAbout();
                return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void askForLink() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        input.setHint("https://www.emag.ro/…");
        ClipboardManager cm = getSystemService(ClipboardManager.class);
        if (cm != null && cm.hasPrimaryClip()) {
            ClipData clip = cm.getPrimaryClip();
            if (clip != null && clip.getItemCount() > 0) {
                CharSequence t = clip.getItemAt(0).coerceToText(this);
                if (t != null && t.toString().contains("http")) input.setText(t);
            }
        }
        FrameLayout wrap = new FrameLayout(this);
        wrap.setPadding(dp(20), dp(8), dp(20), 0);
        wrap.addView(input);
        new AlertDialog.Builder(this)
                .setTitle("Linkul produsului")
                .setView(wrap)
                .setNegativeButton("Anulează", null)
                .setPositiveButton("Continuă", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        Intent i = new Intent(MainActivity.this, AddProductActivity.class);
                        i.putExtra(AddProductActivity.EXTRA_URL, input.getText().toString());
                        startActivity(i);
                    }
                })
                .show();
    }

    private void checkNow() {
        if (checking) return;
        if (items.isEmpty()) {
            Toast.makeText(this, "Adaugă întâi un produs.", Toast.LENGTH_SHORT).show();
            return;
        }
        checking = true;
        Toast.makeText(this, "Verific " + items.size() + " produse…", Toast.LENGTH_SHORT).show();
        Executors.newSingleThreadExecutor().execute(new Runnable() {
            @Override
            public void run() {
                final int drops = PriceChecker.checkAll(getApplicationContext());
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        checking = false;
                        refresh();
                        Toast.makeText(MainActivity.this,
                                drops == 0 ? "Gata. Nicio scădere de preț acum." : "Gata. " + drops + " produse s-au ieftinit!",
                                Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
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
                        d.dismiss();
                    }
                })
                .show();
    }

    private void showAbout() {
        new AlertDialog.Builder(this)
                .setTitle("Cum funcționează")
                .setMessage("• Aplicația verifică singură prețurile în fundal, la intervalul ales, și îți trimite notificare când scad.\n\n"
                        + "• Totul rămâne pe telefonul tău; nu există cont și nici server.\n\n"
                        + "• Verificarea siguranței se uită după: HTTPS, vechimea domeniului, CUI și Reg. Com., trimiterea la ANPC și SOL, politica de retur, nume care imită magazine cunoscute. Nu e o garanție. La magazine necunoscute, plătește ramburs sau cu un card virtual.\n\n"
                        + "• Pe eMAG, verifică și cine vinde efectiv produsul (eMAG sau un partener din marketplace).\n\n"
                        + "• Dacă telefonul oprește aplicația în fundal, setează bateria pentru Preț Alert pe „Fără restricții”.")
                .setPositiveButton("OK", null)
                .show();
    }

    private void showProductMenu(final Product p) {
        String[] actions = {"Deschide în magazin", "Compară pe Compari.ro", "Setează prețul dorit",
                "Raport de siguranță", "Istoric preț", "Nu mai urmări"};
        new AlertDialog.Builder(this)
                .setTitle(Notifier.shortTitle(p.title, 70))
                .setItems(actions, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        switch (which) {
                            case 0:
                                open(p.url);
                                break;
                            case 1:
                                try {
                                    open("https://www.compari.ro/CategorySearch.php?st="
                                            + URLEncoder.encode(searchTerms(p.title), "UTF-8"));
                                } catch (Exception ignored) {
                                }
                                break;
                            case 2:
                                setTarget(p);
                                break;
                            case 3:
                                new AlertDialog.Builder(MainActivity.this)
                                        .setTitle(SafetyChecker.emojiFor(p.safetyLevel) + " " + SafetyChecker.labelFor(p.safetyLevel))
                                        .setMessage(p.store + "\n\n" + (p.safetySummary != null ? p.safetySummary : "—"))
                                        .setPositiveButton("OK", null).show();
                                break;
                            case 4:
                                showHistory(p);
                                break;
                            case 5:
                                ProductStore.delete(MainActivity.this, p.id);
                                refresh();
                                break;
                        }
                    }
                })
                .show();
    }

    /** Primele cuvinte din titlu, fără detalii de culoare/variantă. */
    private static String searchTerms(String title) {
        if (title == null) return "";
        String t = title.split("[,(|]")[0].trim();
        String[] w = t.split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(w.length, 7); i++) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(w[i]);
        }
        return sb.toString();
    }

    private void setTarget(final Product p) {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        if (p.targetPrice > 0) input.setText(String.valueOf((int) p.targetPrice));
        input.setHint("lei");
        FrameLayout wrap = new FrameLayout(this);
        wrap.setPadding(dp(20), dp(8), dp(20), 0);
        wrap.addView(input);
        new AlertDialog.Builder(this)
                .setTitle("Anunță-mă când ajunge sub")
                .setView(wrap)
                .setNeutralButton("Fără țintă", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        p.targetPrice = -1;
                        ProductStore.upsert(MainActivity.this, p);
                        refresh();
                    }
                })
                .setPositiveButton("Salvează", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        double v = PriceParser.parseNumber(input.getText().toString());
                        p.targetPrice = v > 0 ? v : -1;
                        ProductStore.upsert(MainActivity.this, p);
                        refresh();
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
                .setMessage(sb.length() == 0 ? "Încă nu există." : "Cel mai mic: "
                        + Notifier.money(p.lowestPrice, p.currency) + "\n\n" + sb.toString().trim())
                .setPositiveButton("OK", null)
                .show();
    }

    private void open(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(this, "Nu am putut deschide linkul.", Toast.LENGTH_SHORT).show();
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private class Adapter extends BaseAdapter {
        @Override
        public int getCount() {
            return items.size();
        }

        @Override
        public Object getItem(int i) {
            return items.get(i);
        }

        @Override
        public long getItemId(int i) {
            return i;
        }

        @Override
        public View getView(int i, View convert, ViewGroup parent) {
            Product p = items.get(i);
            LinearLayout row = new LinearLayout(MainActivity.this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(16), dp(12), dp(16), dp(12));

            TextView title = new TextView(MainActivity.this);
            title.setText(p.title);
            title.setTextSize(15);
            title.setMaxLines(2);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            row.addView(title);

            LinearLayout line = new LinearLayout(MainActivity.this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER_VERTICAL);
            TextView price = new TextView(MainActivity.this);
            price.setText(p.currentPrice > 0 ? Notifier.money(p.currentPrice, p.currency) : "—");
            price.setTextSize(20);
            price.setTypeface(Typeface.DEFAULT_BOLD);
            price.setTextColor(Color.parseColor("#1E5BB8"));
            line.addView(price);

            TextView change = new TextView(MainActivity.this);
            change.setTextSize(13);
            change.setPadding(dp(10), 0, 0, 0);
            if (p.initialPrice > 0 && p.currentPrice > 0 && p.currentPrice != p.initialPrice) {
                double diff = p.currentPrice - p.initialPrice;
                int pct = (int) Math.round(Math.abs(diff) * 100 / p.initialPrice);
                change.setText((diff < 0 ? "▼ " : "▲ ") + pct + "% față de când l-ai adăugat");
                change.setTextColor(Color.parseColor(diff < 0 ? "#2B8A3E" : "#C92A2A"));
            }
            line.addView(change);
            row.addView(line);

            StringBuilder meta = new StringBuilder();
            meta.append(SafetyChecker.emojiFor(p.safetyLevel)).append(' ').append(p.store);
            if (p.targetPrice > 0) meta.append("  ·  țintă ").append(Notifier.money(p.targetPrice, p.currency));
            if (p.lastChecked > 0) {
                meta.append("  ·  ").append(DateUtils.getRelativeTimeSpanString(p.lastChecked,
                        System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS));
            }
            TextView m = new TextView(MainActivity.this);
            m.setText(meta);
            m.setTextSize(12);
            m.setTextColor(Color.GRAY);
            row.addView(m);

            if (p.lastError != null) {
                TextView e = new TextView(MainActivity.this);
                e.setText("⚠ " + p.lastError);
                e.setTextSize(12);
                e.setTextColor(Color.parseColor("#C92A2A"));
                row.addView(e);
            }
            return row;
        }
    }
}
