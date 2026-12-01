package com.astg.next;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.IBinder;
import android.provider.MediaStore;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/** Downloads a video-only and an audio stream, merges them into one mp4, saves it. */
public class MergeDownloadService extends Service {
    public static final String EXTRA_VIDEO_URL = "video";
    public static final String EXTRA_AUDIO_URL = "audio";
    public static final String EXTRA_NAME = "name";

    private static final String CHANNEL_ID = "astg_downloads";
    private static final int PROGRESS_ID = 2001;
    private static final long CHUNK = 10L * 1024 * 1024;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private NotificationManager manager;
    private long lastNotify;

    @Override
    public void onCreate() {
        super.onCreate();
        manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(new NotificationChannel(CHANNEL_ID,
                    getString(R.string.downloads_channel), NotificationManager.IMPORTANCE_LOW));
        }
    }

    @Override
    public int onStartCommand(final Intent intent, final int flags, final int startId) {
        if (intent == null) {
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        final String videoUrl = intent.getStringExtra(EXTRA_VIDEO_URL);
        final String audioUrl = intent.getStringExtra(EXTRA_AUDIO_URL);
        final String name = intent.getStringExtra(EXTRA_NAME);
        ServiceCompat.startForeground(this, PROGRESS_ID, progress(name, 0, true),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        worker.execute(() -> run(startId, videoUrl, audioUrl, name));
        return START_NOT_STICKY;
    }

    private void run(final int startId, final String videoUrl, final String audioUrl,
                     final String name) {
        final File video = new File(getCacheDir(), "astg_v_" + startId + ".mp4");
        final File audio = new File(getCacheDir(), "astg_a_" + startId + ".m4a");
        final File merged = new File(getCacheDir(), "astg_out_" + startId + ".mp4");
        try {
            final long total = Math.max(0, clen(videoUrl)) + Math.max(0, clen(audioUrl));
            final AtomicLong done = new AtomicLong();
            download(videoUrl, video, done, total, name);
            download(audioUrl, audio, done, total, name);

            notifyProgress(name, 95, false, getString(R.string.merging));
            mux(video, audio, merged);
            save(merged, name + ".mp4");

            manager.notify(3000 + startId, new NotificationCompat.Builder(this, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_download)
                    .setContentTitle(name)
                    .setContentText(getString(R.string.saved_to_downloads))
                    .setAutoCancel(true)
                    .build());
        } catch (final Exception e) {
            manager.notify(3000 + startId, new NotificationCompat.Builder(this, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_download)
                    .setContentTitle(name)
                    .setContentText(getString(R.string.download_failed,
                            String.valueOf(e.getMessage())))
                    .setAutoCancel(true)
                    .build());
        } finally {
            video.delete();
            audio.delete();
            merged.delete();
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
            stopSelf(startId);
        }
    }

    // ---------- download ----------

    private static long clen(final String url) {
        try {
            final String value = Uri.parse(url).getQueryParameter("clen");
            return value == null ? -1 : Long.parseLong(value);
        } catch (final NumberFormatException e) {
            return -1;
        }
    }

    private void download(final String url, final File out, final AtomicLong done,
                          final long grandTotal, final String name) throws IOException {
        final OkHttpClient client = AstgDownloader.getInstance().httpClient();
        final long total = clen(url);
        long pos = 0;
        try (OutputStream os = new FileOutputStream(out)) {
            while (true) {
                long end = pos + CHUNK - 1;
                if (total > 0) {
                    end = Math.min(end, total - 1);
                }
                final long wanted = end - pos + 1;
                final Request request = new Request.Builder()
                        .url(url + "&range=" + pos + "-" + end)
                        .header("User-Agent", AstgDownloader.USER_AGENT)
                        .build();
                long got = 0;
                try (Response response = client.newCall(request).execute()) {
                    if (!response.isSuccessful() || response.body() == null) {
                        throw new IOException("HTTP " + response.code());
                    }
                    try (InputStream is = response.body().byteStream()) {
                        final byte[] buffer = new byte[64 * 1024];
                        int n;
                        while ((n = is.read(buffer)) != -1) {
                            os.write(buffer, 0, n);
                            got += n;
                            final long all = done.addAndGet(n);
                            if (grandTotal > 0) {
                                notifyProgress(name, (int) Math.min(90, all * 90 / grandTotal),
                                        false, getString(R.string.downloading));
                            }
                        }
                    }
                }
                pos += got;
                if (got == 0 || got < wanted || got > CHUNK) {
                    break; // finished, or the server ignored the range
                }
                if (total > 0 && pos >= total) {
                    break;
                }
            }
        }
    }

    private void notifyProgress(final String name, final int percent,
                                final boolean indeterminate, final String text) {
        final long now = System.currentTimeMillis();
        if (now - lastNotify < 500 && percent < 95) {
            return;
        }
        lastNotify = now;
        manager.notify(PROGRESS_ID, progress(name, percent, indeterminate, text));
    }

    private Notification progress(final String name, final int percent,
                                  final boolean indeterminate) {
        return progress(name, percent, indeterminate, getString(R.string.downloading));
    }

    private Notification progress(final String name, final int percent,
                                  final boolean indeterminate, final String text) {
        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_download)
                .setContentTitle(name)
                .setContentText(text)
                .setProgress(100, percent, indeterminate)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .build();
    }

    // ---------- merge ----------

    private static int selectTrack(final MediaExtractor extractor, final String mimePrefix)
            throws IOException {
        for (int i = 0; i < extractor.getTrackCount(); i++) {
            final String mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
            if (mime != null && mime.startsWith(mimePrefix)) {
                return i;
            }
        }
        throw new IOException("No " + mimePrefix + " track found");
    }

    private static void mux(final File video, final File audio, final File out)
            throws IOException {
        final MediaExtractor videoEx = new MediaExtractor();
        final MediaExtractor audioEx = new MediaExtractor();
        MediaMuxer muxer = null;
        try {
            videoEx.setDataSource(video.getAbsolutePath());
            audioEx.setDataSource(audio.getAbsolutePath());
            final int videoTrack = selectTrack(videoEx, "video/");
            final int audioTrack = selectTrack(audioEx, "audio/");
            final MediaFormat videoFormat = videoEx.getTrackFormat(videoTrack);
            if (!"video/avc".equals(videoFormat.getString(MediaFormat.KEY_MIME))) {
                throw new IOException("This video format can not be merged on this phone");
            }

            muxer = new MediaMuxer(out.getAbsolutePath(),
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            final int outVideo = muxer.addTrack(videoFormat);
            final int outAudio = muxer.addTrack(audioEx.getTrackFormat(audioTrack));
            muxer.start();

            copySamples(videoEx, videoTrack, muxer, outVideo);
            copySamples(audioEx, audioTrack, muxer, outAudio);
            muxer.stop();
        } finally {
            if (muxer != null) {
                try {
                    muxer.release();
                } catch (final RuntimeException e) {
                    // ignore
                }
            }
            videoEx.release();
            audioEx.release();
        }
    }

    private static void copySamples(final MediaExtractor extractor, final int track,
                                    final MediaMuxer muxer, final int outTrack) {
        extractor.selectTrack(track);
        final ByteBuffer buffer = ByteBuffer.allocate(4 * 1024 * 1024);
        final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        while (true) {
            final int size = extractor.readSampleData(buffer, 0);
            if (size < 0) {
                break;
            }
            info.offset = 0;
            info.size = size;
            info.presentationTimeUs = extractor.getSampleTime();
            info.flags = (extractor.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0
                    ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
            muxer.writeSampleData(outTrack, buffer, info);
            extractor.advance();
        }
        extractor.unselectTrack(track);
    }

    // ---------- save ----------

    private void save(final File file, final String displayName) throws IOException {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            final ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, displayName);
            values.put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4");
            values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/ASTG");
            final Uri uri = getContentResolver()
                    .insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri == null) {
                throw new IOException("Could not create the file in Downloads");
            }
            try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                copy(file, os);
            }
        } else {
            final File dir = new File(Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS), "ASTG");
            if (!dir.exists() && !dir.mkdirs()) {
                throw new IOException("Could not create the ASTG folder");
            }
            try (OutputStream os = new FileOutputStream(new File(dir, displayName))) {
                copy(file, os);
            }
        }
    }

    private static void copy(final File file, final OutputStream os) throws IOException {
        if (os == null) {
            throw new IOException("Could not open the output file");
        }
        try (InputStream is = new FileInputStream(file)) {
            final byte[] buffer = new byte[64 * 1024];
            int n;
            while ((n = is.read(buffer)) != -1) {
                os.write(buffer, 0, n);
            }
        }
    }

    @Nullable
    @Override
    public IBinder onBind(final Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        worker.shutdownNow();
    }
}
