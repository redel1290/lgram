package com.literec;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.hardware.display.*;
import android.media.projection.*;
import android.os.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.view.*;
import android.widget.TextView;
import android.util.DisplayMetrics;
import android.widget.Toast;

public class RecService extends Service {
    static volatile long startedAt;
    private static long pausedAt, pausedTotal;
    static long elapsed() {
        return (pausedAt > 0 ? pausedAt : SystemClock.elapsedRealtime()) - startedAt - pausedTotal;
    }
    private final Handler ui = new Handler(Looper.getMainLooper());
    private TextView bubble;
    private Toast toast;
    private int count, type;
    private MediaProjection projection;
    private VirtualDisplay display;
    private Segment segment;
    private int mode, size, fps, audio;
    private boolean landscape;

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (i == null || "stop".equals(i.getAction())) { stopSelf(); return START_NOT_STICKY; }
        if ("pause".equals(i.getAction())) { togglePause(); return START_NOT_STICKY; }
        if (projection != null) return START_NOT_STICKY;
        SharedPreferences p = getSharedPreferences("s", 0);
        mode = p.getInt("mode", 0);
        size = p.getInt("size", 720);
        fps = p.getInt("fps", 30);
        audio = p.getInt("audio", 1);
        if (checkSelfPermission("android.permission.RECORD_AUDIO") != 0) audio = 0;

        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel("rec", "Запис", NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop = PendingIntent.getService(this, 0,
                new Intent(this, RecService.class).setAction("stop"), PendingIntent.FLAG_IMMUTABLE);
        type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION;
        if (audio >= 2 && Build.VERSION.SDK_INT >= 30) type |= ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
        notifyState();
        try {
            projection = getSystemService(MediaProjectionManager.class)
                    .getMediaProjection(Activity.RESULT_OK, i.getParcelableExtra("data"));
            projection.registerCallback(new MediaProjection.Callback() {
                @Override public void onStop() { stopSelf(); }
            }, new Handler(Looper.getMainLooper()));
            count = p.getInt("count", 3);
            countdown.run();
        } catch (Exception e) { fail(e); }
        return START_NOT_STICKY;
    }

    private final Runnable countdown = new Runnable() {
        public void run() {
            if (toast != null) toast.cancel();
            if (count > 0) {
                toast = Toast.makeText(RecService.this, String.valueOf(count--), Toast.LENGTH_SHORT);
                toast.show();
                ui.postDelayed(this, 1000);
                return;
            }
            try {
                record();
                pausedAt = pausedTotal = 0;
                startedAt = SystemClock.elapsedRealtime();
                if (getSharedPreferences("s", 0).getInt("float", 0) == 1
                        && Settings.canDrawOverlays(RecService.this)) addBubble();
            } catch (Exception e) { fail(e); }
        }
    };

    private PendingIntent action(String name) {
        return PendingIntent.getService(this, name.hashCode(),
                new Intent(this, RecService.class).setAction(name), PendingIntent.FLAG_IMMUTABLE);
    }

    private void notifyState() {
        Notification n = new Notification.Builder(this, "rec")
                .setSmallIcon(android.R.drawable.presence_video_online)
                .setContentTitle(pausedAt > 0 ? "Пауза" : "Йде запис")
                .addAction(new Notification.Action.Builder(null, pausedAt > 0 ? "Далі" : "Пауза", action("pause")).build())
                .addAction(new Notification.Action.Builder(null, "Стоп", action("stop")).build())
                .build();
        startForeground(1, n, type);
    }

    private void togglePause() {
        if (segment == null) return;
        long now = SystemClock.elapsedRealtime();
        if (pausedAt == 0) {
            pausedAt = now;
            segment.pause(true);
            display.setSurface(null);
        } else {
            pausedTotal += now - pausedAt;
            pausedAt = 0;
            display.setSurface(segment.surface);
            segment.pause(false);
        }
        if (bubble != null) bubble.setText(pausedAt > 0 ? "▶" : "❚❚");
        notifyState();
    }

    private void addBubble() {
        WindowManager wm = getSystemService(WindowManager.class);
        SharedPreferences p = getSharedPreferences("s", 0);
        int px = (int) (46 * getResources().getDisplayMetrics().density);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(px, px,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        lp.x = p.getInt("bx", 20);
        lp.y = p.getInt("by", 200);
        bubble = new TextView(this);
        bubble.setText("❚❚");
        bubble.setTextColor(Color.WHITE);
        bubble.setGravity(Gravity.CENTER);
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(0xFFFF3B4E);
        bubble.setBackground(d);
        bubble.setAlpha(0.3f);
        bubble.setOnTouchListener(new View.OnTouchListener() {
            float x, y;
            int startX, startY;
            boolean moved;
            public boolean onTouch(View v, MotionEvent e) {
                float dx = e.getRawX() - x, dy = e.getRawY() - y;
                if (e.getAction() == MotionEvent.ACTION_DOWN) {
                    x = e.getRawX(); y = e.getRawY();
                    startX = lp.x; startY = lp.y;
                    moved = false;
                } else if (e.getAction() == MotionEvent.ACTION_MOVE) {
                    if (Math.hypot(dx, dy) > 16) moved = true;
                    if (moved) {
                        lp.x = startX + (int) dx;
                        lp.y = startY + (int) dy;
                        wm.updateViewLayout(v, lp);
                    }
                } else if (e.getAction() == MotionEvent.ACTION_UP) {
                    if (moved) p.edit().putInt("bx", lp.x).putInt("by", lp.y).apply();
                    else if (e.getEventTime() - e.getDownTime() > 600) stopSelf();
                    else togglePause();
                }
                return true;
            }
        });
        wm.addView(bubble, lp);
    }

    private void fail(Exception e) {
        Toast.makeText(this, "Помилка: " + e.getMessage(), Toast.LENGTH_LONG).show();
        stopSelf();
    }

    private DisplayMetrics metrics() {
        DisplayMetrics m = new DisplayMetrics();
        getSystemService(DisplayManager.class).getDisplay(0).getRealMetrics(m);
        return m;
    }

    private void record() throws Exception {
        DisplayMetrics m = metrics();
        landscape = mode == 2 || (mode == 0 && m.widthPixels > m.heightPixels);
        int shortSide = size / 16 * 16;
        int longSide = size * Math.max(m.widthPixels, m.heightPixels) / Math.min(m.widthPixels, m.heightPixels) / 16 * 16;
        int w = landscape ? longSide : shortSide, h = landscape ? shortSide : longSide;
        segment = new Segment(this, projection, w, h, fps, audio);
        if (display == null) {
            display = projection.createVirtualDisplay("LiteRec", w, h, m.densityDpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, segment.surface, null, null);
        } else {
            display.resize(w, h, m.densityDpi);
            display.setSurface(segment.surface);
        }
    }

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        DisplayMetrics m = metrics();
        if (mode != 0 || display == null || segment == null || (m.widthPixels > m.heightPixels) == landscape) return;
        try {
            display.setSurface(null);
            segment.close();
            segment = null;
            record();
            if (pausedAt > 0) { segment.pause(true); display.setSurface(null); }
        } catch (Exception e) { fail(e); }
    }

    @Override public void onDestroy() {
        ui.removeCallbacks(countdown);
        if (bubble != null) getSystemService(WindowManager.class).removeView(bubble);
        startedAt = 0;
        if (display != null) display.release();
        if (segment != null && segment.close())
            Toast.makeText(this, "Збережено в Movies/LiteRec", Toast.LENGTH_LONG).show();
        if (projection != null) projection.stop();
    }
}
