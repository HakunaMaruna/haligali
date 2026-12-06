package com.haligali.messenger.util;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Best-effort OpenGraph/HTML preview. No secrets sent; public URL only. */
public final class LinkPreviewFetcher {
    public static final class Preview {
        public String url, domain, title, description, image, favicon;
    }
    private static final Pattern LINK = Pattern.compile("https?://[\\S]+|www\\.[\\S]+");

    public static String firstLink(String text) {
        if (text == null) return null;
        Matcher m = LINK.matcher(text);
        if (!m.find()) return null;
        String s = m.group();
        if (s.startsWith("www.")) s = "https://" + s;
        return s;
    }

    public interface Callback { void onPreview(Preview p); }

    public static void fetch(String url, Callback cb) {
        if (url == null) return;
        new Thread(() -> {
            try { Preview p = fetchSync(url); if (cb != null) cb.onPreview(p); }
            catch (Throwable ignored) {}
        }, "link-preview").start();
    }

    public static Preview fetchSync(String url) throws Exception {
        if (url == null || url.isEmpty()) return null;
        if (url.startsWith("www.")) url = "https://" + url;
        Preview p = new Preview(); p.url = url;
        try { p.domain = new URL(url).getHost(); } catch (Throwable ignored) {}
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setInstanceFollowRedirects(true);
        c.setConnectTimeout(8000); c.setReadTimeout(8000);
        c.setRequestProperty("User-Agent", "HaliGali/1.0");
        String html = new String(read(c.getInputStream()), "UTF-8");
        p.title = meta(html, "og:title");
        if (p.title == null) p.title = between(html, "<title", "</title>");
        p.description = meta(html, "og:description");
        if (p.description == null) p.description = metaName(html, "description");
        p.image = meta(html, "og:image");
        return p;
    }

    private static String meta(String html, String prop) {
        Pattern p = Pattern.compile("<meta[^>]+property=[\"']" + prop + "[\"'][^>]+content=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
        Matcher m = p.matcher(html); if (m.find()) return m.group(1);
        p = Pattern.compile("<meta[^>]+content=[\"']([^\"']+)[\"'][^>]+property=[\"']" + prop + "[\"']", Pattern.CASE_INSENSITIVE);
        m = p.matcher(html); if (m.find()) return m.group(1);
        return null;
    }
    private static String metaName(String html, String name) {
        Pattern p = Pattern.compile("<meta[^>]+name=[\"']" + name + "[\"'][^>]+content=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
        Matcher m = p.matcher(html); return m.find() ? m.group(1) : null;
    }
    private static String between(String html, String open, String close) {
        int i = html.indexOf(open); if (i < 0) return null; int j = html.indexOf(">", i); if (j < 0) return null;
        int k = html.indexOf(close, j); if (k < 0) return null; return html.substring(j + 1, k).trim();
    }
    private static byte[] read(InputStream in) throws Exception {
        if (in == null) return new byte[0]; ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192]; int n; int max = 512*1024;
        while ((n = in.read(buf)) >= 0 && bos.size() < max) bos.write(buf, 0, n); return bos.toByteArray();
    }
}
