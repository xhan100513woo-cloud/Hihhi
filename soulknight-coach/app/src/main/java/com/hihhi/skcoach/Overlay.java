package com.hihhi.skcoach;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** 게임 위의 동그란 버튼과 공략 창. 공략 창은 터치를 게임으로 통과시킨다. */
final class Overlay {
    interface Actions { void analyze(); void toggleAuto(); }

    private final Context ctx;
    private final WindowManager wm;
    private final TextView bubble, panel;
    private final WindowManager.LayoutParams bp, pp;
    private final int size;
    private final float dp;
    private final Point[] spots = new Point[2]; // 버튼 위치를 세로, 가로 따로 기억한다
    private int side = -1;
    private static final int LONG = 120; // 이보다 긴 글은 넓은 창에 보여 준다

    @SuppressLint("ClickableViewAccessibility")
    Overlay(Context ctx, Actions actions) {
        this.ctx = ctx;
        wm = ctx.getSystemService(WindowManager.class);
        dp = ctx.getResources().getDisplayMetrics().density;
        size = Math.round(46 * dp);

        bubble = new TextView(ctx);
        bubble.setGravity(Gravity.CENTER);
        bubble.setTextColor(Color.WHITE);
        bubble.setTextSize(13);
        bubble.setContentDescription("공략 분석. 길게 누르면 자동 분석 켜기 또는 끄기");
        bp = params(size, size, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);

        panel = new TextView(ctx);
        panel.setTextColor(Color.WHITE);
        panel.setTextSize(14);
        panel.setLineSpacing(2 * dp, 1);
        int pad = Math.round(8 * dp);
        panel.setPadding(pad + 4, pad, pad + 4, pad);
        panel.setBackground(shape(0xFF0F2829, 6));
        pp = params(0, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
        // 안드로이드 12부터 이보다 진한 창은 뒤의 게임으로 터치가 통과되지 않는다
        pp.alpha = 0.78f;

        place();
        wm.addView(panel, pp);
        wm.addView(bubble, bp);
        panel.setVisibility(View.GONE);

        int slop = ViewConfiguration.get(ctx).getScaledTouchSlop();
        bubble.setOnTouchListener(new View.OnTouchListener() {
            float dx, dy, x0, y0;
            boolean moved, held;
            final Runnable hold = () -> { held = true; actions.toggleAuto(); };

            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN -> {
                        x0 = e.getRawX(); y0 = e.getRawY(); dx = bp.x - x0; dy = bp.y - y0;
                        moved = held = false;
                        v.postDelayed(hold, ViewConfiguration.getLongPressTimeout());
                    }
                    case MotionEvent.ACTION_MOVE -> {
                        if (!moved && Math.hypot(e.getRawX() - x0, e.getRawY() - y0) > slop) { moved = true; v.removeCallbacks(hold); }
                        if (moved) { bp.x = Math.round(e.getRawX() + dx); bp.y = Math.round(e.getRawY() + dy); update(); }
                    }
                    case MotionEvent.ACTION_UP -> { v.removeCallbacks(hold); if (!moved && !held) actions.analyze(); }
                    case MotionEvent.ACTION_CANCEL -> v.removeCallbacks(hold);
                    default -> { }
                }
                return true;
            }
        });
    }

    private WindowManager.LayoutParams params(int w, int h, int flags) {
        var p = new WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.LEFT;
        return p;
    }

    private GradientDrawable shape(int color, float radius) {
        var d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius * dp);
        return d;
    }

    @SuppressWarnings("deprecation")
    private Point screen() {
        Point p = new Point();
        ctx.getSystemService(android.hardware.display.DisplayManager.class)
            .getDisplay(android.view.Display.DEFAULT_DISPLAY).getRealSize(p);
        return p;
    }

    private void place() {
        Point s = screen();
        int now = s.x > s.y ? 1 : 0;
        if (now != side) {
            if (side >= 0) spots[side] = new Point(bp.x, bp.y);
            side = now;
            // 가로에서는 게임의 왼쪽 위 체력 표시와 오른쪽 위 지도를 피해 가운데 위에 둔다
            Point at = spots[now] != null ? spots[now] : new Point(Math.round(now == 1 ? s.x * 0.27f : 8 * dp), Math.round(6 * dp));
            bp.x = at.x;
            bp.y = at.y;
        }
        bp.x = Math.max(0, Math.min(bp.x, s.x - size));
        bp.y = Math.max(0, Math.min(bp.y, s.y - size));
        int gap = Math.round(6 * dp);
        pp.width = Math.min(Math.round(330 * dp), s.x - size - 3 * gap);
        if (panel.length() > LONG) { // 버튼을 덮지 않게 옆에 남은 만큼만 넓힌다
            int room = Math.max(bp.x - gap, s.x - bp.x - size - gap);
            pp.width = Math.max(pp.width, Math.min(Math.round(460 * dp), room));
        }
        boolean right = bp.x + size + gap + pp.width <= s.x;
        pp.x = right ? bp.x + size + gap : Math.max(0, bp.x - gap - pp.width);
        pp.y = bp.y;
    }

    /** 긴 공략도 화면 밖으로 잘리지 않게 글씨를 줄이고, 아래로 넘치면 위로 올린다. */
    private void fit() {
        int tall = screen().y;
        for (int sp = 14; sp >= 9; sp--) {
            panel.setTextSize(sp);
            panel.measure(View.MeasureSpec.makeMeasureSpec(pp.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED);
            if (panel.getMeasuredHeight() <= tall) break;
        }
        pp.y = Math.max(0, Math.min(pp.y, tall - panel.getMeasuredHeight()));
    }

    /** 회전하거나 끌었을 때 화면 안으로 다시 배치한다. */
    void update() {
        place();
        fit();
        wm.updateViewLayout(bubble, bp);
        wm.updateViewLayout(panel, pp);
    }

    /** 우리 창의 위치. 폭 w, 높이 h 로 캡처한 그림의 좌표로 준다. */
    List<Rect> bounds(int w, int h) {
        Point s = screen();
        float kx = (float) w / s.x, ky = (float) h / s.y;
        List<Rect> out = new ArrayList<>();
        out.add(new Rect(Math.round(bp.x * kx), Math.round(bp.y * ky), Math.round((bp.x + size) * kx), Math.round((bp.y + size) * ky)));
        if (panel.getVisibility() == View.VISIBLE)
            out.add(new Rect(Math.round(pp.x * kx), Math.round(pp.y * ky), Math.round((pp.x + pp.width) * kx), Math.round((pp.y + panel.getHeight()) * ky)));
        return out;
    }

    void state(boolean auto, boolean busy) {
        bubble.setText(busy ? "···" : auto ? "자동" : "분석");
        bubble.setBackground(shape(auto ? 0xCCC93636 : 0xCC4A5A5C, 23));
    }

    void say(String text) {
        panel.setText(text);
        panel.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
        update();
    }

    void close() { wm.removeView(bubble); wm.removeView(panel); }
}
