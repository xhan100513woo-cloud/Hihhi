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
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import android.view.Display;
import android.widget.Toast;

import java.util.List;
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
    private Coach coach;   // AI 방식일 때만
    private Reader reader; // 무료 방식일 때만
    private Guide guide;
    private int noFrame;   // 화면을 받지 못한 횟수
    private DisplayManager displays;
    private boolean pressed; // 분석하는 동안 버튼을 눌렀는지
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
        try { begin(i); } catch (RuntimeException e) { Log.e("coach", "시작 실패", e); quit("코치를 시작하지 못했어요: " + e.getClass().getSimpleName()); }
        return START_NOT_STICKY;
    }

    @SuppressWarnings("deprecation")
    private void begin(Intent i) {
        prefs = new Prefs(this);
        displays = getSystemService(DisplayManager.class);
        projection = getSystemService(MediaProjectionManager.class)
            .getMediaProjection(i.getIntExtra("code", 0), i.getParcelableExtra("data"));
        if (projection == null) { quit("화면 공유를 시작하지 못했어요. 다시 켜 주세요."); return; }
        projection.registerCallback(new MediaProjection.Callback() {
            @Override public void onStop() { if (!closed) quit("화면 공유가 끊겨 코치가 꺼졌어요. 앱에서 다시 켜 주세요."); }
            // 안드로이드 14부터 찍히는 크기를 알려 준다. 화면 전체를 공유할 때도 오므로 크기로 구분한다
            @Override public void onCapturedContentResize(int w, int h) {
                if (closed || grabber == null || w <= 0 || h <= 0) return;
                Point s = screen();
                ownSize = Math.max(w, h) != Math.max(s.x, s.y) || Math.min(w, h) != Math.min(s.x, s.y);
                grabber.resize(w, h);
            }
        }, main);
        boolean free = prefs.mode() == Prefs.FREE;
        if (free) { reader = new Reader(); guide = new Guide(prefs.weapon(), prefs.memo()); }
        else coach = new Coach(prefs.key());
        Point s = screen();
        overlay = new Overlay(this, this);
        grabber = new ScreenGrabber(projection, s.x, s.y, getResources().getDisplayMetrics().densityDpi, free ? 1920 : 1280, main);
        displays.registerDisplayListener(rotation, main);
        int sec = Prefs.SECONDS[prefs.interval()];
        auto = sec > 0;
        waitMs = (sec > 0 ? sec : 10) * 1000;
        if (free) { auto = true; waitMs = 1500; }
        setRunning(true);
        overlay.state(auto, false);
        overlay.say(auto ? "코치 준비 완료. 게임을 켜면 공략이 여기에 나와요." : "코치 준비 완료. 버튼을 누르면 지금 화면을 분석해요.");
        next(5000);
    }

    /** 조용히 사라지면 고장처럼 보이므로 이유를 알리고 끝낸다. */
    private void quit(String why) {
        Toast.makeText(getApplicationContext(), why, Toast.LENGTH_LONG).show();
        stopSelf();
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
        if (closed) return;
        if (busy) { // 읽는 중에 누른 것도 잊지 않고, 끝나면 답한다
            if (asked) { pressed = true; overlay.say("읽는 중이에요…"); last = ""; }
            return;
        }
        if (!asked && !getSystemService(PowerManager.class).isInteractive()) { next(waitMs); return; }
        if (onChange != null) { // 우리 설정 화면에 적힌 보스 이름을 게임으로 착각하지 않게 한다
            if (asked) overlay.say("소울나이트를 켠 뒤에 눌러 주세요.");
            next(1000);
            return;
        }
        Bitmap frame = grabber.frame();
        if (frame == null) {
            if (asked || ++noFrame >= 5) show("화면을 받지 못하고 있어요.\n코치를 껐다 켜고 '전체 화면' 공유를 골라 보세요.");
            next(1000);
            return;
        }
        noFrame = 0;
        if (reader != null) { readFree(frame, asked); return; }
        int[] digest = ScreenGrabber.digest(frame);
        if (!asked && ScreenGrabber.same(seen, digest)) { next(waitMs); return; } // 멈춘 화면에는 비용을 쓰지 않는다
        busy = true;
        overlay.state(auto, true);
        int model = Math.max(0, prefs.mode() - 1);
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

    private void readFree(Bitmap frame, boolean tapped) {
        busy = true;
        // 우리 창의 글자를 다시 읽지 않게 한다. 앱 창 하나만 찍힐 때는 우리 창이 없다
        List<Rect> skip = ownSize ? List.of() : overlay.bounds(frame.getWidth(), frame.getHeight());
        reader.read(frame, skip, (lines, err) -> {
            if (closed) return;
            busy = false;
            boolean asked = tapped || pressed;
            pressed = false;
            if (err != null) {
                Log.w("coach", "글자 읽기 실패", err);
                show("글자 읽기 오류: " + err.getMessage());
            } else {
                if (BuildConfig.DEBUG) Log.i("coach", "읽은 글자: " + lines);
                // 일반 팁은 15초마다 바꾼다
                if (Guide.ownScreen(lines)) { show("소울나이트를 켜면 공략이 여기에 나와요."); next(waitMs); return; }
                int turn = (int) (SystemClock.elapsedRealtime() / 15_000);
                String s = guide.advise(lines, turn);
                // 버튼을 누르면 무엇을 읽었는지 보여 준다. 공략이 틀릴 때 원인을 찾는 단서가 된다
                if (asked) {
                    Bosses.Boss b = guide.fighting(turn);
                    overlay.say(b != null ? b.full() : report(lines, s));
                    last = "";
                    next(b != null ? 20_000 : 6000); // 상세 공략은 길어서 읽을 시간을 준다
                    return;
                }
                show(s != null ? s : lines.isEmpty() ? EMPTY : "아는 글자를 찾는 중…\n" + Guide.tip(turn));
            }
            next(waitMs);
        });
    }

    /** 같은 말이면 다시 그리지 않는다. */
    private void show(String s) {
        if (!s.equals(last)) overlay.say(s);
        last = s;
    }

    private static final String EMPTY = "화면에서 글자를 못 읽었어요.\n게임 중에도 계속 이러면 코치를 껐다 켜고 '전체 화면' 공유를 골라 보세요.";

    private static String report(List<Guide.Line> lines, String advice) {
        if (lines.isEmpty()) return EMPTY;
        StringBuilder sb = new StringBuilder();
        for (Guide.Line l : lines) sb.append(sb.length() == 0 ? "" : " | ").append(l.text());
        String read = sb.length() > 90 ? sb.substring(0, 90) + "…" : sb.toString();
        return (advice != null ? advice : "아는 글자가 없어요.") + "\n[읽은 글자] " + read;
    }

    private void done(Coach.Advice a, Throwable err, int[] digest, boolean tapped) {
        if (closed) return;
        busy = false;
        boolean asked = tapped || pressed;
        pressed = false;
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
        if (reader != null) reader.close();
        Coach c = coach;
        if (c != null) net.execute(c::close);
        net.shutdown();
        super.onDestroy();
    }
}
