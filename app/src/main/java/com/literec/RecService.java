package com.literec;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.hardware.display.*;
import android.media.projection.*;
import android.os.*;
import android.util.DisplayMetrics;
import android.widget.Toast;

public class RecService extends Service {
    static volatile long startedAt;
    private MediaProjection projection;
    private VirtualDisplay display;
    private Segment segment;
    private int mode, size, fps, audio;
    private boolean landscape;

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (i == null || "stop".equals(i.getAction())) { stopSelf(); return START_NOT_STICKY; }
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
        int type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION;
        if (audio >= 2 && Build.VERSION.SDK_INT >= 30) type |= ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
        startForeground(1, new Notification.Builder(this, "rec")
                .setSmallIcon(android.R.drawable.presence_video_online)
                .setContentTitle("Йде запис. Натисни, щоб зупинити")
                .setContentIntent(stop).build(), type);
        try {
            projection = getSystemService(MediaProjectionManager.class)
                    .getMediaProjection(Activity.RESULT_OK, i.getParcelableExtra("data"));
            projection.registerCallback(new MediaProjection.Callback() {
                @Override public void onStop() { stopSelf(); }
            }, new Handler(Looper.getMainLooper()));
            record();
            startedAt = SystemClock.elapsedRealtime();
        } catch (Exception e) { fail(e); }
        return START_NOT_STICKY;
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
        } catch (Exception e) { fail(e); }
    }

    @Override public void onDestroy() {
        startedAt = 0;
        if (display != null) display.release();
        if (segment != null && segment.close())
            Toast.makeText(this, "Збережено в Movies/LiteRec", Toast.LENGTH_LONG).show();
        if (projection != null) projection.stop();
    }
}
