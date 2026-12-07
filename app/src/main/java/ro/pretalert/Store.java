package ro.pretalert;

import android.content.Context;
import android.content.SharedPreferences;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Magazinele în care caută aplicația. */
public final class Store {
    public final String id;
    public final String name;
    public final String domain;
    private final String searchUrl; // {q} = termen codat
    public final boolean aggregator;

    private Store(String id, String name, String domain, String searchUrl, boolean aggregator) {
        this.id = id;
        this.name = name;
        this.domain = domain;
        this.searchUrl = searchUrl;
        this.aggregator = aggregator;
    }

    public static final List<Store> ALL = Arrays.asList(
            new Store("emag", "eMAG", "emag.ro", "https://www.emag.ro/search/{qpath}", false),
            new Store("altex", "Altex", "altex.ro", "https://altex.ro/cauta/?q={q}", false),
            new Store("mediagalaxy", "Media Galaxy", "mediagalaxy.ro", "https://mediagalaxy.ro/cauta/?q={q}", false),
            new Store("flanco", "Flanco", "flanco.ro", "https://www.flanco.ro/catalogsearch/result/?q={q}", false),
            new Store("cel", "Cel.ro", "cel.ro", "https://www.cel.ro/cauta/{q}/", false),
            new Store("pcgarage", "PC Garage", "pcgarage.ro", "https://www.pcgarage.ro/cauta/{q}/", false),
            new Store("evomag", "evoMAG", "evomag.ro", "https://www.evomag.ro/?sn.q={q}", false),
            new Store("vexio", "Vexio", "vexio.ro", "https://www.vexio.ro/search/?q={q}", false),
            new Store("compari", "Compari.ro", "compari.ro", "https://www.compari.ro/CategorySearch.php?st={q}", true)
    );

    public String searchUrlFor(String query) {
        try {
            String q = URLEncoder.encode(query.trim(), "UTF-8");
            String qpath = q.replace("+", "%20");
            return searchUrl.replace("{qpath}", qpath).replace("{q}", q);
        } catch (Exception e) {
            return searchUrl;
        }
    }

    public static Store byDomain(String host) {
        String d = WebFetcher.registrableDomain(host);
        for (Store s : ALL) if (s.domain.equals(d)) return s;
        return null;
    }

    public static String nameForHost(String host) {
        Store s = byDomain(host);
        return s != null ? s.name : WebFetcher.registrableDomain(host);
    }

    /* Ce magazine a bifat utilizatorul (implicit toate). */

    public static List<Store> enabled(Context ctx) {
        List<Store> out = new ArrayList<>();
        SharedPreferences sp = prefs(ctx);
        for (Store s : ALL) if (sp.getBoolean("store_" + s.id, true)) out.add(s);
        return out;
    }

    public static boolean isEnabled(Context ctx, Store s) {
        return prefs(ctx).getBoolean("store_" + s.id, true);
    }

    public static void setEnabled(Context ctx, Store s, boolean on) {
        prefs(ctx).edit().putBoolean("store_" + s.id, on).apply();
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences("settings", Context.MODE_PRIVATE);
    }
}
