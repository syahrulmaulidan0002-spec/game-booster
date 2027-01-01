package com.gameboost.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;

/**
 * Klien Gemini (paket gratis Google AI Studio). Kunci API dimasukkan pengguna sendiri di Pengaturan dan hanya
 * tersimpan di HP. Yang dikirim hanya teks obrolan dan ringkasan data perangkat, tidak pernah gambar layar.
 * Nama model berubah-ubah, jadi daftar model diminta dulu lalu dipilih yang cocok. Memblokir: panggil dari thread latar.
 */
final class CatAi {

    static final String PREF_KEY = "ai_key";
    private static final String PREF_MODELS = "ai_models";
    private static final String BASE = "https://generativelanguage.googleapis.com/v1beta/";

    static final class Result {
        String text;          // jawaban, null bila gagal
        String error;         // pesan untuk pengguna
    }

    private CatAi() {}

    static boolean hasKey(Context c) {
        return !Prefs.get(c).getString(PREF_KEY, "").trim().isEmpty();
    }

    static final class Turn {
        final boolean user;
        final String text;
        Turn(boolean user, String text) {
            this.user = user;
            this.text = text;
        }
    }

    static final String PERSONA = "Kamu adalah kucing chibi kecil yang menemani pemilikmu bermain game di HP. "
            + "Bicara bahasa Indonesia santai, singkat (maksimal 3 kalimat), hangat, kadang usil. "
            + "Jangan memberi strategi game. Kamu tidak bisa melihat layar game. "
            + "Untuk pertanyaan soal HP, Wi-Fi, internet, FPS, patah-patah, atau lama main, pakai data perangkat di bawah. "
            + "Kalau datanya tertulis tidak tersedia, katakan terus terang bahwa datanya belum ada dan jangan mengarang angka. "
            + "Kamu tidak bisa memutar lagu sendiri dari jawabanmu; pengguna bisa mengetik 'putar <judul>' untuk itu.\n\nDATA PERANGKAT SAAT INI:\n";

    static Result chat(Context c, String deviceData, List<Turn> history, String message) {
        Result r = new Result();
        String key = Prefs.get(c).getString(PREF_KEY, "").trim();
        if (key.isEmpty()) {
            r.error = "Kunci AI belum diisi. Isi di Pengaturan, bagian Kucing penemani.";
            return r;
        }
        try {
            List<String> models = models(c, key, false);
            if (models.isEmpty()) {
                r.error = "Tidak ada model Gemini yang bisa dipakai dengan kunci ini.";
                return r;
            }
            JSONObject body = new JSONObject();
            body.put("systemInstruction", new JSONObject().put("parts",
                    new JSONArray().put(new JSONObject().put("text", PERSONA + deviceData))));
            JSONArray contents = new JSONArray();
            int from = Math.max(0, history.size() - 8);
            for (int i = from; i < history.size(); i++) {
                Turn t = history.get(i);
                contents.put(new JSONObject().put("role", t.user ? "user" : "model")
                        .put("parts", new JSONArray().put(new JSONObject().put("text", t.text))));
            }
            contents.put(new JSONObject().put("role", "user")
                    .put("parts", new JSONArray().put(new JSONObject().put("text", message))));
            body.put("contents", contents);
            body.put("generationConfig", new JSONObject().put("maxOutputTokens", 600).put("temperature", 0.8));
            String lastErr = null;
            int tries = Math.min(3, models.size());
            for (int i = 0; i < tries; i++) {
                String[] resp = post(BASE + models.get(i) + ":generateContent", key, body.toString());
                int code = Integer.parseInt(resp[0]);
                if (code == 200) {
                    String txt = parseText(resp[1]);
                    if (txt != null && !txt.trim().isEmpty()) {
                        r.text = txt.trim();
                        return r;
                    }
                    lastErr = "Jawaban kosong dari AI.";
                    continue;
                }
                lastErr = errorFor(code);
                if (code == 400 || code == 401 || (code == 403 && i == 0 && resp[1].contains("API key"))) break;
                if (code == 404) models = models(c, key, true);          // daftar model usang: ambil ulang
            }
            r.error = lastErr == null ? "AI tidak menjawab." : lastErr;
        } catch (UnknownHostException e) {
            r.error = "Tidak ada internet.";
        } catch (java.net.SocketTimeoutException e) {
            r.error = "AI terlalu lama menjawab. Coba lagi.";
        } catch (Exception e) {
            r.error = "AI gagal: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        }
        return r;
    }

    private static String errorFor(int code) {
        if (code == 400) return "Kunci AI ditolak atau permintaan salah. Periksa kuncinya di Pengaturan.";
        if (code == 401 || code == 403) return "Kunci AI tidak berlaku atau tidak punya izin.";
        if (code == 404) return "Model AI tidak ditemukan.";
        if (code == 429) return "Kuota gratis AI sedang habis. Coba lagi nanti.";
        if (code >= 500) return "Server AI sedang bermasalah. Coba lagi nanti.";
        return "AI menolak (kode " + code + ").";
    }

    private static String parseText(String json) {
        try {
            JSONArray cand = new JSONObject(json).optJSONArray("candidates");
            if (cand == null || cand.length() == 0) return null;
            JSONArray parts = cand.getJSONObject(0).getJSONObject("content").optJSONArray("parts");
            if (parts == null) return null;
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < parts.length(); i++) sb.append(parts.getJSONObject(i).optString("text", ""));
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    /** Daftar model "models/..." yang bisa generateContent, dari yang paling disukai. Disimpan di prefs. */
    private static List<String> models(Context c, String key, boolean refresh) throws Exception {
        SharedPreferences sp = Prefs.get(c);
        List<String> out = new ArrayList<>();
        String saved = sp.getString(PREF_MODELS, "");
        if (!refresh && !saved.isEmpty()) {
            for (String m : saved.split(",")) if (!m.isEmpty()) out.add(m);
            if (!out.isEmpty()) return out;
        }
        String[] resp = get(BASE + "models?pageSize=200", key);
        int code = Integer.parseInt(resp[0]);
        if (code != 200) throw new Exception(errorFor(code));
        JSONArray arr = new JSONObject(resp[1]).optJSONArray("models");
        List<String> lite = new ArrayList<>(), flash = new ArrayList<>(), other = new ArrayList<>();
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject m = arr.getJSONObject(i);
                String name = m.optString("name", "");
                JSONArray meth = m.optJSONArray("supportedGenerationMethods");
                boolean ok = false;
                if (meth != null) for (int j = 0; j < meth.length(); j++) if ("generateContent".equals(meth.getString(j))) ok = true;
                String n = name.toLowerCase();
                if (!ok || !n.contains("gemini")) continue;
                if (n.contains("image") || n.contains("tts") || n.contains("live") || n.contains("embed")
                        || n.contains("audio") || n.contains("vision") || n.contains("thinking") || n.contains("robotics")
                        || n.contains("computer-use") || n.contains("learnlm")) continue;
                boolean preview = n.contains("preview") || n.contains("exp");
                if (n.contains("flash-lite") && !preview) lite.add(name);
                else if (n.contains("flash") && !preview) flash.add(name);
                else if (n.contains("flash")) other.add(name);
            }
        }
        java.util.Collections.sort(lite, java.util.Collections.reverseOrder());
        java.util.Collections.sort(flash, java.util.Collections.reverseOrder());
        java.util.Collections.sort(other, java.util.Collections.reverseOrder());
        out.addAll(lite);
        out.addAll(flash);
        out.addAll(other);
        StringBuilder sb = new StringBuilder();
        for (String m : out) sb.append(m).append(',');
        sp.edit().putString(PREF_MODELS, sb.toString()).apply();
        return out;
    }

    /** Uji kunci: mengembalikan null bila berhasil, atau pesan kesalahan. */
    static String test(Context c) {
        Result r = chat(c, "tidak tersedia", new ArrayList<Turn>(), "Balas satu kata saja: halo");
        return r.text != null ? null : r.error;
    }

    private static String[] get(String url, String key) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        con.setConnectTimeout(10000);
        con.setReadTimeout(20000);
        con.setRequestProperty("x-goog-api-key", key);
        return read(con);
    }

    private static String[] post(String url, String key, String json) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        con.setConnectTimeout(10000);
        con.setReadTimeout(30000);
        con.setRequestMethod("POST");
        con.setDoOutput(true);
        con.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        con.setRequestProperty("x-goog-api-key", key);
        OutputStream os = con.getOutputStream();
        os.write(json.getBytes("UTF-8"));
        os.close();
        return read(con);
    }

    private static String[] read(HttpURLConnection con) throws Exception {
        try {
            int code = con.getResponseCode();
            InputStream in = code >= 400 ? con.getErrorStream() : con.getInputStream();
            StringBuilder sb = new StringBuilder();
            if (in != null) {
                BufferedReader br = new BufferedReader(new InputStreamReader(in, "UTF-8"));
                String ln;
                while ((ln = br.readLine()) != null) sb.append(ln).append('\n');
                br.close();
            }
            return new String[]{String.valueOf(code), sb.toString()};
        } finally {
            con.disconnect();
        }
    }
}
