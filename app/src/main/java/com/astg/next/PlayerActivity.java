package com.astg.next;

import android.Manifest;
import android.app.PendingIntent;
import android.app.PictureInPictureParams;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.text.Html;
import android.text.method.LinkMovementMethod;
import android.util.Rational;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.core.widget.NestedScrollView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.schabi.newpipe.extractor.stream.AudioStream;
import org.schabi.newpipe.extractor.stream.Description;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.SubtitlesStream;
import org.schabi.newpipe.extractor.stream.VideoStream;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Video page: player on top, details below. Playback runs in PlaybackService. */
@OptIn(markerClass = UnstableApi.class)
public class PlayerActivity extends AppCompatActivity {
    public static final String EXTRA_URL = "url";
    public static final String EXTRA_TITLE = "title";
    private static final int REQ_STORAGE = 7;
    private static final int AUTO_MAX_HEIGHT = 720;
    private static final int AUTO_MAX_HEIGHT_METERED = 480;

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

    private final ExecutorService io = Executors.newFixedThreadPool(2);
    private final Handler ui = new Handler(Looper.getMainLooper());

    private View root;
    private NestedScrollView infoScroll;
    private FrameLayout playerFrame;
    private PlayerView playerView;
    private TextView seekHint;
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
    private MaterialButton btnCaptions;
    private MaterialButton btnNext;
    private MaterialButton btnPip;
    private MaterialButton btnSleep;
    private MaterialButton btnAi;
    private VideoAdapter relatedAdapter;
    private CommentAdapter commentAdapter;

    private PlaybackService service;
    private boolean bound;
    private boolean started;
    private ExoPlayer player;

    private String currentUrl;
    private int loadToken;
    private StreamInfo info;
    private VideoEntry entry;
    private List<VideoStream> muxed = new ArrayList<>();
    private List<Option> options = new ArrayList<>();
    private List<SubtitlesStream> subtitles = new ArrayList<>();
    private List<VideoEntry> related = new ArrayList<>();
    private AudioStream bestAudio;
    private AudioStream selectedAudio;
    private SubtitlesStream selectedSubtitle;
    private int selectedHeight = -1;
    private boolean audioOnly;
    private boolean descExpanded;
    private boolean landscape;
    private boolean pip;
    private Insets bars = Insets.NONE;
    private Runnable pendingDownload;

    private final Player.Listener playerListener = new Player.Listener() {
        @Override
        public void onPlaybackStateChanged(final int state) {
            progress.setVisibility(state == Player.STATE_BUFFERING
                    ? View.VISIBLE : View.GONE);
            if (state == Player.STATE_ENDED) {
                if (info != null) {
                    Library.setPosition(PlayerActivity.this, info.getUrl(), 0);
                }
                if (AstgSettings.autoplay(PlayerActivity.this)) {
                    ui.post(PlayerActivity.this::playNext);
                }
            }
        }

        @Override
        public void onIsPlayingChanged(final boolean playing) {
            if (playing) {
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            } else {
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            }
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

        root = findViewById(R.id.root);
        infoScroll = findViewById(R.id.infoScroll);
        playerFrame = findViewById(R.id.playerFrame);
        playerView = findViewById(R.id.playerView);
        seekHint = findViewById(R.id.seekHint);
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
        btnCaptions = findViewById(R.id.btnCaptions);
        btnNext = findViewById(R.id.btnNext);
        btnPip = findViewById(R.id.btnPip);
        btnSleep = findViewById(R.id.btnSleep);
        btnAi = findViewById(R.id.btnAi);

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, windowInsets) -> {
            bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            applyLayout();
            return windowInsets;
        });

        // fullscreen button in the player = rotate to landscape / back to portrait
        playerView.setFullscreenButtonClickListener(isFullScreen ->
                setRequestedOrientation(isFullScreen
                        ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT));
        playerView.setShowSubtitleButton(true);

        // double tap on the left / right half = back / forward 10 seconds
        final GestureDetector detector = new GestureDetector(this,
                new GestureDetector.SimpleOnGestureListener() {
                    @Override
                    public boolean onDoubleTap(@NonNull final MotionEvent e) {
                        if (player == null) {
                            return false;
                        }
                        final boolean right = e.getX() > playerView.getWidth() / 2f;
                        if (right) {
                            player.seekForward();
                        } else {
                            player.seekBack();
                        }
                        showSeekHint(right ? "+10s" : "-10s");
                        return true;
                    }
                });
        playerView.setOnTouchListener((v, event) -> {
            detector.onTouchEvent(event);
            return false;
        });

        final RecyclerView relatedList = findViewById(R.id.relatedList);
        relatedAdapter = new VideoAdapter(item -> loadVideoPage(item.url, item.title));
        relatedList.setLayoutManager(new LinearLayoutManager(this));
        relatedList.setAdapter(relatedAdapter);

        final RecyclerView commentsList = findViewById(R.id.commentsList);
        commentAdapter = new CommentAdapter();
        commentsList.setLayoutManager(new LinearLayoutManager(this));
        commentsList.setAdapter(commentAdapter);

        btnDownload.setOnClickListener(v -> showDownloadDialog());
        btnQuality.setOnClickListener(v -> showQualityDialog());
        btnCaptions.setOnClickListener(v -> showCaptionsDialog());
        btnSave.setOnClickListener(v -> toggleSave());
        btnShare.setOnClickListener(v -> share());
        btnAudio.setOnClickListener(v -> toggleAudioOnly());
        btnSubscribe.setOnClickListener(v -> toggleSubscribe());
        btnNext.setOnClickListener(v -> playNext());
        btnPip.setOnClickListener(v -> enterPip());
        btnSleep.setOnClickListener(v -> showSleepDialog());
        btnAi.setOnClickListener(v -> openAi());
        findViewById(R.id.channelRow).setOnClickListener(v -> openChannel());
        descriptionView.setMovementMethod(LinkMovementMethod.getInstance());
        descriptionView.setOnClickListener(v -> {
            descExpanded = !descExpanded;
            descriptionView.setMaxLines(descExpanded ? Integer.MAX_VALUE : 4);
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (landscape && !pip) {
                    setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });

        applyLayout();
        loadVideoPage(getIntent().getStringExtra(EXTRA_URL),
                getIntent().getStringExtra(EXTRA_TITLE));
    }

    @Override
    protected void onNewIntent(@NonNull final Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        final String url = intent.getStringExtra(EXTRA_URL);
        if (url != null && !url.equals(currentUrl)) {
            loadVideoPage(url, intent.getStringExtra(EXTRA_TITLE));
        }
    }

    /** Shows a video on this page (also used for related videos and "Next"). */
    private void loadVideoPage(final String url, final String title) {
        if (url == null) {
            return;
        }
        currentUrl = url;
        final int token = ++loadToken;

        info = null;
        entry = null;
        started = false;
        selectedHeight = AstgSettings.defaultQuality(this);
        audioOnly = false;
        selectedAudio = null;
        selectedSubtitle = null;
        descExpanded = false;
        muxed = new ArrayList<>();
        options = new ArrayList<>();
        subtitles = new ArrayList<>();
        related = new ArrayList<>();
        bestAudio = null;

        titleView.setText(title);
        metaView.setText("");
        channelName.setText("");
        channelAvatar.setImageDrawable(null);
        descriptionView.setVisibility(View.GONE);
        commentsHeader.setVisibility(View.GONE);
        commentAdapter.setItems(new ArrayList<>());
        relatedAdapter.setItems(new ArrayList<>());
        btnAudio.setText(R.string.audio_mode);
        btnSubscribe.setText(R.string.subscribe);
        btnSave.setText(R.string.save);
        setActionsEnabled(false);
        progress.setVisibility(View.VISIBLE);
        infoScroll.scrollTo(0, 0);

        io.execute(() -> {
            try {
                final StreamInfo loaded = Engine.load(url);
                ui.post(() -> onLoaded(loaded, token));
            } catch (final Exception e) {
                ui.post(() -> {
                    if (token == loadToken) {
                        progress.setVisibility(View.GONE);
                        Toast.makeText(this, String.valueOf(e.getMessage()),
                                Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
    }

    // ---------- service / player ----------

    @Override
    protected void onStart() {
        super.onStart();
        startService(new Intent(this, PlaybackService.class));
        bound = bindService(new Intent(this, PlaybackService.class)
                .setAction(PlaybackService.ACTION_LOCAL), connection, BIND_AUTO_CREATE);
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (pip && service != null) {
            service.getPlayer().pause(); // the picture-in-picture window was closed
        }
        savePosition();
        if (bound) {
            detachPlayer();
            unbindService(connection);
            bound = false;
            service = null;
        }
        started = false;
    }

    /** Remembers where the video was left, so it can continue there next time. */
    private void savePosition() {
        if (player == null || info == null || entry == null || entry.live) {
            return;
        }
        final long duration = player.getDuration();
        final long position = player.getCurrentPosition();
        final boolean nearEnd = duration > 0 && position > duration - 15_000;
        Library.setPosition(this, info.getUrl(), nearEnd ? 0 : position);
    }

    private void showSeekHint(final String text) {
        seekHint.setText(text);
        seekHint.setVisibility(View.VISIBLE);
        ui.removeCallbacks(hideSeekHint);
        ui.postDelayed(hideSeekHint, 600);
    }

    private final Runnable hideSeekHint = () -> seekHint.setVisibility(View.GONE);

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
        long resume = entry.live ? 0 : Library.position(this, info.getUrl());
        if (resume > 0 && resume < 5000) {
            resume = 0;
        }
        playSelected(resume);
        if (resume > 0) {
            Toast.makeText(this, getString(R.string.resumed_at,
                    Fmt.duration(resume / 1000)), Toast.LENGTH_SHORT).show();
        }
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
        final SubtitlesStream sub = selectedSubtitle;
        service.play(info.getUrl(), entry.title, entry.uploader, entry.thumb, pending,
                option.videoUrl, option.audioUrl, positionMs,
                sub == null ? null : sub.getContent(),
                sub == null ? null : sub.getFormat().getMimeType(),
                sub == null ? null : sub.getLanguageTag());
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

    /** True on mobile data (saves data and starts faster). */
    private boolean isMetered() {
        final android.net.ConnectivityManager cm = (android.net.ConnectivityManager)
                getSystemService(CONNECTIVITY_SERVICE);
        return cm != null && cm.isActiveNetworkMetered();
    }

    private Option chooseOption() {
        final AudioStream chosenAudio = selectedAudio != null ? selectedAudio : bestAudio;
        if (audioOnly && chosenAudio != null) {
            return new Option("audio", 0, chosenAudio.getContent(), null);
        }
        if (!options.isEmpty()) {
            if (selectedHeight > 0) {
                for (final Option o : options) {
                    if (o.height <= selectedHeight) {
                        return o;
                    }
                }
                return options.get(options.size() - 1);
            }
            final int cap = AstgSettings.dataSaver(this) && isMetered()
                    ? AUTO_MAX_HEIGHT_METERED : AUTO_MAX_HEIGHT;
            for (final Option o : options) {
                if (o.height <= cap) {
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

    private void onLoaded(final StreamInfo loaded, final int token) {
        if (isDestroyed() || token != loadToken) {
            return;
        }
        info = loaded;
        entry = VideoEntry.from(loaded);
        muxed = Engine.muxed(loaded);
        bestAudio = Engine.bestAudio(loaded);
        options = buildOptions();
        subtitles = Engine.subtitles(loaded);
        related = Engine.related(loaded);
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
            descriptionView.setMaxLines(4);
            descriptionView.setVisibility(View.VISIBLE);
        } else {
            descriptionView.setVisibility(View.GONE);
        }

        relatedAdapter.setItems(related);
        updateSaveButton();
        updateSubscribeButton();
        setActionsEnabled(true);
        maybeStart();
        loadComments(loaded.getUrl(), token);
    }

    private void loadComments(final String url, final int token) {
        io.execute(() -> {
            try {
                final List<CommentEntry> comments = Engine.comments(url);
                ui.post(() -> {
                    if (isDestroyed() || token != loadToken || comments.isEmpty()) {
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

    // ---------- layout / orientation / picture-in-picture ----------

    private void applyLayout() {
        landscape = getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
        final boolean fullPlayer = landscape || pip;
        final WindowInsetsControllerCompat controller =
                new WindowInsetsControllerCompat(getWindow(), root);
        final ViewGroup.LayoutParams lp = playerFrame.getLayoutParams();
        if (fullPlayer) {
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
        if (!landscape && !pip) {
            // back in portrait: allow auto rotate again
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        }
    }

    @android.annotation.SuppressLint("NewApi")
    private void enterPip() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O
                || !getPackageManager().hasSystemFeature(
                PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            Toast.makeText(this, R.string.pip_not_supported, Toast.LENGTH_SHORT).show();
            return;
        }
        enterPictureInPictureMode(new PictureInPictureParams.Builder()
                .setAspectRatio(new Rational(16, 9)).build());
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && AstgSettings.autoPip(this)
                && player != null && player.isPlaying() && !audioOnly) {
            enterPip();
        }
    }

    @Override
    @android.annotation.SuppressLint("NewApi")
    public void onPictureInPictureModeChanged(final boolean isInPictureInPictureMode,
                                              @NonNull final Configuration newConfig) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig);
        pip = isInPictureInPictureMode;
        playerView.setUseController(!pip);
        applyLayout();
    }

    // ---------- actions ----------

    private void setActionsEnabled(final boolean enabled) {
        btnDownload.setEnabled(enabled);
        btnQuality.setEnabled(enabled);
        btnCaptions.setEnabled(enabled);
        btnSave.setEnabled(enabled);
        btnShare.setEnabled(enabled);
        btnAudio.setEnabled(enabled);
        btnSubscribe.setEnabled(enabled);
        btnNext.setEnabled(enabled);
        btnPip.setEnabled(enabled);
        btnSleep.setEnabled(enabled);
        btnAi.setEnabled(enabled);
    }

    /** Jumps to a moment chosen in the AI screen. */
    private final ActivityResultLauncher<Intent> aiLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    final long ms = result.getData().getLongExtra(AiActivity.EXTRA_SEEK_MS, -1);
                    if (ms >= 0 && player != null) {
                        player.seekTo(ms);
                        player.play();
                    }
                }
            });

    private void openAi() {
        if (entry == null) {
            return;
        }
        aiLauncher.launch(new Intent(this, AiActivity.class)
                .putExtra(AiActivity.EXTRA_URL, entry.url)
                .putExtra(AiActivity.EXTRA_TITLE, entry.title));
    }

    private void playNext() {
        for (final VideoEntry candidate : related) {
            if (!candidate.url.equals(currentUrl)) {
                loadVideoPage(candidate.url, candidate.title);
                return;
            }
        }
        Toast.makeText(this, R.string.no_next, Toast.LENGTH_SHORT).show();
    }

    private void showSleepDialog() {
        final String[] labels = {
                getString(R.string.sleep_minutes, 15), getString(R.string.sleep_minutes, 30),
                getString(R.string.sleep_minutes, 60), getString(R.string.sleep_off)};
        final int[] minutes = {15, 30, 60, 0};
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.sleep_timer)
                .setItems(labels, (dialog, which) -> {
                    if (service != null) {
                        service.setSleepTimer(minutes[which]);
                        Toast.makeText(this, minutes[which] == 0
                                        ? getString(R.string.sleep_off)
                                        : getString(R.string.sleep_set, minutes[which]),
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    private void showCaptionsDialog() {
        if (subtitles.isEmpty()) {
            Toast.makeText(this, R.string.no_captions, Toast.LENGTH_SHORT).show();
            return;
        }
        final List<String> labels = new ArrayList<>();
        labels.add(getString(R.string.captions_off));
        for (final SubtitlesStream s : subtitles) {
            labels.add(s.getDisplayLanguageName()
                    + (s.isAutoGenerated() ? " (" + getString(R.string.captions_auto) + ")" : ""));
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.captions)
                .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                    selectedSubtitle = which == 0 ? null : subtitles.get(which - 1);
                    restartKeepingPosition();
                })
                .show();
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

    // ---------- download ----------

    /** One thing the user can download. audioUrl != null means: merge video + audio. */
    private static final class Choice {
        final String label;
        final String url;
        final String audioUrl;
        final String fileName;
        final String mime;

        Choice(final String label, final String url, final String audioUrl,
               final String fileName, final String mime) {
            this.label = label;
            this.url = url;
            this.audioUrl = audioUrl;
            this.fileName = fileName;
            this.mime = mime;
        }
    }

    private static String mimeFor(final String ext, final boolean video) {
        final String kind = video ? "video/" : "audio/";
        if ("webm".equals(ext)) {
            return kind + "webm";
        }
        if ("m4a".equals(ext) || "mp4".equals(ext)) {
            return kind + "mp4";
        }
        return kind + ext;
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
                        s.getContent(), m4a.getContent(), base + " (" + h + "p).mp4",
                        "video/mp4"));
            }
        }
        // video that already has sound
        for (final VideoStream s : muxed) {
            final String ext = Engine.suffix(s.getFormat(), "mp4");
            final int h = Engine.height(s);
            choices.add(new Choice(getString(R.string.download_video, h + "p", ext),
                    s.getContent(), null, base + " (" + h + "p)." + ext, mimeFor(ext, true)));
        }
        // music: every audio quality
        for (final AudioStream a : Engine.audioStreams(info)) {
            final String ext = Engine.suffix(a.getFormat(), "m4a");
            choices.add(new Choice(getString(R.string.download_music, bitrateText(a), ext),
                    a.getContent(), null, base + " (" + bitrateText(a) + ")." + ext,
                    mimeFor(ext, false)));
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
                .setItems(labels, (dialog, which) -> startDownload(choices.get(which)))
                .show();
    }

    private void startDownload(final Choice choice) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            pendingDownload = () -> startDownload(choice);
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},
                    REQ_STORAGE);
            return;
        }
        Downloads.get(this).enqueue(entry.title, choice.fileName, choice.mime, choice.url,
                choice.audioUrl, choice.audioUrl != null, entry.thumb);
        Toast.makeText(this, R.string.download_added, Toast.LENGTH_LONG).show();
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
