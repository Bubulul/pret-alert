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
        String n = Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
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

    public static int countAccessories(List<SearchResult> all, String query) {
        int n = 0;
        for (SearchResult r : rank(all, query, true)) if (r.accessory) n++;
        return n;
    }
}
