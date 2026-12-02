package com.astg.next;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import androidx.core.app.NotificationCompat;

import org.json.JSONArray;
import org.json.JSONException;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * The ASTG download manager: parallel parts, pause/resume, retries, queue, merging.
 */
public final class Downloads {
    /** Called on the main thread when anything changes. */
    public interface Listener {
        void onChanged();
    }

    public static final String CHANNEL_ID = "astg_downloads";

    private static final int CHUNK = 10 * 1024 * 1024;
    private static final int SEGMENTS = 4;
    private static final int MAX_RETRIES = 4;
    private static final long PARALLEL_MIN = 8L * 1024 * 1024;

    private static Downloads instance;

    public static synchronized Downloads get(final Context context) {
        if (instance == null) {
            instance = new Downloads(context.getApplicationContext());
        }
        return instance;
    }

    /** Running state of one job. */
    private static final class Job {
        volatile boolean paused;
        volatile boolean canceled;
        final AtomicLong counter = new AtomicLong();
        long lastTime;
        long lastBytes;
    }

    private final Context app;
    private final Object lock = new Object();
    private final List<DownloadItem> items = new ArrayList<>();
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService scheduler = Executors.newFixedThreadPool(2);
    private final Map<Long, Job> running = new ConcurrentHashMap<>();
    private final File store;
    private final NotificationManager notifications;
    private long nextId = 1;
    private long lastChange;

    private Downloads(final Context context) {
        app = context;
        store = new File(context.getFilesDir(), "downloads.json");
        notifications = (NotificationManager) context.getSystemService(
                Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notifications.createNotificationChannel(new NotificationChannel(CHANNEL_ID,
                    context.getString(R.string.downloads_channel),
                    NotificationManager.IMPORTANCE_LOW));
        }
        load();
    }

    // ---------- public api ----------

    public void addListener(final Listener listener) {
        listeners.add(listener);
    }

    public void removeListener(final Listener listener) {
        listeners.remove(listener);
    }

    /** A copy of all items, newest first. */
    public List<DownloadItem> snapshot() {
        final List<DownloadItem> out = new ArrayList<>();
        synchronized (lock) {
            for (final DownloadItem item : items) {
                out.add(item.copy());
            }
        }
        return out;
    }

    /** {count, done, total, speed} of the downloads that are active right now. */
    public long[] activeSummary() {
        long count = 0;
        long done = 0;
        long total = 0;
        long speed = 0;
        synchronized (lock) {
            for (final DownloadItem item : items) {
                if (item.state == DownloadItem.QUEUED || item.state == DownloadItem.DOWNLOADING
                        || item.state == DownloadItem.MERGING) {
                    count++;
                    if (item.total > 0) {
                        done += item.done;
                        total += item.total;
                    }
                    speed += item.speed;
                }
            }
        }
        return new long[]{count, done, total, speed};
    }

    public DownloadItem enqueue(final String title, final String fileName, final String mime,
                                final String url1, final String url2, final boolean merge,
                                final String thumb) {
        final DownloadItem item = new DownloadItem();
        synchronized (lock) {
            item.id = nextId++;
            item.title = title;
            item.fileName = fileName;
            item.mime = mime;
            item.url1 = url1;
            item.url2 = url2;
            item.merge = merge;
            item.thumb = thumb;
            item.state = DownloadItem.QUEUED;
            items.add(0, item);
            saveLocked();
        }
        startJob(item);
        DownloadService.start(app);
        changed();
        return item;
    }

    public void pause(final long id) {
        final Job job = running.get(id);
        final DownloadItem item = find(id);
        if (job != null) {
            job.paused = true;
        }
        if (item != null && (item.state == DownloadItem.QUEUED
                || item.state == DownloadItem.DOWNLOADING)) {
            setState(item, DownloadItem.PAUSED, null);
        }
    }

    public void resume(final long id) {
        final DownloadItem item = find(id);
        if (item == null || item.state == DownloadItem.DONE) {
            return;
        }
        final Job job = running.get(id);
        if (job != null) {
            job.paused = false; // the job is still unwinding: let it carry on
            setState(item, DownloadItem.DOWNLOADING, null);
            return;
        }
        item.error = null;
        setState(item, DownloadItem.QUEUED, null);
        startJob(item);
        DownloadService.start(app);
    }

    /** Stops the download, deletes its temporary files and removes it from the list. */
    public void remove(final long id) {
        final Job job = running.get(id);
        if (job != null) {
            job.canceled = true;
        }
        synchronized (lock) {
            for (int i = 0; i < items.size(); i++) {
                if (items.get(i).id == id) {
                    items.remove(i);
                    break;
                }
            }
            saveLocked();
        }
        deleteTemp(id);
        changed();
    }

    // ---------- storage ----------

    private DownloadItem find(final long id) {
        synchronized (lock) {
            for (final DownloadItem item : items) {
                if (item.id == id) {
                    return item;
                }
            }
        }
        return null;
    }

    private void load() {
        if (!store.exists()) {
            return;
        }
        try (InputStream is = new FileInputStream(store)) {
            final byte[] data = new byte[(int) store.length()];
            int read = 0;
            while (read < data.length) {
                final int n = is.read(data, read, data.length - read);
                if (n < 0) {
                    break;
                }
                read += n;
            }
            final JSONArray array = new JSONArray(new String(data, 0, read, "UTF-8"));
            for (int i = 0; i < array.length(); i++) {
                final DownloadItem item = DownloadItem.fromJson(array.getJSONObject(i));
                if (item.state == DownloadItem.QUEUED || item.state == DownloadItem.DOWNLOADING
                        || item.state == DownloadItem.MERGING) {
                    item.state = DownloadItem.PAUSED; // the app was closed: wait for the user
                }
                items.add(item);
                nextId = Math.max(nextId, item.id + 1);
            }
        } catch (final IOException | JSONException e) {
            // broken file: start with an empty list
        }
    }

    private void saveLocked() {
        final JSONArray array = new JSONArray();
        try {
            for (final DownloadItem item : items) {
                array.put(item.toJson());
            }
            try (OutputStream os = new FileOutputStream(store)) {
                os.write(array.toString().getBytes("UTF-8"));
            }
        } catch (final IOException | JSONException e) {
            // not fatal
        }
    }

    private void setState(final DownloadItem item, final int state, final String error) {
        synchronized (lock) {
            item.state = state;
            if (error != null) {
                item.error = error;
            }
            if (state != DownloadItem.DOWNLOADING) {
                item.speed = 0;
            }
            saveLocked();
        }
        changed();
    }

    private void changed() {
        main.post(() -> {
            for (final Listener l : listeners) {
                l.onChanged();
            }
        });
    }

    private void changedThrottled() {
        final long now = System.currentTimeMillis();
        if (now - lastChange > 400) {
            lastChange = now;
            changed();
        }
    }

    private File dir() {
        final File d = new File(app.getCacheDir(), "dl");
        if (!d.exists()) {
            d.mkdirs();
        }
        return d;
    }

    private void deleteTemp(final long id) {
        final File[] files = dir().listFiles();
        if (files == null) {
            return;
        }
        final String prefix = "dl_" + id + "_";
        for (final File f : files) {
            if (f.getName().startsWith(prefix)) {
                f.delete();
            }
        }
    }

    // ---------- running a job ----------

    private void startJob(final DownloadItem item) {
        final Job job = new Job();
        running.put(item.id, job);
        scheduler.execute(() -> runJob(item, job));
    }

    private void runJob(final DownloadItem item, final Job job) {
        boolean finished = false;
        try {
            if (job.canceled) {
                return;
            }
            if (job.paused) {
                setState(item, DownloadItem.PAUSED, null);
                return;
            }
            setState(item, DownloadItem.DOWNLOADING, null);

            final File videoFile = new File(dir(), "dl_" + item.id + "_v");
            final File audioFile = new File(dir(), "dl_" + item.id + "_a");
            final File mergedFile = new File(dir(), "dl_" + item.id + "_m");

            final long videoLen = contentLength(item.url1);
            final long audioLen = item.merge ? contentLength(item.url2) : 0;
            final boolean known = videoLen > 0 && (!item.merge || audioLen > 0);
            item.total = known ? videoLen + audioLen : -1;

            long already = existing(videoFile, videoLen);
            if (item.merge) {
                already += existing(audioFile, audioLen);
            }
            job.counter.set(already);
            item.done = already;
            job.lastTime = System.currentTimeMillis();
            job.lastBytes = already;

            final boolean videoOk = ensureFile(item, job, item.url1, videoFile, videoLen);
            final boolean audioOk = !item.merge
                    || ensureFile(item, job, item.url2, audioFile, audioLen);
            if (job.canceled) {
                return;
            }
            if (job.paused) {
                setState(item, DownloadItem.PAUSED, null);
                return;
            }
            if (!videoOk || !audioOk) {
                throw new IOException("Download incomplete, try again");
            }

            File result = videoFile;
            if (item.merge) {
                setState(item, DownloadItem.MERGING, null);
                FileSaver.mux(videoFile, audioFile, mergedFile);
                result = mergedFile;
            }
            item.savedUri = FileSaver.save(app, result, item.fileName, item.mime);
            if (item.total > 0) {
                item.done = item.total;
            }
            setState(item, DownloadItem.DONE, null);
            finished = true;
            notifyResult(item, true);
        } catch (final Exception e) {
            if (!job.canceled) {
                setState(item, DownloadItem.FAILED, String.valueOf(e.getMessage()));
                notifyResult(item, false);
            }
        } finally {
            running.remove(item.id, job);
            if (finished || job.canceled) {
                deleteTemp(item.id);
            }
        }
    }

    private void notifyResult(final DownloadItem item, final boolean ok) {
        notifications.notify((int) (3000 + item.id), new NotificationCompat.Builder(app, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_download)
                .setContentTitle(item.title)
                .setContentText(ok ? app.getString(R.string.saved_to_downloads)
                        : app.getString(R.string.download_failed, String.valueOf(item.error)))
                .setAutoCancel(true)
                .build());
    }

    // ---------- fetching a file in parts ----------

    private static long contentLength(final String url) {
        try {
            final String value = Uri.parse(url).getQueryParameter("clen");
            return value == null ? -1 : Long.parseLong(value);
        } catch (final NumberFormatException e) {
            return -1;
        }
    }

    private static int segmentCount(final long total) {
        return total >= PARALLEL_MIN ? SEGMENTS : 1;
    }

    private static File part(final File file, final int index) {
        return new File(file.getPath() + ".p" + index);
    }

    /** Bytes already on disk for this file (finished file or the parts). */
    private static long existing(final File file, final long total) {
        if (total <= 0) {
            return 0;
        }
        if (file.exists() && file.length() == total) {
            return total;
        }
        final int n = segmentCount(total);
        final long segSize = (total + n - 1) / n;
        long sum = 0;
        for (int i = 0; i < n; i++) {
            final long start = i * segSize;
            final long end = Math.min(total - 1, start + segSize - 1);
            if (start > end) {
                continue;
            }
            sum += Math.min(part(file, i).length(), end - start + 1);
        }
        return sum;
    }

    /** Makes sure the file is fully downloaded. Returns false if paused or canceled. */
    private boolean ensureFile(final DownloadItem item, final Job job, final String url,
                               final File file, final long total) throws Exception {
        if (total > 0 && file.exists() && file.length() == total) {
            return true;
        }
        if (total <= 0) {
            file.delete();
            downloadStream(item, job, url, file);
            return !job.paused && !job.canceled;
        }
        for (int pass = 0; pass < 5; pass++) {
            if (job.paused || job.canceled) {
                return false;
            }
            downloadSegments(item, job, url, file, total);
            if (existing(file, total) >= total) {
                joinParts(file, total);
                return true;
            }
        }
        return false;
    }

    private void downloadSegments(final DownloadItem item, final Job job, final String url,
                                  final File file, final long total) throws Exception {
        final int n = segmentCount(total);
        final long segSize = (total + n - 1) / n;
        final ExecutorService pool = Executors.newFixedThreadPool(n);
        final List<Future<Void>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < n; i++) {
                final long start = i * segSize;
                final long end = Math.min(total - 1, start + segSize - 1);
                if (start > end) {
                    continue;
                }
                final File partFile = part(file, i);
                final Callable<Void> task = () -> {
                    segment(item, job, url, partFile, start, end);
                    return null;
                };
                futures.add(pool.submit(task));
            }
            Exception error = null;
            for (final Future<Void> f : futures) {
                try {
                    f.get();
                } catch (final ExecutionException e) {
                    final Throwable cause = e.getCause();
                    error = cause instanceof Exception ? (Exception) cause : e;
                }
            }
            if (error != null) {
                throw error;
            }
        } finally {
            pool.shutdownNow();
        }
    }

    private void segment(final DownloadItem item, final Job job, final String url,
                         final File partFile, final long start, final long end)
            throws IOException {
        final OkHttpClient client = AstgDownloader.getInstance().httpClient();
        int attempts = 0;
        while (!job.paused && !job.canceled) {
            final long pos = start + partFile.length();
            if (pos > end) {
                return;
            }
            final long chunkEnd = Math.min(end, pos + CHUNK - 1);
            final long wanted = chunkEnd - pos + 1;
            final Request request = new Request.Builder()
                    .url(url + "&range=" + pos + "-" + chunkEnd)
                    .header("User-Agent", AstgDownloader.USER_AGENT)
                    .build();
            try (Response response = client.newCall(request).execute()) {
                if (!response.isSuccessful() || response.body() == null) {
                    throw new IOException("HTTP " + response.code());
                }
                long got = 0;
                try (InputStream is = response.body().byteStream();
                     OutputStream os = new FileOutputStream(partFile, true)) {
                    final byte[] buffer = new byte[64 * 1024];
                    int n;
                    while ((n = is.read(buffer)) != -1) {
                        os.write(buffer, 0, n);
                        got += n;
                        onBytes(item, job, n);
                        if (job.paused || job.canceled) {
                            return;
                        }
                        if (got > wanted) {
                            throw new IOException("Server ignored the range");
                        }
                    }
                }
                if (got == 0) {
                    throw new IOException("Empty response");
                }
                attempts = 0;
            } catch (final IOException e) {
                if (job.paused || job.canceled) {
                    return;
                }
                attempts++;
                if (attempts >= MAX_RETRIES) {
                    throw e;
                }
                try {
                    Thread.sleep(1000L * attempts);
                } catch (final InterruptedException interrupted) {
                    throw new IOException("Interrupted");
                }
            }
        }
    }

    /** For files with unknown size: one connection, no resume. */
    private void downloadStream(final DownloadItem item, final Job job, final String url,
                                final File file) throws IOException {
        final OkHttpClient client = AstgDownloader.getInstance().httpClient();
        long pos = 0;
        try (OutputStream os = new FileOutputStream(file)) {
            while (!job.paused && !job.canceled) {
                final long wanted = CHUNK;
                final Request request = new Request.Builder()
                        .url(url + "&range=" + pos + "-" + (pos + wanted - 1))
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
                            onBytes(item, job, n);
                            if (job.paused || job.canceled) {
                                return;
                            }
                        }
                    }
                }
                pos += got;
                if (got < wanted) {
                    return;
                }
            }
        }
    }

    private void joinParts(final File file, final long total) throws IOException {
        final int n = segmentCount(total);
        try (OutputStream os = new FileOutputStream(file)) {
            final byte[] buffer = new byte[64 * 1024];
            for (int i = 0; i < n; i++) {
                final File p = part(file, i);
                if (!p.exists()) {
                    continue;
                }
                try (InputStream is = new FileInputStream(p)) {
                    int read;
                    while ((read = is.read(buffer)) != -1) {
                        os.write(buffer, 0, read);
                    }
                }
            }
        }
        if (file.length() != total) {
            file.delete();
            throw new IOException("File size mismatch, try again");
        }
        for (int i = 0; i < n; i++) {
            part(file, i).delete();
        }
    }

    private void onBytes(final DownloadItem item, final Job job, final int n) {
        final long done = job.counter.addAndGet(n);
        item.done = done;
        final long now = System.currentTimeMillis();
        synchronized (job) {
            if (now - job.lastTime >= 1000) {
                item.speed = (done - job.lastBytes) * 1000 / (now - job.lastTime);
                job.lastTime = now;
                job.lastBytes = done;
            }
        }
        changedThrottled();
    }
}
