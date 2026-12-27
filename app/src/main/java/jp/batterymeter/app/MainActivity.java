package jp.batterymeter.app;

import android.app.Activity;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends Activity {
    private TextView phoneView, healthView, historyView, sessionView, totalView, effLabel;
    private Button startStop;
    private EditText ratedInput, designInput;
    private double currentEstMah = -1, currentHealthPct = -1, currentTempC = 0;
    private int currentPct = -1;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresher = new Runnable() {
        @Override public void run() {
            refresh();
            handler.postDelayed(this, 1000);
        }
    };

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    private TextView label(String s, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        return t;
    }
    private LinearLayout.LayoutParams block(int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(top); return p;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        }
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(24), dp(20), dp(24));
        root.setBackgroundColor(0xFF101418);
        scroll.addView(root);

        root.addView(label("バッテリー容量メーター", 26, 0xFFF2F5F7));
        root.addView(label("モバイルバッテリーの実容量と、スマホ本体バッテリーの劣化（健康度）を推定します", 14, 0xFFA8B3BA), block(4));

        root.addView(label("スマホ本体バッテリー", 18, 0xFFF2F5F7), block(20));
        phoneView = label("", 15, 0xFFD6DEE4);
        root.addView(phoneView, block(6));

        root.addView(label("バッテリー劣化（健康度）", 18, 0xFFF2F5F7), block(24));
        healthView = label("", 30, 0xFFF2F5F7);
        root.addView(healthView, block(6));
        root.addView(label("スマホの設計容量（定格 mAh）を入力してください。機種のスペック表のバッテリー容量です。", 14, 0xFFA8B3BA), block(10));
        designInput = new EditText(this);
        designInput.setInputType(2); // number
        designInput.setTextColor(0xFFF2F5F7);
        designInput.setHint("例: 5000");
        designInput.setHintTextColor(0xFF8A959D);
        int savedDesign = Store.prefs(this).getInt("design_mah", 0);
        if (savedDesign > 0) designInput.setText(String.valueOf(savedDesign));
        root.addView(designInput, block(4));
        Button saveDesign = new Button(this);
        saveDesign.setText("設計容量を保存");
        root.addView(saveDesign, block(6));
        saveDesign.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    int r = Integer.parseInt(designInput.getText().toString().trim());
                    if (r <= 0) throw new NumberFormatException();
                    Store.prefs(MainActivity.this).edit().putInt("design_mah", r).apply();
                    Toast.makeText(MainActivity.this, "保存しました", Toast.LENGTH_SHORT).show();
                    refresh();
                } catch (NumberFormatException e) {
                    Toast.makeText(MainActivity.this, "設計容量を数字で入力してください", Toast.LENGTH_SHORT).show();
                }
            }
        });
        Button recordHealth = new Button(this);
        recordHealth.setText("今の推定を記録");
        root.addView(recordHealth, block(10));
        recordHealth.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (currentEstMah <= 0) {
                    Toast.makeText(MainActivity.this,
                            "この端末では満充電容量を推定できないため記録できません", Toast.LENGTH_LONG).show();
                    return;
                }
                Store.addHealthHistory(MainActivity.this, "スナップショット",
                        currentEstMah, currentHealthPct, currentTempC, currentPct);
                Toast.makeText(MainActivity.this, "記録しました", Toast.LENGTH_SHORT).show();
                refresh();
            }
        });
        root.addView(label("健康度の履歴", 16, 0xFFF2F5F7), block(16));
        historyView = label("", 14, 0xFFD6DEE4);
        root.addView(historyView, block(6));
        Button clearHistory = new Button(this);
        clearHistory.setText("履歴を全削除");
        root.addView(clearHistory, block(8));
        clearHistory.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Store.clearHealthHistory(MainActivity.this);
                Toast.makeText(MainActivity.this, "履歴を削除しました", Toast.LENGTH_SHORT).show();
                refresh();
            }
        });

        root.addView(label("モバイルバッテリー容量測定", 18, 0xFFF2F5F7), block(24));
        sessionView = label("", 15, 0xFFD6DEE4);
        root.addView(sessionView, block(6));
        startStop = new Button(this);
        startStop.setTextSize(17);
        root.addView(startStop, block(10));
        startStop.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleMeasure(); }
        });

        totalView = label("", 15, 0xFFD6DEE4);
        root.addView(totalView, block(16));

        root.addView(label("モバイルバッテリーの定格容量 (mAh)", 14, 0xFFA8B3BA), block(16));
        ratedInput = new EditText(this);
        ratedInput.setInputType(2); // number
        ratedInput.setTextColor(0xFFF2F5F7);
        ratedInput.setText(String.valueOf(Store.prefs(this).getInt("rated", 25000)));
        root.addView(ratedInput, block(4));
        Button saveRated = new Button(this);
        saveRated.setText("定格容量を保存");
        root.addView(saveRated, block(6));
        saveRated.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    int r = Integer.parseInt(ratedInput.getText().toString().trim());
                    if (r > 0) {
                        Store.prefs(MainActivity.this).edit().putInt("rated", r).apply();
                        Toast.makeText(MainActivity.this, "保存しました", Toast.LENGTH_SHORT).show();
                        refresh();
                    }
                } catch (NumberFormatException e) {
                    Toast.makeText(MainActivity.this, "数字を入力してください", Toast.LENGTH_SHORT).show();
                }
            }
        });

        effLabel = label("", 14, 0xFFA8B3BA);
        root.addView(effLabel, block(16));
        SeekBar eff = new SeekBar(this);
        eff.setMax(30); // 70〜100%
        eff.setProgress(Store.prefs(this).getInt("efficiency", 85) - 70);
        root.addView(eff, block(4));
        eff.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                Store.prefs(MainActivity.this).edit().putInt("efficiency", 70 + p).apply();
                refresh();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });

        Button reset = new Button(this);
        reset.setText("合算記録をリセット");
        root.addView(reset, block(20));
        reset.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (Store.prefs(MainActivity.this).getBoolean("measuring", false)) {
                    Toast.makeText(MainActivity.this, "測定中はリセットできません", Toast.LENGTH_SHORT).show();
                    return;
                }
                Store.putD(MainActivity.this, "total_mah", 0);
                Store.putD(MainActivity.this, "total_wh", 0);
                Store.prefs(MainActivity.this).edit().putInt("sessions", 0).apply();
                refresh();
            }
        });

        Button help = new Button(this);
        help.setText("使い方・正確に測る手順");
        root.addView(help, block(10));
        help.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, HelpActivity.class));
            }
        });

        root.addView(label("※ 表示はすべて推定値です。端末や充電条件で誤差が出ます。", 13, 0xFF8A959D), block(16));
        setContentView(scroll);
    }

    private void toggleMeasure() {
        SharedPreferences p = Store.prefs(this);
        Intent i = new Intent(this, MeasureService.class);
        if (p.getBoolean("measuring", false)) {
            i.setAction(MeasureService.ACTION_STOP);
            startService(i);
            Toast.makeText(this, "測定を終了して合算しました", Toast.LENGTH_SHORT).show();
        } else {
            i.setAction(MeasureService.ACTION_START);
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
            Toast.makeText(this, "測定開始。モバイルバッテリーで充電してください", Toast.LENGTH_LONG).show();
        }
        handler.postDelayed(new Runnable() {
            @Override public void run() { refresh(); }
        }, 600);
    }

    private void refresh() {
        BatteryManager bm = (BatteryManager) getSystemService(BATTERY_SERVICE);
        Intent sticky = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int level = -1, scale = 100, voltageMv = 0, temp = 0, status = 0, plugged = 0;
        if (sticky != null) {
            level = sticky.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            scale = sticky.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            voltageMv = sticky.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0);
            temp = sticky.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0);
            status = sticky.getIntExtra(BatteryManager.EXTRA_STATUS, 0);
            plugged = sticky.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        }
        int pct = level >= 0 && scale > 0 ? level * 100 / scale : -1;
        long counter = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
        long current = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
        int cycleCount = -1;
        if (sticky != null && Build.VERSION.SDK_INT >= 34) {
            cycleCount = sticky.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1);
        }
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.JAPAN, "残量: %s\n", pct >= 0 ? pct + "%" : "取得不可"));
        sb.append(String.format(Locale.JAPAN, "電圧: %.2f V　温度: %.1f ℃\n",
                voltageMv / 1000.0, temp / 10.0));
        sb.append("状態: ").append(statusText(status, plugged)).append("\n");
        boolean chargingNow = status == BatteryManager.BATTERY_STATUS_CHARGING;
        if (current != Long.MIN_VALUE && current != 0) {
            sb.append(String.format(Locale.JAPAN, "電流: %.0f mA（符号は端末依存）\n",
                    Math.abs(current) / 1000.0));
            if (chargingNow && voltageMv > 0) {
                double watts = Math.abs(current) / 1000000.0 * (voltageMv / 1000.0);
                sb.append(String.format(Locale.JAPAN, "充電電力: 約 %.1f W\n", watts));
            } else {
                sb.append("充電電力: 充電中のみ表示\n");
            }
        } else {
            sb.append("電流: 取得不可\n充電電力: 取得不可\n");
        }
        sb.append(cycleCount >= 0
                ? String.format(Locale.JAPAN, "充電サイクル数: %d 回\n", cycleCount)
                : "充電サイクル数: 取得不可\n");
        currentPct = pct;
        currentTempC = temp / 10.0;
        currentEstMah = -1;
        if (counter != Long.MIN_VALUE && counter > 0) {
            sb.append(String.format(Locale.JAPAN, "充電カウンタ: %.0f mAh\n", counter / 1000.0));
            if (pct > 0) {
                currentEstMah = counter / 1000.0 * 100.0 / pct;
                sb.append(String.format(Locale.JAPAN, "満充電容量の推定: 約 %.0f mAh", currentEstMah));
            } else {
                sb.append("満充電容量の推定: 残量が取れないため不可");
            }
        } else {
            sb.append("充電カウンタ: 取得不可（この端末では満充電容量を推定できません）");
        }
        phoneView.setText(sb.toString());

        int designMah = Store.prefs(this).getInt("design_mah", 0);
        currentHealthPct = -1;
        StringBuilder hb = new StringBuilder();
        if (currentEstMah <= 0) {
            hb.append("健康度: 推定不可\n");
            hb.append("充電カウンタを取得できない端末では、劣化の推定ができません。");
        } else if (designMah <= 0) {
            hb.append("健康度: 設計容量を入力してください\n");
            hb.append(String.format(Locale.JAPAN,
                    "現在の推定満充電容量は約 %.0f mAh です。設計容量を保存すると健康度（%%）を表示します。",
                    currentEstMah));
        } else {
            currentHealthPct = currentEstMah / designMah * 100.0;
            hb.append(String.format(Locale.JAPAN, "健康度 約 %.0f%%（%s）\n",
                    currentHealthPct, healthRank(currentHealthPct)));
            hb.append(String.format(Locale.JAPAN,
                    "推定満充電容量 約 %.0f mAh / 設計容量 %d mAh",
                    currentEstMah, designMah));
            if (currentHealthPct > 100.0) {
                hb.append("\n※100%超は推定誤差の可能性があります。設計容量の入力ミスも確認してください。");
            }
        }
        if (pct >= 0 && pct < 50 && currentEstMah > 0) {
            hb.append("\n※残量が低いときは推定誤差が大きくなります。残量50%以上、できれば高残量で記録してください。");
        }
        hb.append("\n※健康度は推定値です。温度・残量表示の丸め・端末の計測精度で数%程度ぶれます。");
        healthView.setText(hb.toString());
        historyView.setText(formatHistory());

        SharedPreferences p = Store.prefs(this);
        boolean measuring = p.getBoolean("measuring", false);
        startStop.setText(measuring ? "測定を終了して合算する" : "測定を開始する");
        if (measuring) {
            long elapsed = (System.currentTimeMillis() - p.getLong("session_start", 0)) / 1000;
            double mah = Store.getD(this, "session_mah", 0);
            double wh = Store.getD(this, "session_wh", 0);
            double avgW = elapsed > 0 ? wh / (elapsed / 3600.0) : 0;
            sessionView.setText(String.format(Locale.JAPAN,
                    "測定中… 経過 %d:%02d:%02d\nスマホへ入った電荷: %.0f mAh（約 %.2f Wh）\n平均電力: 約 %.1f W",
                    elapsed / 3600, (elapsed % 3600) / 60, elapsed % 60, mah, wh, avgW));
        } else {
            sessionView.setText("測定していません。モバイルバッテリーを満充電し、スマホを減らしてから開始してください。");
        }

        double totalMah = Store.getD(this, "total_mah", 0);
        double totalWh = Store.getD(this, "total_wh", 0);
        int sessions = p.getInt("sessions", 0);
        int eff = p.getInt("efficiency", 85);
        int rated = p.getInt("rated", 25000);
        effLabel.setText(String.format(Locale.JAPAN, "変換効率の想定: %d%%", eff));
        // スマホへ入ったWh → 効率で割り戻し → 3.7V換算mAh
        double estMah = totalWh > 0 ? totalWh / (eff / 100.0) / 3.7 * 1000.0 : 0;
        totalView.setText(String.format(Locale.JAPAN,
                "合算記録（%d回分）: スマホへ入った電荷 %.0f mAh / 約 %.1f Wh\n"
                + "モバイルバッテリー実容量の推定: 約 %.0f mAh（3.7V換算・効率%d%%想定）\n"
                + "定格 %d mAh との比較: 約 %.0f%%",
                sessions, totalMah, totalWh, estMah, eff, rated,
                rated > 0 ? estMah / rated * 100.0 : 0));
    }

    private String healthRank(double healthPct) {
        if (healthPct > 100.0) return "推定誤差の可能性";
        if (healthPct >= 90.0) return "良好";
        if (healthPct >= 80.0) return "やや劣化";
        return "劣化";
    }

    private String formatHistory() {
        String raw = Store.healthHistory(this);
        if (raw.isEmpty()) {
            return "まだ記録がありません。「今の推定を記録」か、残量が15ポイント以上増える充電測定の終了で記録されます。";
        }
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.JAPAN);
        StringBuilder sb = new StringBuilder();
        for (String line : raw.split("\n")) {
            String[] f = line.split("\\|", -1);
            if (f.length < 6) continue;
            try {
                long when = Long.parseLong(f[0]);
                double est = Double.parseDouble(f[2]);
                double health = Double.parseDouble(f[3]);
                double tempC = Double.parseDouble(f[4]);
                int pct = Integer.parseInt(f[5]);
                if (sb.length() > 0) sb.append("\n");
                sb.append(fmt.format(new Date(when))).append("　").append(f[1])
                        .append(String.format(Locale.JAPAN, "　約 %.0f mAh", est));
                int designMah = Store.prefs(this).getInt("design_mah", 0);
                if (health < 0 && designMah > 0) health = est / designMah * 100.0;
                if (health >= 0) {
                    sb.append(String.format(Locale.JAPAN, "　健康度 約 %.0f%%", health));
                } else {
                    sb.append("　健康度 -");
                }
                sb.append(String.format(Locale.JAPAN, "　%.1f℃　残量 %d%%", tempC, pct));
            } catch (NumberFormatException ignored) {
                // 壊れた行は表示しない
            }
        }
        return sb.length() == 0 ? "まだ記録がありません。" : sb.toString();
    }

    private String statusText(int status, int plugged) {
        String s;
        switch (status) {
            case BatteryManager.BATTERY_STATUS_CHARGING: s = "充電中"; break;
            case BatteryManager.BATTERY_STATUS_FULL: s = "満充電"; break;
            case BatteryManager.BATTERY_STATUS_DISCHARGING: s = "放電中"; break;
            case BatteryManager.BATTERY_STATUS_NOT_CHARGING: s = "充電していません"; break;
            default: s = "不明";
        }
        if (plugged != 0) s += "（電源接続中）";
        return s;
    }

    @Override protected void onResume() {
        super.onResume();
        handler.post(refresher);
    }
    @Override protected void onPause() {
        super.onPause();
        handler.removeCallbacks(refresher);
    }
}
