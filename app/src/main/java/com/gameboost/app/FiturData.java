package com.gameboost.app;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Data nyata untuk panggung halaman Fitur: aplikasi latar yang memang akan dibekukan, serta rata-rata
 * ping, CPU, GPU, dan RAM dari sesi main sebelumnya (nilai -1 bila belum ada data).
 * Dibaca di thread latar karena membuka berkas dan menanyakan daftar aplikasi.
 */
final class FiturData {

    static final class App {
        final String label;
        final Drawable icon;

        App(String label, Drawable icon) {
            this.label = label;
            this.icon = icon;
        }
    }

    final List<App> apps = new ArrayList<>();
    int pingAvg = -1;
    int cpuAvg = -1;
    int gpuAvg = -1;
    long ramMbAvg = -1;
    int sessions;

    private static final int MAX_APPS = 4;
    private static final int RECENT = 10;

    static FiturData load(Context c) {
        FiturData d = new FiturData();
        Context app = c.getApplicationContext();
        try {
            PackageManager pm = app.getPackageManager();
            Set<String> pk = GameBooster.targets(app, null);
            for (String p : pk) {
                if (d.apps.size() >= MAX_APPS) break;
                try {
                    ApplicationInfo ai = pm.getApplicationInfo(p, 0);
                    CharSequence lb = pm.getApplicationLabel(ai);
                    Drawable ic = pm.getApplicationIcon(ai);
                    d.apps.add(new App(lb == null ? p : lb.toString(), ic));
                } catch (Exception ignored) {
                }
            }
        } catch (Exception ignored) {
        }
        try {
            List<SessionLog.Entry> all = SessionLog.loadAll(app);
            long pingSum = 0, cpuSum = 0, gpuSum = 0, ramSum = 0;
            int pingN = 0, cpuN = 0, gpuN = 0, ramN = 0;
            int n = Math.min(RECENT, all.size());
            d.sessions = n;
            for (int i = 0; i < n; i++) {
                SessionLog.Entry e = all.get(i);
                int p = SessionLog.avg(e.ping);
                if (p >= 0) {
                    pingSum += p;
                    pingN++;
                }
                if (e.cpuAvg >= 0) {
                    cpuSum += e.cpuAvg;
                    cpuN++;
                }
                if (e.gpuAvg >= 0) {
                    gpuSum += e.gpuAvg;
                    gpuN++;
                }
                if (e.ramMb > 0) {
                    ramSum += e.ramMb;
                    ramN++;
                }
            }
            if (pingN > 0) d.pingAvg = (int) Math.round((double) pingSum / pingN);
            if (cpuN > 0) d.cpuAvg = (int) Math.round((double) cpuSum / cpuN);
            if (gpuN > 0) d.gpuAvg = (int) Math.round((double) gpuSum / gpuN);
            if (ramN > 0) d.ramMbAvg = Math.round((double) ramSum / ramN);
        } catch (Exception ignored) {
        }
        return d;
    }
}
