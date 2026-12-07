package ro.pretalert;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Un produs urmărit. */
public class Product {
    public String id;
    public String url;
    public String title;
    public String store;          // domeniul, ex. emag.ro
    public String currency = "RON";
    public String imageUrl;
    public double oldPrice = -1;   // preț tăiat afișat de magazin

    public double currentPrice = -1;
    public double initialPrice = -1;
    public double lowestPrice = -1;
    public double targetPrice = -1; // -1 = fără țintă

    public long addedAt;
    public long lastChecked;
    public String lastError;

    public String safetyLevel;    // SafetyChecker.LEVEL_*
    public String safetySummary;

    /** Ultimele prețuri citite (timestamp, preț), cel mult 60. */
    public List<double[]> history = new ArrayList<>();

    public void recordPrice(double price, long when) {
        if (initialPrice < 0) initialPrice = price;
        if (lowestPrice < 0 || price < lowestPrice) lowestPrice = price;
        currentPrice = price;
        lastChecked = when;
        lastError = null;
        if (history.isEmpty() || history.get(history.size() - 1)[1] != price) {
            history.add(new double[]{when, price});
            while (history.size() > 60) history.remove(0);
        }
    }

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("url", url);
        o.put("title", title);
        o.put("store", store);
        o.put("currency", currency);
        o.put("imageUrl", imageUrl);
        o.put("oldPrice", oldPrice);
        o.put("currentPrice", currentPrice);
        o.put("initialPrice", initialPrice);
        o.put("lowestPrice", lowestPrice);
        o.put("targetPrice", targetPrice);
        o.put("addedAt", addedAt);
        o.put("lastChecked", lastChecked);
        o.put("lastError", lastError);
        o.put("safetyLevel", safetyLevel);
        o.put("safetySummary", safetySummary);
        JSONArray h = new JSONArray();
        for (double[] p : history) {
            JSONArray e = new JSONArray();
            e.put((long) p[0]);
            e.put(p[1]);
            h.put(e);
        }
        o.put("history", h);
        return o;
    }

    public static Product fromJson(JSONObject o) {
        Product p = new Product();
        p.id = o.optString("id");
        p.url = o.optString("url");
        p.title = o.optString("title");
        p.store = o.optString("store");
        p.currency = o.optString("currency", "RON");
        p.imageUrl = o.isNull("imageUrl") ? null : o.optString("imageUrl", null);
        p.oldPrice = o.optDouble("oldPrice", -1);
        p.currentPrice = o.optDouble("currentPrice", -1);
        p.initialPrice = o.optDouble("initialPrice", -1);
        p.lowestPrice = o.optDouble("lowestPrice", -1);
        p.targetPrice = o.optDouble("targetPrice", -1);
        p.addedAt = o.optLong("addedAt");
        p.lastChecked = o.optLong("lastChecked");
        p.lastError = o.isNull("lastError") ? null : o.optString("lastError", null);
        p.safetyLevel = o.isNull("safetyLevel") ? null : o.optString("safetyLevel", null);
        p.safetySummary = o.isNull("safetySummary") ? null : o.optString("safetySummary", null);
        JSONArray h = o.optJSONArray("history");
        if (h != null) {
            for (int i = 0; i < h.length(); i++) {
                JSONArray e = h.optJSONArray(i);
                if (e != null && e.length() == 2) {
                    p.history.add(new double[]{e.optLong(0), e.optDouble(1)});
                }
            }
        }
        return p;
    }
}
