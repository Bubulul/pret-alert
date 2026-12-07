package ro.pretalert;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;

/** Salvează lista de produse pe telefon (nimic nu pleacă pe vreun server). */
public final class ProductStore {
    private static final String PREFS = "products";
    private static final String KEY = "list";
    private static final Object LOCK = new Object();

    private ProductStore() {}

    public static List<Product> load(Context ctx) {
        synchronized (LOCK) {
            List<Product> out = new ArrayList<>();
            String raw = prefs(ctx).getString(KEY, "[]");
            try {
                JSONArray a = new JSONArray(raw);
                for (int i = 0; i < a.length(); i++) {
                    out.add(Product.fromJson(a.getJSONObject(i)));
                }
            } catch (JSONException ignored) {
            }
            return out;
        }
    }

    public static void save(Context ctx, List<Product> list) {
        synchronized (LOCK) {
            JSONArray a = new JSONArray();
            try {
                for (Product p : list) a.put(p.toJson());
            } catch (JSONException e) {
                return;
            }
            prefs(ctx).edit().putString(KEY, a.toString()).apply();
        }
    }

    /** Adaugă sau înlocuiește (după id). */
    public static void upsert(Context ctx, Product p) {
        synchronized (LOCK) {
            List<Product> list = load(ctx);
            boolean replaced = false;
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i).id.equals(p.id)) {
                    list.set(i, p);
                    replaced = true;
                    break;
                }
            }
            if (!replaced) list.add(0, p);
            save(ctx, list);
        }
    }

    /**
     * Salvează rezultatul unei verificări doar dacă produsul mai există
     * (poate fi șters între timp) și păstrează prețul țintă setat între timp.
     */
    public static void updateChecked(Context ctx, Product p) {
        synchronized (LOCK) {
            List<Product> list = load(ctx);
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i).id.equals(p.id)) {
                    p.targetPrice = list.get(i).targetPrice;
                    list.set(i, p);
                    save(ctx, list);
                    return;
                }
            }
        }
    }

    public static void delete(Context ctx, String id) {
        synchronized (LOCK) {
            List<Product> list = load(ctx);
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i).id.equals(id)) {
                    list.remove(i);
                    break;
                }
            }
            save(ctx, list);
        }
    }

    public static Product findByUrl(Context ctx, String url) {
        for (Product p : load(ctx)) {
            if (p.url.equals(url)) return p;
        }
        return null;
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
