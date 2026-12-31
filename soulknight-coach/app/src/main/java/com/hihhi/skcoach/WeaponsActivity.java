package com.hihhi.skcoach;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/** 무기 목록과 상세 분석. */
public class WeaponsActivity extends Activity {
    private List<Weapons.Weapon> all, shown = List.of();
    private EditText query;
    private Spinner type, sort;
    private TextView count;
    private ListView list;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try (var in = getAssets().open("weapons.tsv")) {
            var out = new ByteArrayOutputStream(); // readAllBytes는 안드로이드 13부터 있다
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            all = Weapons.parse(new String(out.toByteArray(), StandardCharsets.UTF_8));
        } catch (IOException e) { throw new IllegalStateException(e); }

        int pad = Math.round(16 * getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad, pad, 0);
        LinearLayout root = new LinearLayout(this);
        root.setFitsSystemWindows(true);
        root.addView(box, new LinearLayout.LayoutParams(-1, -1));

        text(box, "무기 피해량 분석", 22);
        text(box, "이름이나, 게임에 보이는 숫자를 '피해 에너지 치명타 퍼짐' 순서로 적으세요. 예: 3 1 10 5", 14);
        query = new EditText(this);
        query.setHint("이름 또는 숫자");
        query.setSingleLine(true);
        box.addView(query);
        List<String> types = new ArrayList<>(List.of("모든 종류"));
        TreeSet<String> names = new TreeSet<>();
        for (Weapons.Weapon w : all) names.add(w.type());
        types.addAll(names);
        type = spinner(box, types);
        sort = spinner(box, List.of(Weapons.SORTS));
        count = text(box, "", 13);
        list = new ListView(this);
        box.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        refresh(); // 첫 선택 이벤트를 기다리는 동안 목록이 비어 보이지 않게
        setContentView(root);

        query.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int c, int d) { }
            @Override public void onTextChanged(CharSequence s, int a, int c, int d) { }
            @Override public void afterTextChanged(Editable e) { refresh(); }
        });
        var changed = new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> a, View v, int at, long id) { refresh(); }
            @Override public void onNothingSelected(AdapterView<?> a) { }
        };
        type.setOnItemSelectedListener(changed);
        sort.setOnItemSelectedListener(changed);
        list.setOnItemClickListener((a, v, at, id) -> new AlertDialog.Builder(this).setTitle(shown.get(at).name())
            .setMessage(Weapons.detail(shown.get(at), all)).setPositiveButton("닫기", null).show());
    }

    private void refresh() {
        shown = Weapons.find(all, query.getText().toString(), type.getSelectedItemPosition() == 0 ? null : (String) type.getSelectedItem(),
            sort.getSelectedItemPosition());
        List<String> lines = new ArrayList<>();
        for (Weapons.Weapon w : shown) lines.add(w.line());
        count.setText(shown.size() + "종 · ※는 뜻을 옮긴 이름이라 게임과 다를 수 있어요\n자료: 모에걸백과 (CC BY-NC-SA 4.0), 초당 횟수: 시유 측정");
        list.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, lines));
    }

    private Spinner spinner(LinearLayout box, List<String> items) {
        Spinner s = new Spinner(this);
        s.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, items));
        box.addView(s);
        return s;
    }

    private TextView text(LinearLayout box, String s, int size) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        box.addView(t);
        return t;
    }
}
