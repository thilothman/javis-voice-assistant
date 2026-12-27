package lk.thiloth.javis;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Free web lookup for the "search it and tell me" command. No key, no paid service: DuckDuckGo's
 * HTML page first, then DuckDuckGo's instant answers and Wikipedia (article + summary).
 */
public final class Search {

    public static final class Hit {
        public String title;
        public String url;
        public String snippet;
    }

    private Search() {
    }

    public static List<Hit> web(String query) {
        List<Hit> hits = new ArrayList<Hit>();
        try {
            hits.addAll(duckDuckGoHtml(query));
        } catch (Exception ignored) {
        }
        if (hits.size() < 2) {
            try {
                hits.addAll(instantAnswer(query));
            } catch (Exception ignored) {
            }
            try {
                hits.addAll(wikipedia(query));
            } catch (Exception ignored) {
            }
        }
        // keep the first six, drop empties
        List<Hit> out = new ArrayList<Hit>();
        for (int i = 0; i < hits.size() && out.size() < 6; i++) {
            Hit h = hits.get(i);
            if (h != null && h.title != null && h.title.length() > 0
                    && h.snippet != null && h.snippet.length() > 20) out.add(h);
        }
        return out;
    }

    // ------------------------------------------------------------ providers

    private static List<Hit> duckDuckGoHtml(String query) throws Exception {
        String body = get("https://html.duckduckgo.com/html/?q=" + URLEncoder.encode(query, "UTF-8"), 6000);
        List<Hit> out = new ArrayList<Hit>();
        if (body.indexOf("result__a") < 0) return out;
        Matcher link = Pattern.compile("<a[^>]*class=\"result__a\"[^>]*href=\"([^\"]+)\"[^>]*>(.*?)</a>",
                Pattern.DOTALL).matcher(body);
        List<String[]> titles = new ArrayList<String[]>();
        while (link.find() && titles.size() < 6) {
            titles.add(new String[]{cleanUrl(link.group(1)), strip(link.group(2))});
        }
        Matcher snip = Pattern.compile("<a[^>]*class=\"result__snippet\"[^>]*>(.*?)</a>",
                Pattern.DOTALL).matcher(body);
        List<String> snippets = new ArrayList<String>();
        while (snip.find() && snippets.size() < 6) snippets.add(strip(snip.group(1)));
        for (int i = 0; i < titles.size(); i++) {
            Hit h = new Hit();
            h.url = titles.get(i)[0];
            h.title = titles.get(i)[1];
            h.snippet = i < snippets.size() ? snippets.get(i) : "";
            out.add(h);
        }
        return out;
    }

    private static List<Hit> instantAnswer(String query) throws Exception {
        String body = get("https://api.duckduckgo.com/?format=json&no_html=1&skip_disambig=1&q="
                + URLEncoder.encode(query, "UTF-8"), 8000);
        List<Hit> out = new ArrayList<Hit>();
        String abstractText = field(body, "AbstractText");
        String heading = field(body, "Heading");
        String abstractUrl = field(body, "AbstractURL");
        if (abstractText.length() > 40) {
            Hit h = new Hit();
            h.title = heading.length() > 0 ? heading : query;
            h.snippet = abstractText;
            h.url = abstractUrl;
            out.add(h);
        }
        Matcher m = Pattern.compile("\"Text\":\"(.*?)\",\"FirstURL\":\"(.*?)\"").matcher(body);
        while (m.find() && out.size() < 4) {
            Hit h = new Hit();
            h.snippet = unescape(m.group(1));
            h.url = m.group(2);
            h.title = h.snippet.length() > 60 ? h.snippet.substring(0, 60) : h.snippet;
            out.add(h);
        }
        return out;
    }

    private static List<Hit> wikipedia(String query) throws Exception {
        String lang = "en";
        for (int i = 0; i < query.length(); i++) {
            if (query.charAt(i) >= '\u0B80' && query.charAt(i) <= '\u0BFF') {
                lang = "ta";
                break;
            }
        }
        String body = get("https://" + lang + ".wikipedia.org/w/api.php?action=query&list=search&format=json"
                + "&srlimit=3&srsearch=" + URLEncoder.encode(query, "UTF-8"), 8000);
        List<Hit> out = new ArrayList<Hit>();
        Matcher m = Pattern.compile("\"title\":\"(.*?)\",\"pageid\":\\d+,\"size\":\\d+,\"wordcount\":\\d+,"
                + "\"snippet\":\"(.*?)\"").matcher(body);
        List<Hit> found = new ArrayList<Hit>();
        while (m.find() && found.size() < 3) {
            Hit h = new Hit();
            h.title = unescape(m.group(1));
            h.snippet = strip(m.group(2));
            h.url = "https://" + lang + ".wikipedia.org/wiki/" + h.title.replace(' ', '_');
            found.add(h);
        }
        for (int i = 0; i < found.size(); i++) {
            Hit h = found.get(i);
            if (i == 0) {
                try {
                    String summary = get("https://" + lang + ".wikipedia.org/api/rest_v1/page/summary/"
                            + URLEncoder.encode(h.title.replace(' ', '_'), "UTF-8"), 8000);
                    String extract = field(summary, "extract");
                    if (extract.length() > h.snippet.length()) h.snippet = extract;
                } catch (Exception ignored) {
                }
            }
            out.add(h);
        }
        return out;
    }

    // -------------------------------------------------------------- helpers

    private static String get(String url, int readTimeout) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(readTimeout);
        c.setRequestProperty("User-Agent", "buddy-app/1.0 (Android)");
        c.setRequestProperty("Accept", "text/html,application/json");
        int code = c.getResponseCode();
        InputStream is = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
        if (is == null) return "";
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        int n;
        while ((n = is.read(b)) > 0) buf.write(b, 0, n);
        is.close();
        c.disconnect();
        return new String(buf.toByteArray(), "UTF-8");
    }

    /** Reads a simple JSON string field without a JSON library. */
    private static String field(String json, String name) {
        Matcher m = Pattern.compile("\"" + name + "\":\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
        if (!m.find()) return "";
        return unescape(m.group(1).replace("\\n", " ").replace("\\\"", "\""));
    }

    private static String cleanUrl(String href) {
        try {
            int at = href.indexOf("uddg=");
            if (at >= 0) {
                String enc = href.substring(at + 5);
                int amp = enc.indexOf('&');
                if (amp >= 0) enc = enc.substring(0, amp);
                return java.net.URLDecoder.decode(enc, "UTF-8");
            }
        } catch (Exception ignored) {
        }
        if (href.startsWith("//")) return "https:" + href;
        return href;
    }

    private static String strip(String html) {
        if (html == null) return "";
        String s = html.replaceAll("<[^>]+>", " ");
        return unescape(s).replaceAll("\\s+", " ").trim();
    }

    private static String unescape(String s) {
        if (s == null) return "";
        return s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ")
                .replace("&hellip;", "...").replace("&#x27;", "'").replace("\\u0026", "&");
    }
}
