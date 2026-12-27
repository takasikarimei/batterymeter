package jp.batterymeter.app;

import android.content.Context;
import android.content.SharedPreferences;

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
}
