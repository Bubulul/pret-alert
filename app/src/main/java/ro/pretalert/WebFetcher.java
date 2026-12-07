package ro.pretalert;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Descarcă pagina unui produs, ca un browser de pe telefon. */
public final class WebFetcher {
    private static final String UA =
            "Mozilla/5.0 (Linux; Android 14; moto g) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36";
    private static final int MAX_BYTES = 4 * 1024 * 1024;

    public static class Page {
        public String html;
        public String finalUrl;
        public int status;
    }

    private WebFetcher() {}

    public static Page get(String url) throws IOException {
        String current = url;
        for (int hop = 0; hop < 6; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(current).openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(15000);
            c.setReadTimeout(20000);
            c.setRequestProperty("User-Agent", UA);
            c.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
            c.setRequestProperty("Accept-Language", "ro-RO,ro;q=0.9,en;q=0.6");
            try {
                int code = c.getResponseCode();
                if (code >= 300 && code < 400) {
                    String loc = c.getHeaderField("Location");
                    if (loc == null) throw new IOException("Redirecționare fără adresă");
                    current = new URL(new URL(current), loc).toString();
                    continue;
                }
                if (code >= 400) {
                    throw new IOException("Site-ul a răspuns cu eroarea " + code
                            + (code == 403 || code == 429 ? " (blochează verificările automate)" : ""));
                }
                Page p = new Page();
                p.status = code;
                p.finalUrl = current;
                p.html = readBody(c);
                return p;
            } finally {
                c.disconnect();
            }
        }
        throw new IOException("Prea multe redirecționări");
    }

    private static String readBody(HttpURLConnection c) throws IOException {
        Charset cs = Charset.forName("UTF-8");
        String ct = c.getContentType();
        if (ct != null) {
            Matcher m = Pattern.compile("charset=([\\w-]+)", Pattern.CASE_INSENSITIVE).matcher(ct);
            if (m.find()) {
                try {
                    cs = Charset.forName(m.group(1));
                } catch (Exception ignored) {
                }
            }
        }
        InputStream in = c.getInputStream();
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > MAX_BYTES) break;
            }
            return new String(out.toByteArray(), cs);
        } finally {
            in.close();
        }
    }

    /** emag.ro din https://www.emag.ro/ceva */
    public static String hostOf(String url) {
        try {
            String h = new URL(url).getHost().toLowerCase();
            if (h.startsWith("www.")) h = h.substring(4);
            if (h.startsWith("m.")) h = h.substring(2);
            return h;
        } catch (Exception e) {
            return "";
        }
    }

    /** Domeniul înregistrat: shop.exemplu.ro -> exemplu.ro, x.com.ro -> x.com.ro */
    public static String registrableDomain(String host) {
        String[] parts = host.split("\\.");
        if (parts.length <= 2) return host;
        String sld = parts[parts.length - 2];
        int take = (sld.equals("com") || sld.equals("co") || sld.equals("org")
                || sld.equals("net") || sld.equals("gov")) ? 3 : 2;
        StringBuilder sb = new StringBuilder();
        for (int i = parts.length - take; i < parts.length; i++) {
            if (sb.length() > 0) sb.append('.');
            sb.append(parts[i]);
        }
        return sb.toString();
    }
}
