package jp.batterymeter.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import java.util.Locale;

public class MeasureService extends Service {
    public static final String ACTION_START = "jp.batterymeter.app.START";
    public static final String ACTION_STOP = "jp.batterymeter.app.STOP";
    private static final String CH = "measure";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private PowerManager.WakeLock wakeLock;
    private long lastTime;
    private long lastCounter; // uAh, -1 = unavailable
    private boolean useCounter; // セッション開始時に方式を固定（二重計上防止）
    private int lastVoltageMv = 3900;
    private int tick;

    private final Runnable loop = new Runnable() {
        @Override public void run() {
            sample();
            handler.postDelayed(this, 1000);
        }
    };

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            finishSession();
            stopSelf();
            return START_NOT_STICKY;
        }
        SharedPreferences p = Store.prefs(this);
        if (!p.getBoolean("measuring", false)) {
            int[] now = batteryPctTemp();
            p.edit()
                .putBoolean("measuring", true)
                .putLong("session_start", System.currentTimeMillis())
                .putInt("session_start_pct", now[0])
                .putInt("session_start_temp", now[1])
                .putInt("calib_start_pct", -1)
                .putBoolean("calib_valid", true)
                .putBoolean("session_use_counter", false)
                .apply();
            Store.putD(this, "session_mah", 0);
            Store.putD(this, "session_wh", 0);
        }
        lastTime = System.currentTimeMillis();
        lastCounter = chargeCounter();
        useCounter = lastCounter > 0;
        if (p.getBoolean("measuring", false) && p.getLong("session_start", 0) > 0
                && System.currentTimeMillis() - p.getLong("session_start", 0) < 5000) {
            p.edit().putBoolean("session_use_counter", useCounter).apply();
        }
        createChannel();
        startForeground(1, buildNotification("測定中…"));
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (wakeLock == null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "batterymeter:measure");
            wakeLock.setReferenceCounted(false);
        }
        wakeLock.acquire(12L * 60 * 60 * 1000);
        handler.removeCallbacks(loop);
        handler.postDelayed(loop, 1000);
        return START_STICKY;
    }

    private long chargeCounter() {
        BatteryManager bm = (BatteryManager) getSystemService(BATTERY_SERVICE);
        long v = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
        return v == Long.MIN_VALUE || v <= 0 ? -1 : v;
    }

    private void sample() {
        long now = System.currentTimeMillis();
        double dtH = (now - lastTime) / 3600000.0;
        lastTime = now;
        Intent sticky = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int voltageMv = sticky != null ? sticky.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) : 0;
        int status = sticky != null ? sticky.getIntExtra(BatteryManager.EXTRA_STATUS, 0) : 0;
        boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING;
        // 校正用: 充電が始まった時点を基準にし、途中で放電したら校正を無効化する
        {
            SharedPreferences sp = Store.prefs(this);
            int level = sticky != null ? sticky.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) : -1;
            int scale = sticky != null ? sticky.getIntExtra(BatteryManager.EXTRA_SCALE, 100) : 100;
            int pctNow = level >= 0 && scale > 0 ? level * 100 / scale : -1;
            if (charging && sp.getInt("calib_start_pct", -1) < 0 && pctNow >= 0) {
                sp.edit().putInt("calib_start_pct", pctNow).apply();
                Store.putD(this, "calib_start_mah", Store.getD(this, "session_mah", 0));
            } else if (sp.getInt("calib_start_pct", -1) >= 0
                    && status == BatteryManager.BATTERY_STATUS_DISCHARGING) {
                sp.edit().putBoolean("calib_valid", false).apply();
            }
        }
        if (voltageMv > 0) lastVoltageMv = voltageMv;
        double deltaMah = 0;
        long counter = chargeCounter();
        if (useCounter) {
            if (counter >= 0 && lastCounter >= 0 && counter > lastCounter) {
                deltaMah = (counter - lastCounter) / 1000.0;
            }
        } else if (charging) {
            // CHARGE_COUNTERが取れない/増えない端末では電流を積算
            BatteryManager bm = (BatteryManager) getSystemService(BATTERY_SERVICE);
            long curUa = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
            if (curUa != Long.MIN_VALUE && curUa != 0) {
                deltaMah = Math.abs(curUa) / 1000.0 * dtH; // mA * h
            }
        }
        if (counter >= 0) lastCounter = counter;
        double maxDelta = 200.0 + 6000.0 * dtH; // 経過時間に応じた異常値ガード
        if (deltaMah > 0 && deltaMah < maxDelta) {
            double mah = Store.getD(this, "session_mah", 0) + deltaMah;
            double wh = Store.getD(this, "session_wh", 0)
                    + deltaMah * (lastVoltageMv / 1000.0) / 1000.0;
            Store.putD(this, "session_mah", mah);
            Store.putD(this, "session_wh", wh);
        }
        if (++tick % 5 == 0) {
            double mah = Store.getD(this, "session_mah", 0);
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            nm.notify(1, buildNotification(String.format(Locale.JAPAN,
                    "測定中: スマホへ入った電荷 %.0f mAh", mah)));
        }
    }

    /** @return {残量%, 温度(0.1℃単位)}。取得できない場合は {-1, 0} */
    private int[] batteryPctTemp() {
        Intent sticky = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (sticky == null) return new int[]{-1, 0};
        int level = sticky.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = sticky.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int pct = level >= 0 && scale > 0 ? level * 100 / scale : -1;
        int temp = sticky.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0);
        return new int[]{pct, temp};
    }

    private void finishSession() {
        SharedPreferences p = Store.prefs(this);
        if (p.getBoolean("measuring", false)) {
            double mah = Store.getD(this, "session_mah", 0);
            double wh = Store.getD(this, "session_wh", 0);
            Store.putD(this, "total_mah", Store.getD(this, "total_mah", 0) + mah);
            Store.putD(this, "total_wh", Store.getD(this, "total_wh", 0) + wh);
            // 校正測定: 残量が15ポイント以上増えていれば満充電容量を推定して履歴へ
            int startPct = p.getInt("calib_start_pct", -1);
            int[] end = batteryPctTemp();
            int endPct = end[0];
            double calibMah = mah - Store.getD(this, "calib_start_mah", 0);
            Intent endSticky = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            int endStatus = endSticky != null
                    ? endSticky.getIntExtra(BatteryManager.EXTRA_STATUS, 0) : 0;
            int endPlugged = endSticky != null
                    ? endSticky.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) : 0;
            boolean endCharging = endPlugged != 0
                    && (endStatus == BatteryManager.BATTERY_STATUS_CHARGING
                        || endStatus == BatteryManager.BATTERY_STATUS_FULL);
            if (p.getBoolean("calib_valid", false)
                    && p.getBoolean("session_use_counter", false)
                    && endCharging
                    && startPct >= 0 && endPct - startPct >= 15 && calibMah > 0) {
                double estMah = calibMah / ((endPct - startPct) / 100.0);
                int designMah = p.getInt("design_mah", 0);
                double health = designMah > 0 ? estMah / designMah * 100.0 : -1;
                Store.addHealthHistory(this, "校正", estMah, health, end[1] / 10.0, endPct);
            }
            p.edit()
                .putBoolean("measuring", false)
                .putInt("sessions", p.getInt("sessions", 0) + 1)
                .remove("session_start_pct")
                .remove("session_start_temp")
                .remove("calib_start_pct")
                .remove("calib_valid")
                .remove("session_use_counter")
                .apply();
        }
        handler.removeCallbacks(loop);
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
    }

    @Override public void onDestroy() {
        handler.removeCallbacks(loop);
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        super.onDestroy();
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            nm.createNotificationChannel(new NotificationChannel(
                    CH, "容量測定", NotificationManager.IMPORTANCE_LOW));
        }
    }

    private Notification buildNotification(String text) {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent openPi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent stop = new Intent(this, MeasureService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 1, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CH)
                : new Notification.Builder(this);
        return b.setContentTitle("バッテリー容量メーター")
                .setContentText(text)
                .setSmallIcon(android.R.drawable.ic_lock_idle_charging)
                .setContentIntent(openPi)
                .addAction(new Notification.Action.Builder(null, "測定を終了", stopPi).build())
                .setOngoing(true)
                .build();
    }
}
