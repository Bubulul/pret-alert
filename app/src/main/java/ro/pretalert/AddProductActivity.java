package ro.pretalert;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Se deschide când dai „Distribuie → Urmărește prețul” dintr-un browser sau
 * din aplicația unui magazin. Citește prețul, verifică siguranța site-ului
 * și îți propune să urmărești produsul.
 */
public class AddProductActivity extends Activity {
    public static final String EXTRA_URL = "url";

    private final Handler ui = new Handler(Looper.getMainLooper());
    private LinearLayout box;
    private TextView status;
    private ProgressBar progress;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("Urmărește prețul");

        ScrollView sv = new ScrollView(this);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        box.setPadding(pad, dp(8), pad, pad);
        sv.addView(box);
        setContentView(sv);

        progress = new ProgressBar(this);
        box.addView(progress);
        status = text("Citesc pagina produsului…", 15, false);
        status.setGravity(Gravity.CENTER_HORIZONTAL);
        box.addView(status);

        String url = extractUrl(getIntent());
        if (url == null) {
            showError("Nu am găsit niciun link în ce ai distribuit.");
            return;
        }
        final String finalUrl = url;
        Executors.newSingleThreadExecutor().execute(new Runnable() {
            @Override
            public void run() {
                load(finalUrl);
            }
        });
    }

    static String extractUrl(Intent intent) {
        if (intent == null) return null;
        String s = intent.getStringExtra(EXTRA_URL);
        if (s == null) s = intent.getStringExtra(Intent.EXTRA_TEXT);
        if (s == null) return null;
        Matcher m = Pattern.compile("https?://[^\\s\"'<>]+").matcher(s);
        if (!m.find()) return null;
        String u = m.group();
        // scoate parametrii de urmărire inutili
        u = u.replaceAll("[?&](utm_[a-z]+|fbclid|gclid|ref|ref_)=[^&#]*", "");
        if (u.contains("&") && !u.contains("?")) u = u.replaceFirst("&", "?");
        return u;
    }

    private void load(final String url) {
        WebFetcher.Page page = null;
        String error = null;
        if (url.startsWith("https://")) {
            try {
                page = WebFetcher.get(url);
            } catch (Exception e) {
                error = e.getMessage();
            }
        }
        final String finalUrl = page != null ? page.finalUrl : url;
        final PriceParser.Result parsed = page != null ? PriceParser.parse(page.html, finalUrl) : null;
        postStatus("Verific dacă site-ul e sigur…");
        final SafetyChecker.Report safety = SafetyChecker.check(finalUrl, page != null ? page.html : null);
        final String err = error;
        ui.post(new Runnable() {
            @Override
            public void run() {
                showResult(finalUrl, parsed, safety, err);
            }
        });
    }

    private void showResult(final String url, final PriceParser.Result parsed,
                            final SafetyChecker.Report safety, String fetchError) {
        if (isFinishing()) return;
        box.removeView(progress);
        box.removeView(status);

        String host = WebFetcher.hostOf(url);
        box.addView(text(host, 13, false));

        // Raportul de siguranță apare primul: e mai important decât prețul.
        box.addView(safetyCard(safety));

        if (parsed == null || parsed.price <= 0) {
            String msg = !url.startsWith("https://")
                    ? "Nu urmăresc site-uri fără HTTPS."
                    : fetchError != null
                    ? "Nu am putut deschide pagina: " + fetchError
                    : "Nu am găsit prețul pe această pagină. Asigură-te că ai distribuit pagina unui singur produs, nu o listă sau o căutare.";
            TextView t = text(msg, 15, false);
            t.setPadding(0, dp(16), 0, dp(8));
            box.addView(t);
            box.addView(button("Închide", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    finish();
                }
            }));
            return;
        }

        TextView title = text(parsed.title != null ? parsed.title : "Produs", 17, true);
        title.setPadding(0, dp(16), 0, dp(4));
        box.addView(title);
        TextView price = text(Notifier.money(parsed.price, parsed.currency), 26, true);
        price.setTextColor(Color.parseColor("#1E5BB8"));
        box.addView(price);
        if (Boolean.FALSE.equals(parsed.inStock)) {
            TextView s = text("Momentan indisponibil", 14, false);
            s.setTextColor(Color.parseColor("#C92A2A"));
            box.addView(s);
        }

        final Product existing = ProductStore.findByUrl(this, url);

        TextView lbl = text("Anunță-mă și când ajunge sub (opțional, lei):", 14, false);
        lbl.setPadding(0, dp(16), 0, 0);
        box.addView(lbl);
        final EditText target = new EditText(this);
        target.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        target.setHint("ex. " + (int) Math.floor(parsed.price * 0.9));
        if (existing != null && existing.targetPrice > 0) {
            target.setText(String.valueOf((int) existing.targetPrice));
        }
        box.addView(target);

        TextView note = text("Primești notificare la orice scădere de preț, nu doar la ținta asta.", 12, false);
        note.setTextColor(Color.GRAY);
        box.addView(note);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.END);
        row.setPadding(0, dp(16), 0, 0);
        row.addView(button("Anulează", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        }));
        row.addView(button(existing != null ? "Actualizează" : "Urmărește", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Product p = existing != null ? existing : new Product();
                if (existing == null) {
                    p.id = UUID.randomUUID().toString();
                    p.url = url;
                    p.addedAt = System.currentTimeMillis();
                }
                p.title = parsed.title != null ? parsed.title : WebFetcher.hostOf(url);
                p.store = WebFetcher.hostOf(url);
                p.currency = parsed.currency;
                p.recordPrice(parsed.price, System.currentTimeMillis());
                p.safetyLevel = safety.level;
                p.safetySummary = safety.summary();
                String t = target.getText().toString().trim();
                p.targetPrice = t.isEmpty() ? -1 : PriceParser.parseNumber(t);
                ProductStore.upsert(AddProductActivity.this, p);
                PriceCheckJobService.schedule(AddProductActivity.this);
                Toast.makeText(AddProductActivity.this,
                        "Urmăresc prețul. Te anunț când scade.", Toast.LENGTH_LONG).show();
                setResult(RESULT_OK);
                finish();
            }
        }));
        box.addView(row);
    }

    private View safetyCard(SafetyChecker.Report r) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(12));
        String color = SafetyChecker.LEVEL_OK.equals(r.level) ? "#E6F4EA"
                : SafetyChecker.LEVEL_WARN.equals(r.level) ? "#FFF4DB" : "#FDE7E7";
        bg.setColor(Color.parseColor(color));
        card.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        card.setLayoutParams(lp);

        card.addView(text(SafetyChecker.emojiFor(r.level) + "  " + r.label()
                + "  (" + r.score + "/100)", 16, true));
        TextView details = text(r.summary(), 13, false);
        details.setPadding(0, dp(6), 0, 0);
        card.addView(details);
        return card;
    }

    private void postStatus(final String s) {
        ui.post(new Runnable() {
            @Override
            public void run() {
                status.setText(s);
            }
        });
    }

    private void showError(String msg) {
        box.removeView(progress);
        status.setText(msg);
        box.addView(button("Închide", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        }));
    }

    private TextView text(String s, int sp, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private Button button(String label, View.OnClickListener l) {
        Button b = new Button(this, null, android.R.attr.borderlessButtonStyle);
        b.setText(label);
        b.setOnClickListener(l);
        return b;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
