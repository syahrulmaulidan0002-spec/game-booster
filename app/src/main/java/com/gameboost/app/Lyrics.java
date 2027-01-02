package com.gameboost.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Lirik sinkron dari LRCLIB (gratis, tanpa kunci). Memblokir: panggil dari thread latar. */
final class Lyrics {

    long[] times = new long[0];
    String[] lines = new String[0];

    private static final Pattern TS = Pattern.compile("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?\\]");

    static Lyrics fetch(String title, String artist, long durMs) {
        if (title == null || title.trim().isEmpty()) return null;
        try {
            String t = URLEncoder.encode(title.trim(), "UTF-8");
            String a = URLEncoder.encode(artist == null ? "" : artist.trim(), "UTF-8");
            String url = "https://lrclib.net/api/get?track_name=" + t + "&artist_name=" + a
                    + (durMs > 0 ? "&duration=" + Math.round(durMs / 1000.0) : "");
            String body = get(url);
            Lyrics l = body == null ? null : fromJson(body);
            if (l != null) return l;
            body = get("https://lrclib.net/api/search?q=" + URLEncoder.encode((artist == null ? "" : artist + " ") + title, "UTF-8"));
            if (body == null) return null;
            JSONArray arr = new JSONArray(body);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                double d = o.optDouble("duration", 0) * 1000;
                if (durMs > 0 && d > 0 && Math.abs(d - durMs) > 6000) continue;     // versi lain, waktunya beda
                Lyrics r = fromJson(o.toString());
                if (r != null) return r;
            }
            // cadangan: judul saja (nama artis di Spotify sering beda penulisan)
            body = get("https://lrclib.net/api/search?q=" + URLEncoder.encode(title.trim(), "UTF-8"));
            if (body == null) return null;
            arr = new JSONArray(body);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                double d = o.optDouble("duration", 0) * 1000;
                if (durMs > 0 && (d <= 0 || Math.abs(d - durMs) > 3000)) continue;
                Lyrics r = fromJson(o.toString());
                if (r != null) return r;
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static Lyrics fromJson(String body) {
        try {
            String lrc = new JSONObject(body).optString("syncedLyrics", "");
            return lrc.isEmpty() ? null : parse(lrc);
        } catch (Exception e) {
            return null;
        }
    }

    static Lyrics parse(String lrc) {
        final List<long[]> ts = new ArrayList<>();
        final List<String> tx = new ArrayList<>();
        for (String ln : lrc.split("\n")) {
            Matcher m = TS.matcher(ln);
            List<Long> stamps = new ArrayList<>();
            int end = 0;
            while (m.find() && m.start() == end) {
                long ms = Long.parseLong(m.group(1)) * 60000L + Long.parseLong(m.group(2)) * 1000L;
                String f = m.group(3);
                if (f != null) {
                    long v = Long.parseLong(f);
                    ms += f.length() == 1 ? v * 100 : f.length() == 2 ? v * 10 : v;
                }
                stamps.add(ms);
                end = m.end();
            }
            String text = ln.substring(end).trim();
            if (stamps.isEmpty() || text.isEmpty()) continue;
            for (long s : stamps) {
                ts.add(new long[]{s, tx.size()});
                tx.add(text);
            }
        }
        if (ts.isEmpty()) return null;
        Collections.sort(ts, new Comparator<long[]>() {
            @Override public int compare(long[] a, long[] b) { return Long.compare(a[0], b[0]); }
        });
        Lyrics l = new Lyrics();
        l.times = new long[ts.size()];
        l.lines = new String[ts.size()];
        for (int i = 0; i < ts.size(); i++) {
            l.times[i] = ts.get(i)[0];
            l.lines[i] = tx.get((int) ts.get(i)[1]);
        }
        return l;
    }

    /** Indeks baris yang sedang dinyanyikan pada posisi ini, atau -1 bila belum dimulai. */
    int indexAt(long posMs) {
        int lo = 0, hi = times.length - 1, ans = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (times[mid] <= posMs) {
                ans = mid;
                lo = mid + 1;
            } else {
                hi = mid - 1;
            }
        }
        return ans;
    }

    private static String get(String url) {
        HttpURLConnection con = null;
        try {
            con = (HttpURLConnection) new URL(url).openConnection();
            con.setConnectTimeout(8000);
            con.setReadTimeout(12000);
            con.setRequestProperty("User-Agent", "GameBoost/1.0 (Android)");
            if (con.getResponseCode() != 200) return null;
            BufferedReader br = new BufferedReader(new InputStreamReader(con.getInputStream(), "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String ln;
            while ((ln = br.readLine()) != null) sb.append(ln).append('\n');
            br.close();
            return sb.toString();
        } catch (Exception e) {
            return null;
        } finally {
            if (con != null) con.disconnect();
        }
    }
}
