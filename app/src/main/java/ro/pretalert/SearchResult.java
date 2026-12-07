package ro.pretalert;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Un rezultat de căutare dintr-un magazin, plus regulile de filtrare și ordonare. */
public class SearchResult {
    public String title;
    public String url;
    public double price;
    public double oldPrice = -1;
    public String imageUrl;
    public Store store;
    /** Domeniul magazinului care vinde efectiv (la comparatoare poate fi altul decât sursa). */
    public String seller;
    public Boolean inStock;
    public boolean priceIsFrom;  // „de la X lei” (comparatoare)
    public boolean accessory;

    /** Cuvinte care, la începutul titlului, indică un accesoriu, nu produsul căutat. */
    private static final Set<String> ACCESSORY_WORDS = new HashSet<>(Arrays.asList(
            "husa", "huse", "folie", "folii", "cablu", "cabluri", "incarcator", "incarcatoare",
            "carcasa", "protectie", "suport", "adaptor", "curea", "bumper", "sticla", "stylus",
            "geanta", "rucsac", "toc", "skin", "sticker", "capac", "cover", "case", "lentila",
            "protector", "tempered", "acumulator", "baterie", "filtru", "filtre", "perie", "perii",
            "sac", "saci", "garnitura", "telecomanda", "kit"));

    public static String normalize(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s.toLowerCase(Locale.ROOT).replace("+", " plus "), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        return n.replaceAll("[^a-z0-9]+", " ").trim();
    }

    private static final Set<String> UNITS = new HashSet<>(Arrays.asList(
            "gb", "tb", "mb", "mah", "w", "hz", "inch", "inchi", "l", "ml", "kg", "cm", "mm", "v"));

    /** Cuvintele căutării; „128 GB” devine „128gb”. */
    static List<String> tokens(String q) {
        List<String> out = new ArrayList<>();
        for (String t : normalize(q).split(" ")) {
            if (t.isEmpty()) continue;
            if (UNITS.contains(t) && !out.isEmpty() && out.get(out.size() - 1).matches("\\d+")) {
                out.set(out.size() - 1, out.get(out.size() - 1) + t);
                continue;
            }
            if (t.length() >= 2 || t.matches("\\d")) out.add(t);
        }
        return out;
    }

    static boolean present(String token, String n, String compact) {
        if (token.matches("\\d+")) {
            // număr de model: „15” nu trebuie să se potrivească cu „150” sau „2015”
            return n.matches(".*(^|\\D)" + token + "(gb|tb|mah|w|hz|inch|\")?(\\D|$).*")
                    && !n.matches(".*\\d" + token + "(\\D|$).*") || n.contains(" " + token + " ");
        }
        if (token.matches(".*\\d.*")) return compact.contains(token);
        return n.contains(token) || compact.contains(token);
    }

    /** Numerele (model, capacitate) trebuie să apară toate; restul cuvintelor în proporție de 70%. */
    static boolean matches(List<String> qt, String title) {
        if (qt.isEmpty()) return true;
        String n = " " + normalize(title) + " ";
        String compact = n.replace(" ", "");
        int words = 0, wordHits = 0;
        for (String t : qt) {
            boolean p = present(t, n, compact);
            if (t.matches(".*\\d.*")) {
                if (!p) return false;
            } else {
                words++;
                if (p) wordHits++;
            }
        }
        if (words == 0) return true;
        double need = words <= 2 ? 1.0 : 0.7;
        return wordHits / (double) words + 1e-9 >= need;
    }

    /**
     * Păstrează rezultatele relevante, marchează accesoriile și ordonează după preț.
     * @param includeAccessories dacă false, accesoriile sunt scoase din listă
     */
    public static List<SearchResult> rank(List<SearchResult> all, String query, boolean includeAccessories) {
        List<String> qt = tokens(query);
        Set<String> queryWords = new HashSet<>(qt);
        List<SearchResult> kept = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (SearchResult r : all) {
            if (r.price <= 0 || r.title == null) continue;
            if (!matches(qt, r.title)) continue;
            String key = r.url.split("[?#]")[0];
            if (!seen.add(key)) continue;
            String first = normalize(r.title).split(" ")[0];
            r.accessory = ACCESSORY_WORDS.contains(first) && !queryWords.contains(first);
            if (!r.accessory) {
                // „pentru iPhone 15” / „compatibil cu” fără ca utilizatorul să ceară asta
                String nt = " " + normalize(r.title) + " ";
                if ((nt.contains(" pentru ") || nt.contains(" compatibil ")) && !queryWords.contains("pentru")) {
                    int idx = nt.indexOf(qt.isEmpty() ? " " : qt.get(0));
                    int p = Math.max(nt.indexOf(" pentru "), nt.indexOf(" compatibil "));
                    if (p >= 0 && idx > p) r.accessory = true;
                }
            }
            kept.add(r);
        }
        // Prețuri foarte mici față de restul sunt aproape sigur accesorii sau piese.
        List<Double> prices = new ArrayList<>();
        for (SearchResult r : kept) if (!r.accessory) prices.add(r.price);
        if (prices.size() >= 4) {
            Collections.sort(prices);
            double median = prices.get(prices.size() / 2);
            for (SearchResult r : kept) if (r.price < median * 0.25) r.accessory = true;
        }
        List<SearchResult> out = new ArrayList<>();
        for (SearchResult r : kept) if (includeAccessories || !r.accessory) out.add(r);
        Collections.sort(out, new Comparator<SearchResult>() {
            @Override
            public int compare(SearchResult a, SearchResult b) {
                return Double.compare(a.price, b.price);
            }
        });
        return out;
    }

    /* ---------- același produs în magazine diferite ---------- */

    private static final Set<String> FILLER = new HashSet<>(Arrays.asList(
            "telefon", "mobil", "smartphone", "de", "cu", "si", "pentru", "in", "la", "the", "and",
            "dual", "sim", "nou", "new", "original", "oficial", "garantie", "ro", "eu", "versiune"));

    /** Cuvinte care schimbă modelul: iPhone 15 ≠ iPhone 15 Pro. */
    private static final Set<String> MODEL_WORDS = new HashSet<>(Arrays.asList(
            "pro", "max", "plus", "ultra", "mini", "lite", "fe", "se", "air", "note", "edge", "neo", "slim"));

    private static Set<String> keyTokens(String title) {
        Set<String> out = new HashSet<>();
        List<String> raw = tokens(title);
        for (String t : raw) if (!FILLER.contains(t)) out.add(t);
        return out;
    }

    private static String biggestCapacity(Set<String> toks) {
        String best = null;
        long bestVal = -1;
        for (String t : toks) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d+)(gb|tb)$").matcher(t);
            if (m.find()) {
                long v = Long.parseLong(m.group(1)) * ("tb".equals(m.group(2)) ? 1024 : 1);
                if (v > bestVal) {
                    bestVal = v;
                    best = t;
                }
            }
        }
        return best;
    }

    /** E același produs (poate altă culoare), vândut de alt magazin? */
    public static boolean sameProduct(String trackedTitle, String candidate) {
        Set<String> a = keyTokens(trackedTitle);
        Set<String> b = keyTokens(candidate);
        if (a.isEmpty() || b.isEmpty()) return false;
        for (String w : MODEL_WORDS) if (a.contains(w) != b.contains(w)) return false;
        String cap = biggestCapacity(a);
        if (cap != null && !b.contains(cap) && !normalize(candidate).replace(" ", "").contains(cap)) return false;
        String capB = biggestCapacity(b);
        if (capB != null && cap != null && !capB.equals(cap)) return false;
        // numerele de model (15, s24, v15, a55) trebuie să coincidă; capacități și „5g” nu contează aici
        int seen = 0;
        for (String t : tokens(trackedTitle)) {
            if (FILLER.contains(t)) continue;
            if (++seen > 6) break; // modelul e la începutul titlului; restul sunt specificații
            if (t.matches("[a-z]{0,2}\\d{1,3}[a-z]{0,2}") && !t.matches("\\d+(gb|tb|mb|mah|w|hz|mp|g|m)")
                    && !b.contains(t)) return false;
        }
        int inter = 0;
        for (String t : a) if (b.contains(t)) inter++;
        int union = a.size() + b.size() - inter;
        return inter / (double) union >= 0.45 || (inter >= 3 && inter / (double) Math.min(a.size(), b.size()) >= 0.6);
    }

    /** O căutare scurtă din titlul produsului: marcă, model, capacitate. */
    public static String queryFromTitle(String title) {
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (String t : tokens(title)) {
            if (FILLER.contains(t)) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(t);
            if (++n >= 5 || t.matches("\\d+(gb|tb)")) break;
        }
        return sb.toString();
    }

    public static int countAccessories(List<SearchResult> all, String query) {
        int n = 0;
        for (SearchResult r : rank(all, query, true)) if (r.accessory) n++;
        return n;
    }
}
