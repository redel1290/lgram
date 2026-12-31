package com.literec;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.hardware.display.*;
import android.media.*;
import android.media.projection.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.util.DisplayMetrics;
import android.view.Surface;
import android.widget.Toast;
import java.nio.ByteBuffer;

public class RecService extends Service {
    private MediaProjection projection;
    private VirtualDisplay display;
    private MediaCodec codec;
    private MediaMuxer muxer;
    private ParcelFileDescriptor file;
    private Uri uri;
    private HandlerThread thread;
    private int track = -1;
    private boolean wrote;

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (i == null || "stop".equals(i.getAction())) { stopSelf(); return START_NOT_STICKY; }
        if (projection != null) return START_NOT_STICKY;
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("rec", "Запис", NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop = PendingIntent.getService(this, 0,
                new Intent(this, RecService.class).setAction("stop"), PendingIntent.FLAG_IMMUTABLE);
        startForeground(1, new Notification.Builder(this, "rec")
                .setSmallIcon(android.R.drawable.presence_video_online)
                .setContentTitle("Йде запис. Натисни, щоб зупинити")
                .setContentIntent(stop).build(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        try {
            start(i.getParcelableExtra("data"), i.getIntExtra("size", 480), i.getIntExtra("fps", 20));
        } catch (Exception e) {
            Toast.makeText(this, "Помилка: " + e.getMessage(), Toast.LENGTH_LONG).show();
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    private void start(Intent data, int size, int fps) throws Exception {
        DisplayMetrics m = new DisplayMetrics();
        getSystemService(DisplayManager.class).getDisplay(0).getRealMetrics(m);
        // Горизонтальне відео під гру
        int h = size / 16 * 16;
        int w = size * Math.max(m.widthPixels, m.heightPixels) / Math.min(m.widthPixels, m.heightPixels) / 16 * 16;

        ContentValues v = new ContentValues();
        v.put(MediaStore.Video.Media.DISPLAY_NAME, "LiteRec_" + System.currentTimeMillis() + ".mp4");
        v.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
        v.put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/LiteRec");
        uri = getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v);
        file = getContentResolver().openFileDescriptor(uri, "rw");
        muxer = new MediaMuxer(file.getFileDescriptor(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);

        MediaFormat f = MediaFormat.createVideoFormat("video/avc", w, h);
        f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        f.setInteger(MediaFormat.KEY_BIT_RATE, w * h * fps / 8);
        f.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
        f.setFloat(MediaFormat.KEY_MAX_FPS_TO_ENCODER, fps);
        f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2);
        f.setInteger(MediaFormat.KEY_PRIORITY, 1); // не в пріоритеті перед грою

	thread = new HandlerThread("enc", android.os.Process.THREAD_PRIORITY_BACKGROUND);
        thread.start();
        codec = MediaCodec.createEncoderByType("video/avc");
        codec.setCallback(new MediaCodec.Callback() {
            public void onInputBufferAvailable(MediaCodec c, int n) {}
            public void onOutputFormatChanged(MediaCodec c, MediaFormat format) {
                track = muxer.addTrack(format);
                muxer.start();
            }
            public void onOutputBufferAvailable(MediaCodec c, int n, MediaCodec.BufferInfo info) {
                ByteBuffer buf = c.getOutputBuffer(n);
                if (track >= 0 && info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                    muxer.writeSampleData(track, buf, info);
                    wrote = true;
                }
                c.releaseOutputBuffer(n, false);
            }
            public void onError(MediaCodec c, MediaCodec.CodecException e) { stopSelf(); }
        }, new Handler(thread.getLooper()));
        codec.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        Surface surface = codec.createInputSurface();
        codec.start();

        projection = getSystemService(MediaProjectionManager.class).getMediaProjection(Activity.RESULT_OK, data);
        projection.registerCallback(new MediaProjection.Callback() {
            @Override public void onStop() { stopSelf(); }
        }, new Handler(Looper.getMainLooper()));
        display = projection.createVirtualDisplay("LiteRec", w, h, m.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, surface, null, null);
    }

    @Override public void onDestroy() {
        if (display != null) display.release();
        if (thread != null) {
            thread.quitSafely();
            try { thread.join(2000); } catch (InterruptedException ignored) {}
        }
        try { codec.stop(); codec.release(); } catch (Exception ignored) {}
        try { muxer.stop(); } catch (Exception e) { wrote = false; }
        try { muxer.release(); file.close(); } catch (Exception ignored) {}
        if (uri != null && !wrote) getContentResolver().delete(uri, null, null);
        else if (uri != null) Toast.makeText(this, "Збережено в Movies/LiteRec", Toast.LENGTH_LONG).show();
        if (projection != null) projection.stop();
    }
}
