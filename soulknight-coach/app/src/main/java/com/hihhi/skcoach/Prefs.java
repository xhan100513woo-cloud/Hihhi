package com.hihhi.skcoach;

import android.content.Context;
import android.content.SharedPreferences;

/** 설정과 사용량. 앱 전용 저장소에만 남는다. */
final class Prefs {
    static final String[] MODELS = {"claude-opus-5-6", "claude-haiku-5-5"};
    // 100만 토큰당 달러 {입력, 출력}
    private static final double[][] PRICES = {{4, 20}, {0.1, 0.5}};
    static final int[] SECONDS = {5, 10, 20, 0}; // 0 = 버튼을 누를 때만

    private final SharedPreferences sp;

    Prefs(Context c) { sp = c.getSharedPreferences("coach", Context.MODE_PRIVATE); }

    String key() { return sp.getString("key", ""); }
    String hero() { return sp.getString("hero", ""); }
    int model() { return Math.min(sp.getInt("model", 0), MODELS.length - 1); }
    int interval() { return Math.min(sp.getInt("interval", 1), SECONDS.length - 1); }

    void save(String key, String hero, int model, int interval) {
        sp.edit().putString("key", key).putString("hero", hero).putInt("model", model).putInt("interval", interval).apply();
    }

    int calls() { return sp.getInt("calls", 0); }
    float dollars() { return sp.getFloat("dollars", 0); }

    void addUsage(int model, long in, long out) {
        double cost = (in * PRICES[model][0] + out * PRICES[model][1]) / 1e6;
        sp.edit().putInt("calls", calls() + 1).putFloat("dollars", (float) (dollars() + cost)).apply();
    }

    void resetUsage() { sp.edit().remove("calls").remove("dollars").apply(); }
}
