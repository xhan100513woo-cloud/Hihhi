package com.hihhi.skcoach;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.Point;
import android.hardware.display.DisplayManager;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;
import android.view.Display;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 화면을 읽고, 분석을 맡기고, 결과를 게임 위에 띄운다. */
public class CoachService extends Service implements Overlay.Actions {
    static final String STOP = "stop";
    static boolean running;
    static Runnable onChange; // 설정 화면이 떠 있을 때 상태 변화를 알린다 (메인 스레드에서만 사용)

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService net = Executors.newSingleThreadExecutor();
    private final Runnable tick = () -> run(false);
    private Prefs prefs;
    private MediaProjection projection;
    private ScreenGrabber grabber;
    private Overlay overlay;
    private Coach coach;
    private DisplayManager displays;
    private boolean auto, busy, closed, ownSize;
    private int waitMs, strikes;
    private int[] seen;
    private String last = "";

    private final DisplayManager.DisplayListener rotation = new DisplayManager.DisplayListener() {
        @Override public void onDisplayAdded(int id) { }
        @Override public void onDisplayRemoved(int id) { }
        @Override public void onDisplayChanged(int id) {
            if (id != Display.DEFAULT_DISPLAY || grabber == null) return;
            Point s = screen();
            if (!ownSize) grabber.resize(s.x, s.y);
            overlay.update();
        }
    };

    private static void setRunning(boolean on) {
        running = on;
        if (onChange != null) onChange.run();
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (i == null || STOP.equals(i.getAction())) { stopSelf(); return START_NOT_STICKY; }
        if (projection != null) return START_NOT_STICKY;
        Notification n = notification();
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        else startForeground(1, n);
        try { begin(i); } catch (RuntimeException e) { Log.e("coach", "시작 실패", e); stopSelf(); }
        return START_NOT_STICKY;
    }

    @SuppressWarnings("deprecation")
    private void begin(Intent i) {
        prefs = new Prefs(this);
        displays = getSystemService(DisplayManager.class);
        projection = getSystemService(MediaProjectionManager.class)
            .getMediaProjection(i.getIntExtra("code", 0), i.getParcelableExtra("data"));
        if (projection == null) { stopSelf(); return; }
        projection.registerCallback(new MediaProjection.Callback() {
            @Override public void onStop() { stopSelf(); }
            // 안드로이드 14 이상에서 '앱 하나만 공유'를 고르면 그 앱 창의 크기가 온다
            @Override public void onCapturedContentResize(int w, int h) {
                if (closed || grabber == null || w <= 0 || h <= 0) return;
                ownSize = true;
                grabber.resize(w, h);
            }
        }, main);
        coach = new Coach(prefs.key());
        Point s = screen();
        overlay = new Overlay(this, this);
        grabber = new ScreenGrabber(projection, s.x, s.y, getResources().getDisplayMetrics().densityDpi, main);
        displays.registerDisplayListener(rotation, main);
        int sec = Prefs.SECONDS[prefs.interval()];
        auto = sec > 0;
        waitMs = (sec > 0 ? sec : 10) * 1000;
        setRunning(true);
        overlay.state(auto, false);
        overlay.say(auto ? "코치 준비 완료. 게임을 켜면 공략이 여기에 나와요." : "코치 준비 완료. 버튼을 누르면 지금 화면을 분석해요.");
        next(5000);
    }

    @SuppressWarnings("deprecation")
    private Point screen() {
        Point p = new Point();
        displays.getDisplay(Display.DEFAULT_DISPLAY).getRealSize(p);
        return p;
    }

    private void next(int ms) {
        main.removeCallbacks(tick);
        if (auto && !closed) main.postDelayed(tick, ms);
    }

    @Override public void analyze() { run(true); }

    @Override public void toggleAuto() {
        auto = !auto;
        strikes = 0;
        overlay.state(auto, busy);
        overlay.say(auto ? "자동 분석을 켰어요." : "자동 분석을 껐어요. 버튼을 누르면 한 번 분석해요.");
        next(1000);
    }

    private void run(boolean asked) {
        if (closed || busy) return;
        if (!asked && !getSystemService(PowerManager.class).isInteractive()) { next(waitMs); return; }
        Bitmap frame = grabber.frame();
        if (frame == null) {
            if (asked) overlay.say("아직 화면을 받지 못했어요. 잠시 뒤 다시 눌러 주세요.");
            next(1000);
            return;
        }
        int[] digest = ScreenGrabber.digest(frame);
        if (!asked && ScreenGrabber.same(seen, digest)) { next(waitMs); return; } // 멈춘 화면에는 비용을 쓰지 않는다
        busy = true;
        overlay.state(auto, true);
        int model = prefs.model();
        String hero = prefs.hero(), before = last;
        net.execute(() -> {
            Coach.Advice a = null;
            Throwable err = null;
            try {
                a = coach.ask(Prefs.MODELS[model], hero, before, ScreenGrabber.jpeg(frame));
                prefs.addUsage(model, a.in(), a.out());
            } catch (Throwable t) { Log.w("coach", "분석 실패", t); err = t; }
            Coach.Advice got = a;
            Throwable failed = err;
            main.post(() -> done(got, failed, digest, asked));
        });
    }

    private void done(Coach.Advice a, Throwable err, int[] digest, boolean asked) {
        if (closed) return;
        busy = false;
        int delay = waitMs;
        if (err != null) {
            overlay.say(Coach.explain(err));
            if (Coach.fatal(err)) auto = false;
            delay = Math.max(waitMs, 30_000);
        } else if (a.text().contains(Coach.NOT_GAME)) {
            seen = digest;
            last = "";
            if (asked) overlay.say("소울나이트 화면이 아닌 것 같아요.");
            else if (++strikes >= 3) { auto = false; overlay.say("게임 화면이 보이지 않아 자동 분석을 껐어요. 버튼을 길게 누르면 다시 켜져요."); }
            else overlay.say("소울나이트를 켜 주세요.");
        } else {
            seen = digest;
            strikes = 0;
            last = a.text();
            overlay.say(last);
        }
        overlay.state(auto, false);
        next(delay);
    }

    private Notification notification() {
        getSystemService(NotificationManager.class).createNotificationChannel(
            new NotificationChannel("coach", "코치 실행 중", NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, CoachService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, "coach").setSmallIcon(R.drawable.icon)
            .setContentTitle("소울나이트 코치가 화면을 보고 있어요").setContentIntent(open).setOngoing(true)
            .addAction(new Notification.Action.Builder(null, "끄기", stop).build()).build();
    }

    @Override public void onDestroy() {
        closed = true;
        setRunning(false);
        main.removeCallbacksAndMessages(null);
        if (displays != null) displays.unregisterDisplayListener(rotation);
        if (overlay != null) overlay.close();
        if (grabber != null) grabber.close();
        if (projection != null) projection.stop();
        Coach c = coach;
        if (c != null) net.execute(c::close);
        net.shutdown();
        super.onDestroy();
    }
}
