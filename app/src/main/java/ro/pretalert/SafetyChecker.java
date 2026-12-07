package ro.pretalert;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.regex.Pattern;

/**
 * Estimează cât de sigur e un magazin online, după semne verificabile:
 * HTTPS, vechimea domeniului, datele firmei (CUI, Reg. Com.), trimiterile
 * obligatorii la ANPC și SOL, politica de retur, domenii care imită
 * magazine cunoscute. Nu e o garanție: e un filtru pentru capcanele evidente.
 */
public final class SafetyChecker {
    public static final String LEVEL_OK = "OK";
    public static final String LEVEL_WARN = "WARN";
    public static final String LEVEL_RISK = "RISK";

    /** Magazine mari, cu istoric lung în România. */
    private static final Set<String> KNOWN = new HashSet<>(Arrays.asList(
            "emag.ro", "altex.ro", "mediagalaxy.ro", "flanco.ro", "cel.ro", "pcgarage.ro",
            "evomag.ro", "vexio.ro", "itgalaxy.ro", "quickmobile.ro", "istyle.ro",
            "dedeman.ro", "hornbach.ro", "leroymerlin.ro", "ikea.com", "jysk.ro",
            "carrefour.ro", "auchan.ro", "kaufland.ro", "lidl.ro", "decathlon.ro",
            "elefant.ro", "libris.ro", "carturesti.ro", "fashiondays.ro", "answear.ro",
            "notino.ro", "sephora.ro", "douglas.ro", "drmax.ro", "catena.ro",
            "farmaciatei.ro", "aboutyou.ro", "zalando.ro", "about-you.ro", "bricodepot.ro",
            "mobexpert.ro", "orange.ro", "vodafone.ro", "digi.ro", "telekom.ro",
            "noriel.ro", "bebetei.ro", "ozone.ro", "evomag.com", "okazii.ro", "olx.ro"));

    /** Mărci pe care le folosesc des site-urile false în numele domeniului. */
    private static final String[] BRANDS = {
            "emag", "altex", "flanco", "pcgarage", "cel-ro", "evomag", "dedeman",
            "ikea", "decathlon", "carrefour", "kaufland", "lidl", "notino", "fashiondays",
            "samsung", "apple", "motorola", "dyson", "philips", "bosch"};

    private static final Set<String> RISKY_TLDS = new HashSet<>(Arrays.asList(
            "shop", "store", "online", "top", "xyz", "site", "club", "buzz", "icu", "vip",
            "live", "fun", "sale", "bond", "cfd", "sbs", "click", "monster", "rest", "cyou"));

    public static class Report {
        public String level;
        public int score;
        public List<String> good = new ArrayList<>();
        public List<String> bad = new ArrayList<>();

        public String summary() {
            StringBuilder sb = new StringBuilder();
            for (String s : bad) sb.append("✗ ").append(s).append('\n');
            for (String s : good) sb.append("✓ ").append(s).append('\n');
            return sb.toString().trim();
        }

        public String label() {
            return labelFor(level);
        }
    }

    private SafetyChecker() {}

    public static String labelFor(String level) {
        if (LEVEL_OK.equals(level)) return "Magazin de încredere";
        if (LEVEL_WARN.equals(level)) return "Verifică înainte să cumperi";
        if (LEVEL_RISK.equals(level)) return "Risc ridicat";
        return "Neverificat";
    }

    public static String emojiFor(String level) {
        if (LEVEL_OK.equals(level)) return "🟢";
        if (LEVEL_WARN.equals(level)) return "🟡";
        if (LEVEL_RISK.equals(level)) return "🔴";
        return "⚪";
    }

    /**
     * Rulează pe un fir de fundal (face o cerere de rețea pentru vechimea domeniului).
     * html poate fi null dacă pagina nu s-a putut descărca.
     */
    public static Report check(String url, String html) {
        Report r = new Report();
        String host = WebFetcher.hostOf(url);
        String domain = WebFetcher.registrableDomain(host);
        int score = 50;

        boolean known = KNOWN.contains(domain) || Store.isListed(domain);
        if (known) {
            score += 40;
            r.good.add("Magazin mare și cunoscut în România (" + domain + ")");
        }

        if (url.toLowerCase(Locale.ROOT).startsWith("https://")) {
            score += 10;
            r.good.add("Conexiune criptată (HTTPS)");
        } else {
            score -= 35;
            r.bad.add("Site fără HTTPS: datele cardului pot fi interceptate");
        }

        if (!known) {
            String name = domain.contains(".") ? domain.substring(0, domain.indexOf('.')) : domain;
            for (String b : BRANDS) {
                if (name.contains(b) && !name.equals(b)) {
                    score -= 45;
                    r.bad.add("Numele domeniului imită „" + b + "”, dar nu e site-ul oficial");
                    break;
                }
            }
            String tld = domain.substring(domain.lastIndexOf('.') + 1);
            if (RISKY_TLDS.contains(tld)) {
                score -= 15;
                r.bad.add("Terminație de domeniu (." + tld + ") folosită des de magazine false");
            }
            int hyphens = name.length() - name.replace("-", "").length();
            if (hyphens >= 2 || name.matches(".*\\d{3,}.*")) {
                score -= 5;
                r.bad.add("Nume de domeniu neobișnuit (multe cratime sau cifre)");
            }
        }

        if (html != null) {
            String text = html.replaceAll("(?is)<script.*?</script>", " ");
            if (Pattern.compile("(?i)\\b(CUI|C\\.U\\.I\\.|CIF|cod fiscal|cod unic de [îi]nregistrare)\\b")
                    .matcher(text).find()
                    || Pattern.compile("\\bRO\\s?\\d{6,10}\\b").matcher(text).find()) {
                score += 10;
                r.good.add("Afișează datele firmei (CUI)");
            } else if (!known) {
                score -= 15;
                r.bad.add("Nu am găsit CUI-ul firmei pe pagină");
            }
            if (Pattern.compile("\\bJ\\s?\\d{1,2}\\s?/\\s?\\d+\\s?/\\s?\\d{4}").matcher(text).find()) {
                score += 5;
                r.good.add("Afișează numărul de la Registrul Comerțului");
            }
            if (Pattern.compile("(?i)anpc").matcher(text).find()) {
                score += 10;
                r.good.add("Trimite la ANPC (protecția consumatorilor)");
            } else if (!known) {
                score -= 10;
                r.bad.add("Lipsește trimiterea la ANPC, obligatorie pentru magazinele din România");
            }
            if (Pattern.compile("(?i)(ec\\.europa\\.eu/consumers/odr|solu[tț]ionarea online a litigiilor|(?-i:\\bSOL\\b))")
                    .matcher(text).find()) {
                score += 5;
                r.good.add("Trimite la platforma europeană SOL pentru litigii");
            }
            if (Pattern.compile("(?i)retur").matcher(text).find()) {
                score += 5;
                r.good.add("Menționează politica de retur");
            }
            if (Pattern.compile("(?i)(ramburs|plata la livrare|plată la livrare)").matcher(text).find()) {
                score += 5;
                r.good.add("Acceptă plata la livrare (ramburs)");
            }
            if (Pattern.compile("(?i)trusted\\.ro").matcher(text).find()) {
                score += 5;
                r.good.add("Afișează certificarea Trusted.ro (verifică pe trusted.ro că e reală)");
            }
        } else {
            r.bad.add("Pagina nu s-a putut citi, deci datele firmei n-au fost verificate");
        }

        if (!known) {
            long ageDays = domainAgeDays(domain);
            if (ageDays >= 0) {
                if (ageDays < 180) {
                    score -= 25;
                    r.bad.add("Domeniu foarte nou: înregistrat acum " + ageDays + " zile");
                } else if (ageDays < 730) {
                    score -= 5;
                    r.bad.add("Domeniu relativ nou: sub 2 ani");
                } else if (ageDays >= 1825) {
                    score += 10;
                    r.good.add("Domeniu vechi: peste " + (ageDays / 365) + " ani");
                } else {
                    r.good.add("Domeniu activ de " + (ageDays / 365) + " ani");
                }
            }
        }

        r.score = Math.max(0, Math.min(100, score));
        if (known && r.bad.isEmpty()) r.level = LEVEL_OK;
        else if (r.score >= (known ? 70 : 80)) r.level = LEVEL_OK;
        else if (r.score >= 45) r.level = LEVEL_WARN;
        else r.level = LEVEL_RISK;
        return r;
    }

    private static final java.util.Map<String, String> QUICK = new java.util.concurrent.ConcurrentHashMap<>();

    /** Nivelul deja aflat pentru un magazin (fără rețea), sau null. */
    public static String cachedLevel(String host) {
        if (host == null || host.isEmpty()) return null;
        String d = WebFetcher.registrableDomain(host);
        if (KNOWN.contains(d) || Store.isListed(d)) return LEVEL_OK;
        return QUICK.get(d);
    }

    /**
     * Verificare rapidă a unui magazin după nume și vechimea domeniului, fără să-i
     * deschid pagina. Pentru lista de rezultate; verificarea completă se face la deschidere.
     * Face o cerere de rețea: nu pe firul principal.
     */
    public static String quickLevel(String host) {
        String cached = cachedLevel(host);
        if (cached != null) return cached;
        String domain = WebFetcher.registrableDomain(host);
        String name = domain.contains(".") ? domain.substring(0, domain.indexOf('.')) : domain;
        String level = LEVEL_WARN;
        for (String b : BRANDS) {
            if (name.contains(b) && !name.equals(b)) level = LEVEL_RISK;
        }
        String tld = domain.substring(domain.lastIndexOf('.') + 1);
        if (LEVEL_WARN.equals(level)) {
            long age = domainAgeDays(domain);
            if (age >= 0 && age < 180) level = LEVEL_RISK;
            else if (RISKY_TLDS.contains(tld) && (age < 0 || age < 730)) level = LEVEL_RISK;
            else if (age >= 1825 && !RISKY_TLDS.contains(tld)) level = LEVEL_OK;
        }
        QUICK.put(domain, level);
        return level;
    }

    /** Vechimea domeniului din registrul public RDAP; -1 dacă nu se poate afla. */
    private static long domainAgeDays(String domain) {
        try {
            WebFetcher.Page p = WebFetcher.get("https://rdap.org/domain/" + domain);
            JSONObject o = new JSONObject(p.html);
            JSONArray events = o.optJSONArray("events");
            if (events == null) return -1;
            for (int i = 0; i < events.length(); i++) {
                JSONObject e = events.getJSONObject(i);
                if ("registration".equals(e.optString("eventAction"))) {
                    String d = e.optString("eventDate");
                    if (d.length() >= 10) {
                        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
                        f.setTimeZone(TimeZone.getTimeZone("UTC"));
                        Date reg = f.parse(d.substring(0, 10));
                        return (System.currentTimeMillis() - reg.getTime()) / 86_400_000L;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return -1;
    }
}
