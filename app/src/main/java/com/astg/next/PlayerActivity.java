package com.astg.next;

import android.Manifest;
import android.app.DownloadManager;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.text.Html;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.android.exoplayer2.ExoPlayer;
import com.google.android.exoplayer2.MediaItem;
import com.google.android.exoplayer2.PlaybackException;
import com.google.android.exoplayer2.Player;
import com.google.android.exoplayer2.source.DefaultMediaSourceFactory;
import com.google.android.exoplayer2.ui.StyledPlayerView;
import com.google.android.exoplayer2.upstream.DefaultHttpDataSource;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.schabi.newpipe.extractor.stream.AudioStream;
import org.schabi.newpipe.extractor.stream.Description;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.VideoStream;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Video page: player on top, details and actions below. Fullscreen = landscape. */
public class PlayerActivity extends AppCompatActivity {
    public static final String EXTRA_URL = "url";
    public static final String EXTRA_TITLE = "title";
    private static final int REQ_STORAGE = 7;

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());

    private View root;
    private View infoScroll;
    private FrameLayout playerFrame;
    private StyledPlayerView playerView;
    private ProgressBar progress;
    private TextView titleView;
    private TextView metaView;
    private TextView channelName;
    private TextView descriptionView;
    private ImageView channelAvatar;
    private MaterialButton btnSave;
    private MaterialButton btnAudio;
    private MaterialButton btnDownload;
    private MaterialButton btnQuality;
    private MaterialButton btnShare;
    private VideoAdapter relatedAdapter;

    private ExoPlayer player;
    private StreamInfo info;
    private VideoEntry entry;
    private List<VideoStream> muxed = new ArrayList<>();
    private AudioStream bestAudio;
    private int selectedHeight = -1;
    private boolean audioOnly;
    private boolean descExpanded;
    private boolean landscape;
    private Insets bars = Insets.NONE;
    private Runnable pendingDownload;

    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_player);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        root = findViewById(R.id.root);
        infoScroll = findViewById(R.id.infoScroll);
        playerFrame = findViewById(R.id.playerFrame);
        playerView = findViewById(R.id.playerView);
        progress = findViewById(R.id.playerProgress);
        titleView = findViewById(R.id.videoTitle);
        metaView = findViewById(R.id.videoMeta);
        channelName = findViewById(R.id.channelName);
        channelAvatar = findViewById(R.id.channelAvatar);
        descriptionView = findViewById(R.id.description);
        btnSave = findViewById(R.id.btnSave);
        btnAudio = findViewById(R.id.btnAudio);
        btnDownload = findViewById(R.id.btnDownload);
        btnQuality = findViewById(R.id.btnQuality);
        btnShare = findViewById(R.id.btnShare);

        titleView.setText(getIntent().getStringExtra(EXTRA_TITLE));
        setActionsEnabled(false);

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, windowInsets) -> {
            bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            applyLayout();
            return windowInsets;
        });

        // fullscreen button in the player = rotate to landscape / back to portrait
        playerView.setControllerOnFullScreenModeChangedListener(isFullScreen ->
                setRequestedOrientation(isFullScreen
                        ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT));

        final RecyclerView relatedList = findViewById(R.id.relatedList);
        relatedAdapter = new VideoAdapter(this::openOther);
        relatedList.setLayoutManager(new LinearLayoutManager(this));
        relatedList.setAdapter(relatedAdapter);

        btnDownload.setOnClickListener(v -> showDownloadDialog());
        btnQuality.setOnClickListener(v -> showQualityDialog());
        btnSave.setOnClickListener(v -> toggleSave());
        btnShare.setOnClickListener(v -> share());
        btnAudio.setOnClickListener(v -> toggleAudioOnly());
        descriptionView.setOnClickListener(v -> {
            descExpanded = !descExpanded;
            descriptionView.setMaxLines(descExpanded ? Integer.MAX_VALUE : 4);
        });

        applyLayout();

        final String videoUrl = getIntent().getStringExtra(EXTRA_URL);
        io.execute(() -> {
            try {
                final StreamInfo loaded = Engine.load(videoUrl);
                ui.post(() -> onLoaded(loaded));
            } catch (final Exception e) {
                ui.post(() -> {
                    progress.setVisibility(View.GONE);
                    Toast.makeText(this, String.valueOf(e.getMessage()), Toast.LENGTH_LONG)
                            .show();
                });
            }
        });
    }

    private void onLoaded(final StreamInfo loaded) {
        if (isDestroyed()) {
            return;
        }
        info = loaded;
        entry = VideoEntry.from(loaded);
        muxed = Engine.muxed(loaded);
        bestAudio = Engine.bestAudio(loaded);
        Library.addHistory(this, entry);

        titleView.setText(entry.title);
        final StringBuilder meta = new StringBuilder();
        if (entry.views >= 0) {
            meta.append(Fmt.count(entry.views)).append(" views");
        }
        if (entry.dateText != null && !entry.dateText.isEmpty()) {
            if (meta.length() > 0) {
                meta.append(" \u2022 ");
            }
            meta.append(entry.dateText);
        }
        metaView.setText(meta);

        channelName.setText(entry.uploader);
        Glide.with(channelAvatar).load(entry.avatar).centerCrop().into(channelAvatar);

        final Description desc = loaded.getDescription();
        if (desc != null && desc.getContent() != null && !desc.getContent().isEmpty()) {
            descriptionView.setText(desc.getType() == Description.HTML
                    ? Html.fromHtml(desc.getContent(), Html.FROM_HTML_MODE_LEGACY)
                    : desc.getContent());
            descriptionView.setVisibility(View.VISIBLE);
        } else {
            descriptionView.setVisibility(View.GONE);
        }

        relatedAdapter.setItems(Engine.related(loaded));
        updateSaveButton();
        setActionsEnabled(true);
        startPlayback(0);
    }

    // ---------- layout / orientation ----------

    private void applyLayout() {
        landscape = getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
        final WindowInsetsControllerCompat controller =
                new WindowInsetsControllerCompat(getWindow(), root);
        final ViewGroup.LayoutParams lp = playerFrame.getLayoutParams();
        if (landscape) {
            infoScroll.setVisibility(View.GONE);
            root.setPadding(0, 0, 0, 0);
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            controller.hide(WindowInsetsCompat.Type.systemBars());
            controller.setSystemBarsBehavior(
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        } else {
            infoScroll.setVisibility(View.VISIBLE);
            root.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            final int width = getResources().getDisplayMetrics().widthPixels
                    - bars.left - bars.right;
            lp.height = width * 9 / 16;
            controller.show(WindowInsetsCompat.Type.systemBars());
        }
        playerFrame.setLayoutParams(lp);
    }

    @Override
    public void onConfigurationChanged(@NonNull final Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        applyLayout();
        if (!landscape) {
            // back in portrait: allow auto rotate again
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        }
    }

    // ---------- playback ----------

    private String chooseUrl() {
        if (audioOnly && bestAudio != null) {
            return bestAudio.getContent();
        }
        if (!muxed.isEmpty()) {
            VideoStream chosen = null;
            if (selectedHeight > 0) {
                for (final VideoStream v : muxed) {
                    if (Engine.height(v) == selectedHeight) {
                        chosen = v;
                        break;
                    }
                }
            }
            if (chosen == null) {
                chosen = muxed.get(0);
            }
            return chosen.getContent();
        }
        final String hls = info.getHlsUrl();
        if (hls != null && !hls.isEmpty()) {
            return hls;
        }
        if (bestAudio != null) {
            return bestAudio.getContent();
        }
        return null;
    }

    private void startPlayback(final long positionMs) {
        final String url = chooseUrl();
        if (url == null) {
            progress.setVisibility(View.GONE);
            Toast.makeText(this, R.string.no_streams, Toast.LENGTH_LONG).show();
            return;
        }
        if (player == null) {
            createPlayer();
        }
        player.setMediaItem(MediaItem.fromUri(url), positionMs);
        player.prepare();
        player.setPlayWhenReady(true);
    }

    private void createPlayer() {
        final DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setUserAgent(AstgDownloader.USER_AGENT)
                .setAllowCrossProtocolRedirects(true);
        player = new ExoPlayer.Builder(this)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(http))
                .build();
        player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(final int state) {
                progress.setVisibility(state == Player.STATE_BUFFERING
                        ? View.VISIBLE : View.GONE);
            }

            @Override
            public void onPlayerError(@NonNull final PlaybackException error) {
                progress.setVisibility(View.GONE);
                Toast.makeText(PlayerActivity.this, String.valueOf(error.getMessage()),
                        Toast.LENGTH_LONG).show();
            }
        });
        playerView.setPlayer(player);
    }

    private void restartKeepingPosition() {
        final long position = player != null ? player.getCurrentPosition() : 0;
        startPlayback(position);
    }

    // ---------- actions ----------

    private void setActionsEnabled(final boolean enabled) {
        btnDownload.setEnabled(enabled);
        btnQuality.setEnabled(enabled);
        btnSave.setEnabled(enabled);
        btnShare.setEnabled(enabled);
        btnAudio.setEnabled(enabled);
    }

    private void showQualityDialog() {
        if (muxed.isEmpty()) {
            Toast.makeText(this, R.string.no_streams, Toast.LENGTH_SHORT).show();
            return;
        }
        final List<String> labels = new ArrayList<>();
        labels.add(getString(R.string.auto_quality));
        for (final VideoStream s : muxed) {
            labels.add(Engine.height(s) + "p  \u2022  "
                    + Engine.suffix(s.getFormat(), "mp4"));
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.quality)
                .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                    selectedHeight = which == 0 ? -1 : Engine.height(muxed.get(which - 1));
                    audioOnly = false;
                    updateAudioButton();
                    restartKeepingPosition();
                })
                .show();
    }

    private void toggleAudioOnly() {
        if (bestAudio == null) {
            Toast.makeText(this, R.string.no_streams, Toast.LENGTH_SHORT).show();
            return;
        }
        audioOnly = !audioOnly;
        updateAudioButton();
        restartKeepingPosition();
    }

    private void updateAudioButton() {
        btnAudio.setText(audioOnly ? R.string.video_mode : R.string.audio_mode);
    }

    private void toggleSave() {
        if (entry == null) {
            return;
        }
        final boolean nowSaved = Library.toggleSaved(this, entry);
        updateSaveButton();
        Toast.makeText(this, nowSaved ? R.string.saved_toast : R.string.removed_toast,
                Toast.LENGTH_SHORT).show();
    }

    private void updateSaveButton() {
        btnSave.setText(entry != null && Library.isSaved(this, entry.url)
                ? R.string.saved : R.string.save);
    }

    private void share() {
        if (entry == null) {
            return;
        }
        final Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_TEXT, entry.title + "\n" + entry.url);
        startActivity(Intent.createChooser(send, getString(R.string.share)));
    }

    private void openOther(final VideoEntry other) {
        final Intent intent = new Intent(this, PlayerActivity.class);
        intent.putExtra(EXTRA_URL, other.url);
        intent.putExtra(EXTRA_TITLE, other.title);
        startActivity(intent);
        finish();
    }

    // ---------- download ----------

    private void showDownloadDialog() {
        final List<String> labels = new ArrayList<>();
        final List<String> urls = new ArrayList<>();
        final List<String> names = new ArrayList<>();
        final String base = safeName(entry.title);

        for (final VideoStream s : muxed) {
            final String ext = Engine.suffix(s.getFormat(), "mp4");
            labels.add(getString(R.string.download_video, Engine.height(s) + "p", ext));
            urls.add(s.getContent());
            names.add(base + " (" + Engine.height(s) + "p)." + ext);
        }
        if (bestAudio != null) {
            final String ext = Engine.suffix(bestAudio.getFormat(), "m4a");
            final int kbps = bestAudio.getAverageBitrate();
            labels.add(getString(R.string.download_audio,
                    kbps > 0 ? kbps + " kbps" : "best", ext));
            urls.add(bestAudio.getContent());
            names.add(base + " (audio)." + ext);
        }
        if (labels.isEmpty()) {
            Toast.makeText(this, R.string.no_streams, Toast.LENGTH_SHORT).show();
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.download)
                .setItems(labels.toArray(new String[0]), (dialog, which) ->
                        startDownload(urls.get(which), names.get(which)))
                .show();
    }

    private void startDownload(final String url, final String fileName) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            pendingDownload = () -> enqueueDownload(url, fileName);
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},
                    REQ_STORAGE);
            return;
        }
        enqueueDownload(url, fileName);
    }

    private void enqueueDownload(final String url, final String fileName) {
        try {
            final DownloadManager.Request request =
                    new DownloadManager.Request(Uri.parse(url))
                            .addRequestHeader("User-Agent", AstgDownloader.USER_AGENT)
                            .setTitle(fileName)
                            .setNotificationVisibility(
                                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                            .setAllowedOverMetered(true)
                            .setDestinationInExternalPublicDir(
                                    Environment.DIRECTORY_DOWNLOADS, "ASTG/" + fileName);
            final DownloadManager manager =
                    (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
            manager.enqueue(request);
            Toast.makeText(this, R.string.download_started, Toast.LENGTH_LONG).show();
        } catch (final Exception e) {
            Toast.makeText(this, String.valueOf(e.getMessage()), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onRequestPermissionsResult(final int requestCode,
                                           @NonNull final String[] permissions,
                                           @NonNull final int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_STORAGE && grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED
                && pendingDownload != null) {
            pendingDownload.run();
        }
        pendingDownload = null;
    }

    private static String safeName(final String title) {
        String name = title == null ? "video" : title.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        if (name.isEmpty()) {
            name = "video";
        }
        return name.length() > 80 ? name.substring(0, 80) : name;
    }

    // ---------- lifecycle ----------

    @Override
    protected void onStop() {
        super.onStop();
        if (player != null) {
            player.pause();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        io.shutdownNow();
        if (player != null) {
            player.release();
            player = null;
        }
    }
}
