package jp.batterymeter.app;

import android.app.Activity;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public class HelpActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);
        root.setBackgroundColor(0xFF101418);
        scroll.addView(root);
        TextView title = new TextView(this);
        title.setText("使い方・正確に測る手順");
        title.setTextSize(22); title.setTextColor(0xFFF2F5F7);
        root.addView(title);
        TextView body = new TextView(this);
        body.setTextSize(15); body.setTextColor(0xFFD6DEE4);
        body.setText(
            "\n1. モバイルバッテリーを満充電する\n"
            + "2. スマホの残量をなるべく減らす（20%以下が目安）\n"
            + "3. このアプリで「測定を開始する」を押す\n"
            + "4. モバイルバッテリーからスマホを充電する。測定中はスマホを使わず、画面OFFが理想\n"
            + "5. スマホが満充電になったら「測定を終了して合算する」\n"
            + "6. スマホをまた減らして、モバイルバッテリーが空になるまで 3〜5 を繰り返す\n"
            + "7. 合算記録の「実容量の推定」が、モバイルバッテリーのおおよその実容量\n"
            + "\n【仕組み】\n"
            + "スマホへ入った電荷（mAh）と電力量（Wh）を記録し、変換効率（既定85%）で割り戻して、3.7V換算のセル容量を推定します。定格容量（例: 25,000mAh）はセルの公称値なので、実際にスマホへ入る量は効率の分だけ少なくなります。\n"
            + "\n【誤差の要因】\n"
            + "・変換効率は製品・出力・温度で変わります（80〜90%程度）\n"
            + "・測定中にスマホを使うと、その消費分だけ少なく出ます\n"
            + "・充電カウンタが取れない端末では電流の積算で代用し、誤差が増えます\n"
            + "・スマホ側の充電制御（80%制限など）があると、その分で止まります\n"
            + "・あくまで推定値です。定格との比較は目安として見てください\n"
            + "\n画面OFF中もフォアグラウンドサービスで記録を続けます。停止はアプリ内ボタンか通知からできます。"
            + "\n\n【スマホ本体の劣化（健康度）】\n"
            + "設計容量（機種スペックのバッテリー容量mAh）を入力すると、推定満充電容量÷設計容量で健康度を表示します。90%以上=良好、80〜90%=やや劣化、80%未満=劣化が目安です。100%超は推定誤差の可能性があります。"
            + "\n・残量が低いときは誤差が大きいので、残量50%以上で「今の推定を記録」してください"
            + "\n・残量が15ポイント以上増える充電測定を終えると、流入量から推定した「校正」記録が自動で履歴に入ります"
            + "\n・充電の途中でケーブルを抜いて放電すると校正記録はされません。画面OFFが理想です"
            + "\n・充電カウンタが取れない端末では健康度を推定できません"
            + "\n・メーカー公称の劣化度とは測り方が違うため、数%程度のずれは普通です");
        root.addView(body);
        setContentView(scroll);
    }
}
