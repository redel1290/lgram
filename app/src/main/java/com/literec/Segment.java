package com.literec;

import android.content.*;
import android.media.*;
import android.media.projection.MediaProjection;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.Surface;
import java.nio.ByteBuffer;

/** Один MP4-файл: відео і, за бажанням, звук. */
class Segment {
    private static final int RATE = 48000;
    final Surface surface;
    private final Context context;
    private final Uri uri;
    private final ParcelFileDescriptor file;
    private final MediaMuxer muxer;
    private final MediaCodec video;
    private MediaCodec aac;
    private AudioRecord game, mic;
    private Thread audioThread;
    private final HandlerThread thread = new HandlerThread("video", android.os.Process.THREAD_PRIORITY_BACKGROUND);
    private int videoTrack = -1, audioTrack = -1;
    private boolean started, wrote;
    private volatile boolean running = true, paused;
    private long pauseStart, offset, lastVideo = -1;
    private boolean needKey;

    synchronized void pause(boolean on) {
        if (on == paused) return;
        paused = on;
        long now = System.nanoTime() / 1000;
        if (on) pauseStart = now;
        else { offset += now - pauseStart; needKey = true; syncFrame(); }
    }

    private void syncFrame() {
        Bundle b = new Bundle();
        b.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0);
        video.setParameters(b);
    }

    Segment(Context context, MediaProjection projection, int w, int h, int fps, int audio) throws Exception {
        this.context = context;
        ContentValues v = new ContentValues();
        v.put(MediaStore.Video.Media.DISPLAY_NAME, "LiteRec_" + System.currentTimeMillis() + ".mp4");
        v.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
        v.put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/LiteRec");
        uri = context.getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v);
        file = context.getContentResolver().openFileDescriptor(uri, "rw");
        muxer = new MediaMuxer(file.getFileDescriptor(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);

        AudioFormat af = new AudioFormat.Builder().setSampleRate(RATE)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build();
        if ((audio & 1) != 0) game = new AudioRecord.Builder().setAudioFormat(af).setBufferSizeInBytes(RATE)
                .setAudioPlaybackCaptureConfig(new AudioPlaybackCaptureConfiguration.Builder(projection)
                        .addMatchingUsage(AudioAttributes.USAGE_GAME)
                        .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                        .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).build()).build();
        if ((audio & 2) != 0) mic = new AudioRecord.Builder().setAudioSource(MediaRecorder.AudioSource.MIC)
                .setAudioFormat(af).setBufferSizeInBytes(RATE).build();
        if (audio != 0) {
            MediaFormat a = MediaFormat.createAudioFormat("audio/mp4a-latm", RATE, 1);
            a.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            a.setInteger(MediaFormat.KEY_BIT_RATE, 64000);
            a.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 8192);
            aac = MediaCodec.createEncoderByType("audio/mp4a-latm");
            aac.configure(a, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        }

        MediaFormat f = MediaFormat.createVideoFormat("video/avc", w, h);
        f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        f.setInteger(MediaFormat.KEY_BIT_RATE, w * h * fps / 8);
        f.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
        f.setFloat(MediaFormat.KEY_MAX_FPS_TO_ENCODER, fps);
        f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2);
        f.setInteger(MediaFormat.KEY_PRIORITY, 1);
        f.setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 500000);
        thread.start();
        video = MediaCodec.createEncoderByType("video/avc");
        video.setCallback(new MediaCodec.Callback() {
            public void onInputBufferAvailable(MediaCodec c, int n) {}
            public void onOutputFormatChanged(MediaCodec c, MediaFormat format) { addTrack(true, format); }
            public void onOutputBufferAvailable(MediaCodec c, int n, MediaCodec.BufferInfo info) {
                write(videoTrack, c.getOutputBuffer(n), info);
                c.releaseOutputBuffer(n, false);
            }
            public void onError(MediaCodec c, MediaCodec.CodecException e) {}
        }, new Handler(thread.getLooper()));
        video.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        surface = video.createInputSurface();
        video.start();
        if (aac != null) {
            aac.start();
            audioThread = new Thread(this::audioLoop);
            audioThread.start();
        }
    }

    private synchronized void addTrack(boolean isVideo, MediaFormat f) {
        if (isVideo) videoTrack = muxer.addTrack(f); else audioTrack = muxer.addTrack(f);
        if (videoTrack >= 0 && (aac == null || audioTrack >= 0)) {
            muxer.start();
            started = true;
            syncFrame();
        }
    }

    private synchronized void write(int track, ByteBuffer buf, MediaCodec.BufferInfo info) {
        if (!started || info.size <= 0 || (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) return;
        if (track == videoTrack) {
            if (paused) return;
            if (needKey && (info.flags & MediaCodec.BUFFER_FLAG_KEY_FRAME) == 0) return;
            long pts = info.presentationTimeUs - offset;
            if (pts <= lastVideo) return;
            needKey = false;
            lastVideo = info.presentationTimeUs = pts;
        }
        muxer.writeSampleData(track, buf, info);
        if (track == videoTrack) wrote = true;
    }

    private void audioLoop() {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
        if (game != null) game.startRecording();
        if (mic != null) mic.startRecording();
        short[] a = new short[4096], b = new short[4096];
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        long start = System.nanoTime() / 1000, samples = 0;
        while (running) {
            int n = (game != null ? game : mic).read(a, 0, a.length);
            if (n <= 0) continue;
            if (paused) { if (game != null && mic != null) mic.read(b, 0, n, AudioRecord.READ_NON_BLOCKING); continue; }
            if (game != null && mic != null) {
                int k = mic.read(b, 0, n, AudioRecord.READ_NON_BLOCKING);
                for (int j = 0; j < k; j++) a[j] = (short) Math.max(-32768, Math.min(32767, a[j] + b[j]));
            }
            int in = aac.dequeueInputBuffer(10000);
            if (in >= 0) {
                ByteBuffer buf = aac.getInputBuffer(in);
                buf.clear();
                buf.order(java.nio.ByteOrder.nativeOrder()).asShortBuffer().put(a, 0, n);
                aac.queueInputBuffer(in, 0, n * 2, start + samples * 1000000 / RATE, 0);
            }
            samples += n;
            int out;
            while ((out = aac.dequeueOutputBuffer(info, 0)) != MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) addTrack(false, aac.getOutputFormat());
                else if (out >= 0) {
                    write(audioTrack, aac.getOutputBuffer(out), info);
                    aac.releaseOutputBuffer(out, false);
                }
            }
        }
    }

    boolean close() {
        running = false;
        try { if (audioThread != null) audioThread.join(2000); } catch (InterruptedException ignored) {}
        thread.quitSafely();
        try { thread.join(2000); } catch (InterruptedException ignored) {}
        if (game != null) game.release();
        if (mic != null) mic.release();
        try { if (aac != null) { aac.stop(); aac.release(); } } catch (Exception ignored) {}
        try { video.stop(); video.release(); surface.release(); } catch (Exception ignored) {}
        try { muxer.stop(); } catch (Exception e) { wrote = false; }
        try { muxer.release(); file.close(); } catch (Exception ignored) {}
        if (!wrote) context.getContentResolver().delete(uri, null, null);
        return wrote;
    }
}
