package com.hihhi.skcoach;

import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.os.Handler;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;

/** 화면 공유 영상에서 가장 최근 장면 하나를 들고 있다가 필요할 때 꺼내 준다. 모든 호출은 같은 스레드에서 한다. */
final class ScreenGrabber {
    private final int longEdge;
    private final Handler handler;
    private final int dpi;
    private final VirtualDisplay display;
    private ImageReader reader;
    private Image latest;
    private int w, h;

    ScreenGrabber(MediaProjection mp, int width, int height, int dpi, int longEdge, Handler handler) {
        this.longEdge = longEdge;
        this.handler = handler;
        this.dpi = dpi;
        reader = open(width, height);
        display = mp.createVirtualDisplay("coach", w, h, dpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.getSurface(), null, handler);
    }

    private ImageReader open(int width, int height) {
        float k = Math.min(1f, (float) longEdge / Math.max(width, height));
        w = Math.max(2, Math.round(width * k));
        h = Math.max(2, Math.round(height * k));
        ImageReader r = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 3);
        r.setOnImageAvailableListener(x -> {
            if (x != reader) return;
            Image next = x.acquireLatestImage();
            if (next == null) return;
            if (latest != null) latest.close();
            latest = next;
        }, handler);
        return r;
    }

    /** 화면 회전이나 앱 창 크기 변경에 맞춘다. */
    void resize(int width, int height) {
        int ow = w, oh = h;
        ImageReader old = reader, next = open(width, height);
        if (w == ow && h == oh) { next.close(); return; }
        if (latest != null) { latest.close(); latest = null; }
        reader = next;
        display.resize(w, h, dpi);
        display.setSurface(next.getSurface());
        old.close();
    }

    Bitmap frame() {
        if (latest == null) return null;
        Image.Plane p = latest.getPlanes()[0];
        ByteBuffer buf = p.getBuffer();
        buf.rewind();
        int iw = latest.getWidth(), ih = latest.getHeight();
        Bitmap padded = Bitmap.createBitmap(p.getRowStride() / p.getPixelStride(), ih, Bitmap.Config.ARGB_8888);
        // 마지막 줄에는 여백이 없는 기기가 있어 필요한 크기로 채워 복사한다
        ByteBuffer full = ByteBuffer.allocate(padded.getByteCount());
        buf.limit(Math.min(buf.capacity(), full.capacity()));
        full.put(buf);
        full.rewind();
        padded.copyPixelsFromBuffer(full);
        return padded.getWidth() == iw ? padded : Bitmap.createBitmap(padded, 0, 0, iw, ih);
    }

    static String jpeg(Bitmap b) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, 80, out);
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
    }

    /** 작은 흑백 요약. 화면이 거의 그대로인지 비교할 때 쓴다. */
    static int[] digest(Bitmap b) {
        Bitmap s = Bitmap.createScaledBitmap(b, 32, 18, true);
        int[] px = new int[32 * 18];
        s.getPixels(px, 0, 32, 0, 0, 32, 18);
        for (int i = 0; i < px.length; i++) px[i] = ((px[i] >> 16 & 255) + (px[i] >> 8 & 255) + (px[i] & 255)) / 3;
        return px;
    }

    static boolean same(int[] a, int[] b) {
        if (a == null || b == null) return false;
        long sum = 0;
        for (int i = 0; i < a.length; i++) sum += Math.abs(a[i] - b[i]);
        return sum < a.length * 2L;
    }

    void close() {
        display.release();
        if (latest != null) latest.close();
        latest = null;
        reader.close();
    }
}
