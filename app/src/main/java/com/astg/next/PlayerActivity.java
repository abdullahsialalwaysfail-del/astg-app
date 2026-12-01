package com.astg.next;

import android.Manifest;
import android.app.DownloadManager;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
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
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.android.exoplayer2.ExoPlayer;
import com.google.android.exoplayer2.PlaybackException;
import com.google.android.exoplayer2.Player;
import com.google.android.exoplayer2.ui.StyledPlayerView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.schabi.newpipe.extractor.stream.AudioStream;
import org.schabi.newpipe.extractor.stream.Description;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.VideoStream;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Video page: player on top, details below. Playback runs in PlaybackService. */
public class PlayerActivity extends AppCompatActivity {
    public static final String EXTRA_URL = "url";
    public static final String EXTRA_TITLE = "title";
    private static final int REQ_STORAGE = 7;
    private static final int AUTO_MAX_HEIGHT = 720;

    /** One playable quality. audioUrl is null for streams that already contain audio. */
    private static final class Option {
        final String label;
        final int height;
        final String videoUrl;
        final String audioUrl;

        Option(final String label, final int height, final String videoUrl,
               final String audioUrl) {
            this.label = label;
            this.height = height;
            this.videoUrl = videoUrl;
            this.audioUrl = audioUrl;
        }
    }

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
    private TextView commentsHeader;
    private ImageView channelAvatar;
    private MaterialButton btnSave;
    private MaterialButton btnAudio;
    private MaterialButton btnDownload;
    private MaterialButton btnQuality;
    private MaterialButton btnShare;
    private MaterialButton btnSubscribe;
    private VideoAdapter relatedAdapter;
    private CommentAdapter commentAdapter;

    private PlaybackService service;
    private boolean bound;
    private boolean started;
    private ExoPlayer player;

    private StreamInfo info;
    private VideoEntry entry;
    private List<VideoStream> muxed = new ArrayList<>();
    private List<Option> options = new ArrayList<>();
    private AudioStream bestAudio;
    private int selectedHeight = -1;
    private boolean audioOnly;
    private AudioStream selectedAudio;
    private boolean descExpanded;
    private boolean landscape;
    private Insets bars = Insets.NONE;
    private Runnable pendingDownload;

    private final Player.Listener playerListener = new Player.Listener() {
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
    };

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(final ComponentName name, final IBinder binder) {
            service = ((PlaybackService.LocalBinder) binder).getService();
            attachPlayer();
            maybeStart();
        }

        @Override
        public void onServiceDisconnected(final ComponentName name) {
            detachPlayer();
            service = null;
        }
    };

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
        commentsHeader = findViewById(R.id.commentsHeader);
        btnSave = findViewById(R.id.btnSave);
        btnAudio = findViewById(R.id.btnAudio);
        btnDownload = findViewById(R.id.btnDownload);
        btnQuality = findViewById(R.id.btnQuality);
        btnShare = findViewById(R.id.btnShare);
        btnSubscribe = findViewById(R.id.btnSubscribe);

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

        final RecyclerView commentsList = findViewById(R.id.commentsList);
        commentAdapter = new CommentAdapter();
        commentsList.setLayoutManager(new LinearLayoutManager(this));
        commentsList.setAdapter(commentAdapter);

        btnDownload.setOnClickListener(v -> showDownloadDialog());
        btnQuality.setOnClickListener(v -> showQualityDialog());
        btnSave.setOnClickListener(v -> toggleSave());
        btnShare.setOnClickListener(v -> share());
        btnAudio.setOnClickListener(v -> toggleAudioOnly());
        btnSubscribe.setOnClickListener(v -> toggleSubscribe());
        findViewById(R.id.channelRow).setOnClickListener(v -> openChannel());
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

    // ---------- service / player ----------

    @Override
    protected void onStart() {
        super.onStart();
        final Intent intent = new Intent(this, PlaybackService.class);
        startService(intent);
        bound = bindService(intent, connection, BIND_AUTO_CREATE);
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (bound) {
            detachPlayer();
            unbindService(connection);
            bound = false;
            service = null;
        }
        started = false;
    }

    private void attachPlayer() {
        player = service.getPlayer();
        player.addListener(playerListener);
        playerView.setPlayer(player);
        progress.setVisibility(player.getPlaybackState() == Player.STATE_BUFFERING
                ? View.VISIBLE : View.GONE);
    }

    private void detachPlayer() {
        if (player != null) {
            player.removeListener(playerListener);
        }
        playerView.setPlayer(null);
        player = null;
    }

    private void maybeStart() {
        if (info == null || service == null || started) {
            return;
        }
        started = true;
        if (info.getUrl().equals(service.getNowUrl())) {
            return; // already playing this video (we came back from the background)
        }
        playSelected(0);
    }

    private void playSelected(final long positionMs) {
        final Option option = chooseOption();
        if (option == null || service == null) {
            progress.setVisibility(View.GONE);
            Toast.makeText(this, R.string.no_streams, Toast.LENGTH_LONG).show();
            return;
        }
        final Intent open = new Intent(this, PlayerActivity.class)
                .putExtra(EXTRA_URL, info.getUrl())
                .putExtra(EXTRA_TITLE, entry.title)
                .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP
                        | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        final PendingIntent pending = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        service.play(info.getUrl(), entry.title, entry.uploader, pending,
                option.videoUrl, option.audioUrl, positionMs);
    }

    private void restartKeepingPosition() {
        playSelected(player != null ? player.getCurrentPosition() : 0);
    }

    private List<Option> buildOptions() {
        final List<Option> out = new ArrayList<>();
        final Set<Integer> heights = new HashSet<>();
        if (bestAudio != null) {
            for (final VideoStream s : Engine.videoOnly(info)) {
                final int h = Engine.height(s);
                if (h > 0 && heights.add(h)) {
                    out.add(new Option(h + "p", h, s.getContent(), bestAudio.getContent()));
                }
            }
        }
        for (final VideoStream s : muxed) {
            final int h = Engine.height(s);
            if (h > 0 && heights.add(h)) {
                out.add(new Option(h + "p", h, s.getContent(), null));
            }
        }
        Collections.sort(out, (a, b) -> b.height - a.height);
        return out;
    }

    private Option chooseOption() {
        final AudioStream chosenAudio = selectedAudio != null ? selectedAudio : bestAudio;
        if (audioOnly && chosenAudio != null) {
            return new Option("audio", 0, chosenAudio.getContent(), null);
        }
        if (!options.isEmpty()) {
            if (selectedHeight > 0) {
                for (final Option o : options) {
                    if (o.height == selectedHeight) {
                        return o;
                    }
                }
            }
            for (final Option o : options) {
                if (o.height <= AUTO_MAX_HEIGHT) {
                    return o;
                }
            }
            return options.get(options.size() - 1);
        }
        final String hls = info.getHlsUrl();
        if (hls != null && !hls.isEmpty()) {
            return new Option("live", 0, hls, null);
        }
        if (bestAudio != null) {
            return new Option("audio", 0, bestAudio.getContent(), null);
        }
        return null;
    }

    // ---------- loaded data ----------

    private void onLoaded(final StreamInfo loaded) {
        if (isDestroyed()) {
            return;
        }
        info = loaded;
        entry = VideoEntry.from(loaded);
        muxed = Engine.muxed(loaded);
        bestAudio = Engine.bestAudio(loaded);
        options = buildOptions();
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
        if (desc != null && desc.content() != null && !desc.content().isEmpty()) {
            descriptionView.setText(desc.type() == Description.Type.HTML
                    ? Html.fromHtml(desc.content(), Html.FROM_HTML_MODE_LEGACY)
                    : desc.content());
            descriptionView.setVisibility(View.VISIBLE);
        } else {
            descriptionView.setVisibility(View.GONE);
        }

        relatedAdapter.setItems(Engine.related(loaded));
        updateSaveButton();
        updateSubscribeButton();
        setActionsEnabled(true);
        maybeStart();
        loadComments(loaded.getUrl());
    }

    private void loadComments(final String url) {
        io.execute(() -> {
            try {
                final List<CommentEntry> comments = Engine.comments(url);
                ui.post(() -> {
                    if (isDestroyed() || comments.isEmpty()) {
                        return;
                    }
                    commentAdapter.setItems(comments);
                    commentsHeader.setVisibility(View.VISIBLE);
                });
            } catch (final Exception e) {
                // comments are optional: ignore when they are off or fail
            }
        });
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

    // ---------- actions ----------

    private void setActionsEnabled(final boolean enabled) {
        btnDownload.setEnabled(enabled);
        btnQuality.setEnabled(enabled);
        btnSave.setEnabled(enabled);
        btnShare.setEnabled(enabled);
        btnAudio.setEnabled(enabled);
        btnSubscribe.setEnabled(enabled);
    }

    private void showQualityDialog() {
        final List<AudioStream> audios = Engine.audioStreams(info);
        if (options.isEmpty() && audios.isEmpty()) {
            Toast.makeText(this, R.string.no_streams, Toast.LENGTH_SHORT).show();
            return;
        }
        final List<String> labels = new ArrayList<>();
        labels.add(getString(R.string.auto_quality));
        for (final Option o : options) {
            labels.add(o.label);
        }
        for (final AudioStream a : audios) {
            labels.add(getString(R.string.quality_audio, bitrateText(a),
                    Engine.suffix(a.getFormat(), "m4a")));
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.quality)
                .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                    if (which == 0) {
                        selectedHeight = -1;
                        selectedAudio = null;
                        audioOnly = false;
                    } else if (which <= options.size()) {
                        selectedHeight = options.get(which - 1).height;
                        selectedAudio = null;
                        audioOnly = false;
                    } else {
                        selectedAudio = audios.get(which - 1 - options.size());
                        audioOnly = true;
                    }
                    updateAudioButton();
                    restartKeepingPosition();
                })
                .show();
    }

    private static String bitrateText(final AudioStream audio) {
        return audio.getAverageBitrate() > 0 ? audio.getAverageBitrate() + " kbps" : "audio";
    }

    private void toggleAudioOnly() {
        if (bestAudio == null) {
            Toast.makeText(this, R.string.no_streams, Toast.LENGTH_SHORT).show();
            return;
        }
        audioOnly = !audioOnly;
        selectedAudio = null;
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

    private ChannelEntry channelEntry() {
        return new ChannelEntry(info.getUploaderUrl(), entry.uploader, entry.avatar);
    }

    private void toggleSubscribe() {
        if (info == null || info.getUploaderUrl() == null) {
            return;
        }
        final boolean now = Library.toggleSub(this, channelEntry());
        updateSubscribeButton();
        Toast.makeText(this, now ? R.string.subscribed_toast : R.string.unsubscribed_toast,
                Toast.LENGTH_SHORT).show();
    }

    private void updateSubscribeButton() {
        final boolean subscribed = info != null && info.getUploaderUrl() != null
                && Library.isSubscribed(this, info.getUploaderUrl());
        btnSubscribe.setText(subscribed ? R.string.subscribed : R.string.subscribe);
    }

    private void openChannel() {
        if (info == null || info.getUploaderUrl() == null) {
            return;
        }
        final Intent intent = new Intent(this, ChannelActivity.class);
        intent.putExtra(ChannelActivity.EXTRA_URL, info.getUploaderUrl());
        intent.putExtra(ChannelActivity.EXTRA_NAME, entry.uploader);
        intent.putExtra(ChannelActivity.EXTRA_AVATAR, entry.avatar);
        startActivity(intent);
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

    /** One thing the user can download. audioUrl != null means: merge video + audio. */
    private static final class Choice {
        final String label;
        final String url;
        final String audioUrl;
        final String name;

        Choice(final String label, final String url, final String audioUrl, final String name) {
            this.label = label;
            this.url = url;
            this.audioUrl = audioUrl;
            this.name = name;
        }
    }

    private void showDownloadDialog() {
        final List<Choice> choices = new ArrayList<>();
        final String base = safeName(entry.title);

        // HD video: video-only mp4 + m4a audio, merged by the app
        final AudioStream m4a = Engine.bestM4a(info);
        if (m4a != null) {
            for (final VideoStream s : Engine.videoOnlyMp4(info)) {
                final int h = Engine.height(s);
                choices.add(new Choice(getString(R.string.download_video_hd, h + "p"),
                        s.getContent(), m4a.getContent(), base + " (" + h + "p)"));
            }
        }
        // video that already has sound
        for (final VideoStream s : muxed) {
            final String ext = Engine.suffix(s.getFormat(), "mp4");
            final int h = Engine.height(s);
            choices.add(new Choice(getString(R.string.download_video, h + "p", ext),
                    s.getContent(), null, base + " (" + h + "p)." + ext));
        }
        // music: every audio quality
        for (final AudioStream a : Engine.audioStreams(info)) {
            final String ext = Engine.suffix(a.getFormat(), "m4a");
            choices.add(new Choice(getString(R.string.download_music, bitrateText(a), ext),
                    a.getContent(), null, base + " (" + bitrateText(a) + ")." + ext));
        }
        if (choices.isEmpty()) {
            Toast.makeText(this, R.string.no_streams, Toast.LENGTH_SHORT).show();
            return;
        }
        final String[] labels = new String[choices.size()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = choices.get(i).label;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.download)
                .setItems(labels, (dialog, which) -> {
                    final Choice c = choices.get(which);
                    if (c.audioUrl != null) {
                        startMergeDownload(c);
                    } else {
                        startDownload(c.url, c.name);
                    }
                })
                .show();
    }

    private void startMergeDownload(final Choice choice) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            pendingDownload = () -> startMergeDownload(choice);
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},
                    REQ_STORAGE);
            return;
        }
        final Intent intent = new Intent(this, MergeDownloadService.class)
                .putExtra(MergeDownloadService.EXTRA_VIDEO_URL, choice.url)
                .putExtra(MergeDownloadService.EXTRA_AUDIO_URL, choice.audioUrl)
                .putExtra(MergeDownloadService.EXTRA_NAME, choice.name);
        ContextCompat.startForegroundService(this, intent);
        Toast.makeText(this, R.string.download_merge_started, Toast.LENGTH_LONG).show();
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
        String name = title == null ? "video"
                : title.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        if (name.isEmpty()) {
            name = "video";
        }
        return name.length() > 80 ? name.substring(0, 80) : name;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        io.shutdownNow();
    }
}
