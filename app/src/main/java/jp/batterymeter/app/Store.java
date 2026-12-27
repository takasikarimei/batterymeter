package jp.batterymeter.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

public class Store {
    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("batterymeter", Context.MODE_PRIVATE);
    }
    public static double getD(Context c, String k, double def) {
        return Double.longBitsToDouble(prefs(c).getLong(k, Double.doubleToLongBits(def)));
    }
    public static void putD(Context c, String k, double v) {
        prefs(c).edit().putLong(k, Double.doubleToLongBits(v)).apply();
    }

    /** 健康度履歴を1行追加する。形式: epochMillis|方式|推定mAh|健康度%(不明=-1)|温度℃|残量% */
    public static synchronized void addHealthHistory(Context c, String method, double estMah,
                                        double healthPct, double tempC, int pct) {
        if (estMah <= 0) return;
        String line = String.format(Locale.US, "%d|%s|%.1f|%.1f|%.1f|%d",
                System.currentTimeMillis(), method, estMah, healthPct, tempC, pct);
        String old = prefs(c).getString("health_history", "");
        String next = old == null || old.isEmpty() ? line : line + "\n" + old;
        // 際限なく増えないよう最新100件まで
        String[] lines = next.split("\n");
        if (lines.length > 100) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 100; i++) {
                if (i > 0) sb.append('\n');
                sb.append(lines[i]);
            }
            next = sb.toString();
        }
        prefs(c).edit().putString("health_history", next).commit();
    }

    public static String healthHistory(Context c) {
        String s = prefs(c).getString("health_history", "");
        return s == null ? "" : s;
    }

    public static synchronized void clearHealthHistory(Context c) {
        prefs(c).edit().remove("health_history").apply();
    }
}
