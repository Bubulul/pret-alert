package ro.pretalert;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Găsește numele și prețul produsului într-o pagină HTML.
 * Ordinea: date structurate (JSON-LD schema.org) → etichete meta → reguli
 * specifice unor magazine. Nu ghicește prețuri din text liber, ca să nu
 * trimită alerte false.
 */
public final class PriceParser {

    public static class Result {
        public String title;
        public double price = -1;
        public String currency = "RON";
        public String method;      // de unde a fost luat prețul
        public Boolean inStock;    // null = necunoscut
    }

    private static final Pattern LD_JSON = Pattern.compile(
            "<script[^>]*type=[\"']application/ld\\+json[\"'][^>]*>(.*?)</script>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private PriceParser() {}

    public static Result parse(String html, String url) {
        Result r = new Result();
        if (html == null) return r;

        // 1. JSON-LD
        Matcher m = LD_JSON.matcher(html);
        while (m.find() && r.price < 0) {
            String json = m.group(1).trim();
            try {
                Object root = json.startsWith("[") ? new JSONArray(json) : new JSONObject(json);
                findProduct(root, r, 0);
            } catch (Exception ignored) {
                // JSON stricat pe unele site-uri; trecem mai departe
            }
        }
        if (r.price >= 0) r.method = "date structurate";

        // 2. Etichete meta
        if (r.price < 0) {
            String v = meta(html, "product:price:amount");
            if (v == null) v = meta(html, "og:price:amount");
            if (v == null) v = itemprop(html, "price");
            if (v != null) {
                double d = parseNumber(v);
                if (d > 0) {
                    r.price = d;
                    r.method = "etichete meta";
                    String cur = meta(html, "product:price:currency");
                    if (cur == null) cur = itemprop(html, "priceCurrency");
                    if (cur != null) r.currency = cur;
                }
            }
        }

        // 3. Reguli pe magazin
        if (r.price < 0) {
            String host = WebFetcher.hostOf(url);
            if (host.endsWith("emag.ro")) {
                Matcher e = Pattern.compile(
                        "class=\"product-new-price[^\"]*\"[^>]*>\\s*([\\d.]+)\\s*<sup>\\s*(\\d+)\\s*</sup>")
                        .matcher(html);
                if (e.find()) {
                    r.price = parseNumber(e.group(1)) + Integer.parseInt(e.group(2)) / 100.0;
                    r.method = "pagina eMAG";
                }
            }
        }

        if (r.title == null || r.title.isEmpty()) {
            String t = meta(html, "og:title");
            if (t == null) {
                Matcher tm = Pattern.compile("<title[^>]*>(.*?)</title>",
                        Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(html);
                if (tm.find()) t = tm.group(1);
            }
            r.title = t == null ? null : decode(t).trim();
        }
        if ("LEI".equalsIgnoreCase(r.currency) || "RON".equalsIgnoreCase(r.currency)) r.currency = "RON";
        return r;
    }

    private static void findProduct(Object node, Result r, int depth) {
        if (depth > 8 || r.price >= 0 || node == null) return;
        if (node instanceof JSONArray) {
            JSONArray a = (JSONArray) node;
            for (int i = 0; i < a.length(); i++) findProduct(a.opt(i), r, depth + 1);
            return;
        }
        if (!(node instanceof JSONObject)) return;
        JSONObject o = (JSONObject) node;

        if (isType(o, "Product") || isType(o, "ProductGroup")) {
            Object offers = o.opt("offers");
            double[] best = {-1};
            String[] cur = {null};
            Boolean[] stock = {null};
            collectOffers(offers, best, cur, stock, 0);
            if (best[0] > 0) {
                r.price = best[0];
                if (cur[0] != null) r.currency = cur[0];
                r.inStock = stock[0];
                String name = o.optString("name", null);
                if (name != null && !name.isEmpty()) r.title = decode(name);
                return;
            }
        }
        if (o.has("@graph")) findProduct(o.opt("@graph"), r, depth + 1);
        if (o.has("mainEntity")) findProduct(o.opt("mainEntity"), r, depth + 1);
        if (o.has("hasVariant")) findProduct(o.opt("hasVariant"), r, depth + 1);
    }

    /** Ia cel mai mic preț dintre oferte (sau lowPrice dintr-un AggregateOffer). */
    private static void collectOffers(Object offers, double[] best, String[] cur, Boolean[] stock, int depth) {
        if (offers == null || depth > 4) return;
        if (offers instanceof JSONArray) {
            JSONArray a = (JSONArray) offers;
            for (int i = 0; i < a.length(); i++) collectOffers(a.opt(i), best, cur, stock, depth + 1);
            return;
        }
        if (!(offers instanceof JSONObject)) return;
        JSONObject o = (JSONObject) offers;
        double p = jsonNumber(o.opt("price"));
        if (p <= 0) p = jsonNumber(o.opt("lowPrice"));
        if (p <= 0) {
            JSONObject spec = o.optJSONObject("priceSpecification");
            if (spec != null) p = jsonNumber(spec.opt("price"));
        }
        if (p > 0 && (best[0] < 0 || p < best[0])) {
            best[0] = p;
            String c = o.optString("priceCurrency", null);
            if (c != null && !c.isEmpty()) cur[0] = c;
            String av = o.optString("availability", "");
            if (!av.isEmpty()) stock[0] = av.contains("InStock") || av.contains("LimitedAvailability");
        }
        if (o.has("offers")) collectOffers(o.opt("offers"), best, cur, stock, depth + 1);
    }

    private static boolean isType(JSONObject o, String type) {
        Object t = o.opt("@type");
        if (t instanceof String) return type.equalsIgnoreCase((String) t);
        if (t instanceof JSONArray) {
            JSONArray a = (JSONArray) t;
            for (int i = 0; i < a.length(); i++) if (type.equalsIgnoreCase(a.optString(i))) return true;
        }
        return false;
    }

    /** În JSON-LD prețul e în format standard: 1299.99 */
    private static double jsonNumber(Object v) {
        if (v instanceof Number) return ((Number) v).doubleValue();
        if (v instanceof String) {
            String s = ((String) v).trim();
            if (s.matches("\\d+(\\.\\d+)?")) return Double.parseDouble(s);
            return parseNumber(s);
        }
        return -1;
    }

    /**
     * Citește un preț scris românește sau englezește:
     * "1.299,99" → 1299.99, "1,299.99" → 1299.99, "1.299" → 1299, "12,5" → 12.5
     */
    public static double parseNumber(String raw) {
        if (raw == null) return -1;
        String s = raw.replaceAll("[^0-9.,]", "");
        if (s.isEmpty()) return -1;
        int lastDot = s.lastIndexOf('.');
        int lastComma = s.lastIndexOf(',');
        int sep = Math.max(lastDot, lastComma);
        String intPart;
        String decPart = "";
        if (sep < 0) {
            intPart = s;
        } else {
            boolean both = lastDot >= 0 && lastComma >= 0;
            int digitsAfter = s.length() - sep - 1;
            if (both || digitsAfter != 3) {
                intPart = s.substring(0, sep);
                decPart = s.substring(sep + 1);
            } else {
                intPart = s; // separator de mii: "1.299"
            }
        }
        intPart = intPart.replaceAll("[.,]", "");
        if (intPart.isEmpty()) intPart = "0";
        try {
            return Double.parseDouble(intPart + (decPart.isEmpty() ? "" : "." + decPart));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static String meta(String html, String prop) {
        String q = Pattern.quote(prop);
        Matcher m = Pattern.compile("<meta[^>]+(?:property|name)=[\"']" + q
                + "[\"'][^>]*content=[\"']([^\"']*)[\"']", Pattern.CASE_INSENSITIVE).matcher(html);
        if (m.find()) return m.group(1);
        m = Pattern.compile("<meta[^>]+content=[\"']([^\"']*)[\"'][^>]*(?:property|name)=[\"']" + q
                + "[\"']", Pattern.CASE_INSENSITIVE).matcher(html);
        return m.find() ? m.group(1) : null;
    }

    private static String itemprop(String html, String prop) {
        Matcher m = Pattern.compile("itemprop=[\"']" + Pattern.quote(prop)
                + "[\"'][^>]*content=[\"']([^\"']*)[\"']", Pattern.CASE_INSENSITIVE).matcher(html);
        if (m.find()) return m.group(1);
        m = Pattern.compile("content=[\"']([^\"']*)[\"'][^>]*itemprop=[\"']" + Pattern.quote(prop)
                + "[\"']", Pattern.CASE_INSENSITIVE).matcher(html);
        return m.find() ? m.group(1) : null;
    }

    static String decode(String s) {
        return s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
                .replace("&#039;", "'").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&nbsp;", " ").replaceAll("\\s+", " ");
    }
}
