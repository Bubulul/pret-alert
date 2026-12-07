package ro.pretalert;

import android.content.Context;
import android.content.SharedPreferences;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Magazinele în care caută aplicația, grupate pe domenii.
 * La magazinele fără adresă de căutare cunoscută, aplicația o află singură
 * (din caseta de căutare a site-ului) și o ține minte.
 */
public final class Store {
    public final String id;
    public final String name;
    public final String domain;
    private final String searchUrl;  // null = se detectează automat
    public final boolean aggregator; // comparator / motor de căutare: arată oferte din multe magazine
    public final String category;

    private Store(String name, String domain, String searchUrl, boolean aggregator, String category) {
        this.id = domain;
        this.name = name;
        this.domain = domain;
        this.searchUrl = searchUrl;
        this.aggregator = aggregator;
        this.category = category;
    }

    private static Store s(String cat, String name, String domain, String url) {
        return new Store(name, domain, url, false, cat);
    }

    private static Store s(String cat, String name, String domain) {
        return new Store(name, domain, null, false, cat);
    }

    /* ---------- domenii ---------- */
    public static final String GENERAL = "general";
    public static final String ELECTRONICE = "electronice";
    public static final String AUTO = "auto";
    public static final String BAUTURI = "bauturi";
    public static final String ALIMENTE = "alimente";
    public static final String COSMETICE = "cosmetice";
    public static final String FARMACIE = "farmacie";
    public static final String CASA = "casa";
    public static final String SPORT = "sport";
    public static final String CARTI = "carti";
    public static final String COPII = "copii";
    public static final String MODA = "moda";
    public static final String ANIMALE = "animale";

    public static final List<Store> ALL = Arrays.asList(
            // generale și comparatoare: la orice căutare
            new Store("Compari.ro", "compari.ro", "https://www.compari.ro/CategorySearch.php?st={q}", true, GENERAL),
            new Store("Google Shopping", "google.com", "https://www.google.com/search?tbm=shop&hl=ro&gl=ro&q={q}", true, GENERAL),
            s(GENERAL, "eMAG", "emag.ro", "https://www.emag.ro/search/{qpath}"),
            s(GENERAL, "Altex", "altex.ro", "https://altex.ro/cauta/?q={q}"),
            s(GENERAL, "Flanco", "flanco.ro", "https://www.flanco.ro/catalogsearch/result/?q={q}"),
            s(GENERAL, "Trendyol", "trendyol.com", "https://www.trendyol.com/ro/sr?q={q}"),
            s(GENERAL, "Okazii", "okazii.ro", "https://www.okazii.ro/cautare/{q}.html"),

            s(ELECTRONICE, "Media Galaxy", "mediagalaxy.ro", "https://mediagalaxy.ro/cauta/?q={q}"),
            s(ELECTRONICE, "Cel.ro", "cel.ro", "https://www.cel.ro/cauta/{q}/"),
            s(ELECTRONICE, "PC Garage", "pcgarage.ro", "https://www.pcgarage.ro/cauta/{q}/"),
            s(ELECTRONICE, "evoMAG", "evomag.ro", "https://www.evomag.ro/?sn.q={q}"),
            s(ELECTRONICE, "Vexio", "vexio.ro", "https://www.vexio.ro/search/?q={q}"),
            s(ELECTRONICE, "QuickMobile", "quickmobile.ro"),
            s(ELECTRONICE, "iStyle", "istyle.ro"),

            s(AUTO, "AutoMag", "automag.ro"),
            s(AUTO, "Autodoc", "autodoc.ro"),
            s(AUTO, "ePiesa", "epiesa.ro"),
            s(AUTO, "Norauto", "norauto.ro"),
            s(AUTO, "Dedeman", "dedeman.ro"),

            s(BAUTURI, "Alcool Discount", "alcooldiscount.ro"),
            s(BAUTURI, "24drinks", "24drinks.ro"),
            s(BAUTURI, "GourmetGIFT", "gourmetgift.ro"),
            s(BAUTURI, "Freshful", "freshful.ro"),
            s(BAUTURI, "Carrefour", "carrefour.ro"),
            s(BAUTURI, "Auchan", "auchan.ro"),

            s(ALIMENTE, "Freshful", "freshful.ro"),
            s(ALIMENTE, "Sezamo", "sezamo.ro"),
            s(ALIMENTE, "Carrefour", "carrefour.ro"),
            s(ALIMENTE, "Auchan", "auchan.ro"),

            s(COSMETICE, "Notino", "notino.ro"),
            s(COSMETICE, "Douglas", "douglas.ro"),
            s(COSMETICE, "Sephora", "sephora.ro"),
            s(COSMETICE, "Parfimo", "parfimo.ro"),
            s(COSMETICE, "Makeup.ro", "makeup.ro"),
            s(COSMETICE, "Dr. Max", "drmax.ro"),

            s(FARMACIE, "Dr. Max", "drmax.ro"),
            s(FARMACIE, "Catena", "catena.ro"),
            s(FARMACIE, "Farmacia Tei", "farmaciatei.ro"),
            s(FARMACIE, "HelpNet", "helpnet.ro"),

            s(CASA, "Dedeman", "dedeman.ro"),
            s(CASA, "Hornbach", "hornbach.ro"),
            s(CASA, "Leroy Merlin", "leroymerlin.ro"),
            s(CASA, "Brico Depot", "bricodepot.ro"),
            s(CASA, "IKEA", "ikea.com", "https://www.ikea.com/ro/ro/search/?q={q}"),
            s(CASA, "JYSK", "jysk.ro"),
            s(CASA, "Mobexpert", "mobexpert.ro"),
            s(CASA, "vidaXL", "vidaxl.ro"),

            s(SPORT, "Decathlon", "decathlon.ro"),
            s(SPORT, "Sportisimo", "sportisimo.ro"),
            s(SPORT, "Intersport", "intersport.ro"),

            s(CARTI, "Elefant", "elefant.ro"),
            s(CARTI, "Libris", "libris.ro"),
            s(CARTI, "Cărturești", "carturesti.ro"),

            s(COPII, "Noriel", "noriel.ro"),
            s(COPII, "BebeTei", "bebetei.ro"),
            s(COPII, "Smyk", "smyk.ro"),

            s(MODA, "Fashion Days", "fashiondays.ro"),
            s(MODA, "Answear", "answear.ro"),
            s(MODA, "About You", "aboutyou.ro"),

            s(ANIMALE, "Animax", "animax.ro"),
            s(ANIMALE, "Zooplus", "zooplus.ro"),
            s(ANIMALE, "Petmart", "petmart.ro")
    );

    /** Cuvinte după care recunosc domeniul unei căutări (fără diacritice). Cu * la final: început de cuvânt. */
    private static final String[][] KEYWORDS = {
            {AUTO, "auto", "masina", "anvelop*", "cauciuc*", "jante", "janta", "ulei motor", "antigel", "parbriz",
                    "placute frana", "disc frana", "discuri frana", "amortizor*", "bujii", "bujie", "stergator*", "redresor",
                    "filtru ulei", "filtru aer", "filtru polen", "acumulator auto", "baterie auto", "covorase*", "dacia",
                    "logan", "duster", "vw ", "volkswagen", "opel", "skoda", "renault", "bmw", "audi", "ford", "toyota"},
            {BAUTURI, "vin ", "vinul", "vinuri", "whisky", "whiskey", "vodka", "votca", "vodca", "gin ", "rom ",
                    "rum ", "coniac", "cognac", "brandy", "tequila", "lichior", "bere", "sampanie", "prosecco", "spumant",
                    "tuica", "palinca", "jagermeister", "jack daniel", "johnnie walker", "chivas", "jameson", "bacardi",
                    "hennessy", "martini", "aperol", "cidru", "metaxa", "baileys"},
            {ALIMENTE, "cafea", "ceai", "capsule*", "lapte", "zahar", "faina", "ciocolata", "detergent*", "scutece*",
                    "hartie igienica", "apa plata", "apa minerala", "cereale", "ulei de floarea", "conserve", "biscuiti"},
            {COSMETICE, "parfum*", "apa de toaleta", "eau de", "crema", "fond de ten", "ruj", "rimel", "sampon",
                    "balsam", "gel de dus", "deodorant", "lac de unghii", "serum", "machiaj", "tratament par", "lattafa",
                    "dior", "chanel", "lancome", "nivea", "la roche", "vichy", "cerave", "loreal"},
            {FARMACIE, "vitamin*", "supliment*", "magneziu", "omega 3", "paracetamol", "nurofen", "ibuprofen",
                    "test de sarcina", "tensiometru", "termometru", "pastile*", "sirop", "probiotic*", "colagen"},
            {CASA, "bormasina*", "flex", "surubelnita", "autofiletant", "vopsea*", "lavabila", "gresie", "faianta*",
                    "parchet", "laminat", "robinet", "baterie baie", "baterie bucatarie", "cada", "chiuveta", "lavoar",
                    "vas wc", "ciment", "adeziv", "silicon", "scule*", "set chei", "motocoasa", "masina de tuns",
                    "drujba", "furtun", "gradina", "lopata", "scara", "prelungitor", "priza", "intrerupator", "centrala",
                    "calorifer", "boiler", "canapea", "pat ", "saltea", "dulap", "comoda", "masa ", "scaun", "birou",
                    "raft", "covor", "perdea", "draperie", "lustra", "fotoliu", "aspirator", "mobila"},
            {SPORT, "bicicleta", "trotineta", "role", "cort", "sac de dormit", "bocanci", "minge", "gantere",
                    "banda de alergare", "fitness", "schi", "snowboard", "pescuit", "undita", "camping", "trekking"},
            {CARTI, "carte", "carti", "roman ", "editura", "manual ", "harry potter", "biografie"},
            {COPII, "jucari*", "lego", "papusa", "carucior", "scaun auto copii", "patut", "biberon*", "puzzle",
                    "bebe", "copii", "hot wheels", "barbie", "plus "},
            {MODA, "rochie", "tricou", "camasa", "pantaloni", "blugi", "geaca", "palton", "pantofi", "sandale",
                    "ghete", "cizme", "sneakers*", "adidasi*", "bluza", "hanorac", "costum", "fusta", "pulover",
                    "nike", "adidas", "puma", "zara"},
            {ANIMALE, "hrana caini", "hrana pisici", "hrana pentru*", "caine", "catel", "pisica", "nisip pisici",
                    "lesa", "zgarda", "acvariu", "royal canin", "purina", "whiskas", "pedigree", "brit "},
    };

    /** Domeniile unei căutări (poate fi gol: atunci caut ca la electronice). */
    public static List<String> categoriesFor(String query) {
        String q = " " + SearchResult.normalize(query) + " ";
        List<String> out = new ArrayList<>();
        for (String[] row : KEYWORDS) {
            for (int i = 1; i < row.length; i++) {
                boolean prefix = row[i].endsWith("*");
                String w = row[i].replace("*", "").trim();
                boolean hit = prefix ? q.contains(" " + w) : q.contains(" " + w + " ");
                if (hit) {
                    out.add(row[0]);
                    break;
                }
            }
        }
        return out;
    }

    /** Magazinele pentru o căutare: cele generale + cele de profil, fără dubluri. */
    public static List<Store> forQuery(Context ctx, String query) {
        List<String> cats = categoriesFor(query);
        if (cats.isEmpty()) cats.add(ELECTRONICE);
        Set<String> seen = new LinkedHashSet<>();
        List<Store> out = new ArrayList<>();
        for (Store st : ALL) {
            boolean wanted = GENERAL.equals(st.category) || cats.contains(st.category);
            if (!wanted || !isEnabled(ctx, st) || !seen.add(st.domain)) continue;
            out.add(st);
        }
        // magazinele de profil primele, ca să apară repede rezultatele specifice
        List<Store> ordered = new ArrayList<>();
        for (Store st : out) if (!GENERAL.equals(st.category)) ordered.add(st);
        for (Store st : out) if (GENERAL.equals(st.category)) ordered.add(st);
        return ordered;
    }

    public static String categoryLabel(String c) {
        switch (c) {
            case AUTO: return "auto";
            case BAUTURI: return "băuturi";
            case ALIMENTE: return "supermarket";
            case COSMETICE: return "cosmetice și parfumuri";
            case FARMACIE: return "farmacie";
            case CASA: return "casă, bricolaj, grădină";
            case SPORT: return "sport";
            case CARTI: return "cărți";
            case COPII: return "copii și jucării";
            case MODA: return "modă";
            case ANIMALE: return "animale";
            case ELECTRONICE: return "electronice";
            default: return "general";
        }
    }

    /* ---------- adrese de căutare ---------- */

    public String homeUrl() {
        if ("ikea.com".equals(domain)) return "https://www.ikea.com/ro/ro/";
        return "https://www." + domain + "/";
    }

    /** Adresa de căutare: cunoscută, învățată anterior, sau null (trebuie detectată). */
    public String searchUrlFor(Context ctx, String query) {
        String tpl = searchUrl != null ? searchUrl : learned(ctx);
        if (tpl == null) return null;
        return fill(tpl, query);
    }

    static String fill(String tpl, String query) {
        try {
            String q = URLEncoder.encode(query.trim(), "UTF-8");
            String qpath = q.replace("+", "%20");
            return tpl.replace("{qpath}", qpath).replace("{q}", q);
        } catch (Exception e) {
            return tpl;
        }
    }

    public String learned(Context ctx) {
        return prefs(ctx).getString("tpl_" + domain, null);
    }

    public void learn(Context ctx, String template) {
        if (template != null && template.contains("{q}")) prefs(ctx).edit().putString("tpl_" + domain, template).apply();
    }

    public void forget(Context ctx) {
        prefs(ctx).edit().remove("tpl_" + domain).apply();
    }

    public static Store byDomain(String host) {
        String d = WebFetcher.registrableDomain(host);
        for (Store s : ALL) if (s.domain.equals(d)) return s;
        return null;
    }

    public static String nameForHost(String host) {
        if (host == null) return "";
        Store s = byDomain(host);
        return s != null ? s.name : WebFetcher.registrableDomain(host);
    }

    /** Magazinele din listă sunt verificate de mine: mari sau cu istoric lung. */
    public static boolean isListed(String host) {
        return byDomain(host) != null;
    }

    /* ---------- setări ---------- */

    public static boolean isEnabled(Context ctx, Store s) {
        return prefs(ctx).getBoolean("store_" + s.id, true);
    }

    public static void setEnabled(Context ctx, Store s, boolean on) {
        prefs(ctx).edit().putBoolean("store_" + s.id, on).apply();
    }

    /** Lista unică a magazinelor (un magazin poate apărea în mai multe domenii). */
    public static List<Store> unique() {
        Set<String> seen = new LinkedHashSet<>();
        List<Store> out = new ArrayList<>();
        for (Store s : ALL) if (seen.add(s.domain)) out.add(s);
        return out;
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences("settings", Context.MODE_PRIVATE);
    }
}
