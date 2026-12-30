package com.hihhi.skcoach;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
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
import android.widget.AdapterView;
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
    private LinearLayout box, free, paid;
    private EditText key, hero, memo;
    private Spinner mode, weapon, interval;
    private Button go;
    private TextView msg, usage, info;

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

        text("분석 방식", 14);
        mode = pick(prefs.mode(), "무료 (키 필요 없음)", "AI 정확하게 (Opus 5.6, 유료)", "AI 저렴하게 (Haiku 5.5, 유료)");

        LinearLayout page = box;
        free = section(page);
        text("주로 쓰는 무기", 14);
        weapon = pick(prefs.weapon(), Guide.WEAPONS);
        text("내 공략 메모 (선택)", 14);
        memo = edit("해골왕: 왼쪽으로 돌면서 쏘기", prefs.memo());
        memo.setSingleLine(false);
        text("한 줄에 하나씩 '낱말: 조언'으로 적으면, 그 낱말이 게임 화면에 보일 때 조언이 나옵니다.", 13);

        button("보스 공략 모두 보기 (" + Bosses.ALL.size() + "종)").setOnClickListener(v ->
            book());
        button("무기 피해량 분석").setOnClickListener(v -> startActivity(new Intent(this, WeaponsActivity.class)));

        paid = section(page);
        text("Claude API 키", 14);
        key = edit("sk-ant-…", prefs.key());
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        text("키는 이 폰에만 저장됩니다. platform.claude.com 에서 만들 수 있고, 쓴 만큼 요금이 나와요.", 13);
        text("내 캐릭터 (선택)", 14);
        hero = edit("예: 기사", prefs.hero());
        text("분석 간격", 14);
        interval = pick(prefs.interval(), "5초마다", "10초마다", "20초마다", "버튼을 누를 때만");
        usage = text("", 14);
        button("사용량 기록 지우기").setOnClickListener(v -> { prefs.resetUsage(); refresh(); });

        box = page;
        mode.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> a, View v, int at, long id) { refresh(); }
            @Override public void onNothingSelected(AdapterView<?> a) { }
        });

        go = button("");
        go.setBackgroundColor(0xFFC93636);
        go.setOnClickListener(v -> press());
        msg = text("", 15);
        info = text("", 14);
        text("안드로이드 14 이상에서는 '앱 하나만 공유'로 소울나이트만 고르는 것이 안전합니다.\n\n"
            + "빨간 버튼: 누르면 바로 분석, 길게 누르면 자동 분석 켜기/끄기, 끌면 이동. "
            + "공략은 틀릴 수 있습니다. 비공식 팬 제작 앱입니다.", 14);
        setContentView(sv);
    }

    @Override protected void onResume() { super.onResume(); CoachService.onChange = this::refresh; refresh(); }
    @Override protected void onPause() { super.onPause(); CoachService.onChange = null; save(); }

    private void save() {
        prefs.save(mode.getSelectedItemPosition(), weapon.getSelectedItemPosition(), memo.getText().toString(),
            key.getText().toString().trim(), hero.getText().toString().trim(),
            interval.getSelectedItemPosition());
    }

    private void refresh() {
        go.setText(CoachService.running ? "코치 끄기" : Settings.canDrawOverlays(this) ? "코치 켜기" : "1단계: 다른 앱 위에 표시 허용하기");
        boolean isFree = mode.getSelectedItemPosition() == Prefs.FREE;
        free.setVisibility(isFree ? View.VISIBLE : View.GONE);
        paid.setVisibility(isFree ? View.GONE : View.VISIBLE);
        info.setText(isFree
            ? "무료 방식은 폰 안에서 화면의 글자를 읽어 공략과 맞춥니다. 화면은 밖으로 전송되지 않아요. "
                + "글자가 없는 장면이나 적의 움직임은 알아보지 못합니다. 글자 인식 기능(Google ML Kit)이 성능 통계를 Google에 보낼 수 있습니다."
            : "AI 방식은 켜져 있는 동안 화면을 Anthropic 서버로 전송합니다. 다른 앱을 쓸 때는 꺼 주세요.");
        usage.setText(String.format(Locale.KOREA, "지금까지 %d번 분석, 약 $%.3f 사용", prefs.calls(), prefs.dollars()));
    }

    /** 보스 목록. 이름을 누르면 상세 공략이 열리고, 닫으면 목록으로 돌아온다. */
    private void book() {
        String[] names = new String[Bosses.ALL.size()];
        for (int i = 0; i < names.length; i++) names[i] = Bosses.ALL.get(i).area() + " · " + Bosses.ALL.get(i).name();
        AlertDialog list = new AlertDialog.Builder(this).setTitle("보스 공략").setItems(names, null).setPositiveButton("닫기", null).create();
        list.getListView().setOnItemClickListener((a, v, i, id) ->
            new AlertDialog.Builder(this).setTitle("보스 공략").setMessage(Bosses.ALL.get(i).full()).setPositiveButton("목록으로", null).show());
        list.show();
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
        if (prefs.mode() != Prefs.FREE && !prefs.key().matches("sk-ant-[\\x21-\\x7e]+")) {
            msg.setText("sk-ant- 로 시작하는 Claude API 키를 넣거나, 분석 방식을 무료로 바꿔 주세요.");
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

    /** 이후에 만드는 항목이 들어갈 묶음. 분석 방식에 따라 통째로 보이거나 숨긴다. */
    private LinearLayout section(LinearLayout page) {
        LinearLayout s = new LinearLayout(this);
        s.setOrientation(LinearLayout.VERTICAL);
        box = page;
        add(s, 0);
        box = s;
        return s;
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
