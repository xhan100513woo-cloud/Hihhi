package com.hihhi.skcoach;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.Locale;

public class MainActivity extends Activity {
    private static final int CAPTURE = 1;
    private Prefs prefs;
    private LinearLayout box;
    private EditText key, hero;
    private Spinner model, interval;
    private Button go;
    private TextView msg, usage;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        int p = dp(20);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(p, p, p, p);
        ScrollView sv = new ScrollView(this);
        sv.setFitsSystemWindows(true);
        sv.addView(box);

        text("소울나이트 코치", 26);
        text("게임 화면을 읽고 공략을 게임 위에 바로 띄워 줍니다.", 15);

        text("Claude API 키", 14);
        key = edit("sk-ant-…", prefs.key());
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        text("키는 이 폰에만 저장됩니다. platform.claude.com 에서 만들 수 있어요.", 13);

        text("내 캐릭터 (선택)", 14);
        hero = edit("예: 기사", prefs.hero());

        text("분석 방식", 14);
        model = pick(prefs.model(), "정확하게 (Opus 5.6)", "빠르고 저렴하게 (Haiku 5.5)");
        text("분석 간격", 14);
        interval = pick(prefs.interval(), "5초마다", "10초마다", "20초마다", "버튼을 누를 때만");

        go = button("");
        go.setBackgroundColor(0xFFC93636);
        go.setOnClickListener(v -> press());
        msg = text("", 15);
        usage = text("", 14);
        button("사용량 기록 지우기").setOnClickListener(v -> { prefs.resetUsage(); refresh(); });
        text("켜져 있는 동안 화면이 분석을 위해 Anthropic 서버로 전송됩니다. 다른 앱을 쓸 때는 꺼 주세요. "
            + "안드로이드 14 이상에서는 '앱 하나만 공유'로 소울나이트만 고르는 것이 안전합니다.\n\n"
            + "빨간 버튼: 누르면 바로 분석, 길게 누르면 자동 분석 켜기/끄기, 끌면 이동. "
            + "AI의 답은 틀릴 수 있습니다. 비공식 팬 제작 앱입니다.", 14);
        setContentView(sv);
    }

    @Override protected void onResume() { super.onResume(); CoachService.onChange = this::refresh; refresh(); }
    @Override protected void onPause() { super.onPause(); CoachService.onChange = null; save(); }

    private void save() {
        prefs.save(key.getText().toString().trim(), hero.getText().toString().trim(),
            model.getSelectedItemPosition(), interval.getSelectedItemPosition());
    }

    private void refresh() {
        go.setText(CoachService.running ? "코치 끄기" : Settings.canDrawOverlays(this) ? "코치 켜기" : "1단계: 다른 앱 위에 표시 허용하기");
        usage.setText(String.format(Locale.KOREA, "지금까지 %d번 분석, 약 $%.3f 사용", prefs.calls(), prefs.dollars()));
    }

    private void press() {
        msg.setText("");
        if (CoachService.running) {
            stopService(new Intent(this, CoachService.class));
            return;
        }
        save();
        if (!Settings.canDrawOverlays(this)) {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
            return;
        }
        if (!prefs.key().matches("sk-ant-[\\x21-\\x7e]+")) {
            msg.setText("sk-ant- 로 시작하는 Claude API 키를 먼저 넣어 주세요.");
            return;
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 2);
        else capture();
    }

    // 알림은 거절해도 코치를 쓸 수 있다
    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) { if (code == 2) capture(); }

    private void capture() {
        startActivityForResult(getSystemService(MediaProjectionManager.class).createScreenCaptureIntent(), CAPTURE);
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        if (code != CAPTURE) return;
        if (result != RESULT_OK || data == null) { msg.setText("화면 공유를 허용해야 공략을 볼 수 있어요."); return; }
        startForegroundService(new Intent(this, CoachService.class).putExtra("code", result).putExtra("data", data));
        msg.setText("켜졌어요. 이제 소울나이트를 실행하세요.");
    }

    // ── 화면 만들기 도우미 ──
    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private <T extends View> T add(T v, int top) {
        var lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(top);
        box.addView(v, lp);
        return v;
    }

    private TextView text(String s, int sp) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(0xFFF6EFDC);
        return add(t, 10);
    }

    private EditText edit(String hint, String value) {
        EditText e = new EditText(this);
        e.setHint(hint); e.setText(value); e.setSingleLine(true); e.setMinHeight(dp(48));
        return add(e, 0);
    }

    private Spinner pick(int at, String... items) {
        Spinner s = new Spinner(this);
        s.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, items));
        s.setSelection(at);
        return add(s, 0);
    }

    private Button button(String s) {
        Button b = new Button(this);
        b.setText(s); b.setTextColor(Color.WHITE); b.setAllCaps(false); b.setMinHeight(dp(52));
        return add(b, 14);
    }
}
