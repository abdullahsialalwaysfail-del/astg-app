package com.astg.next;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.MergingMediaSource;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import org.schabi.newpipe.extractor.stream.AudioStream;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.VideoStream;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Shorts: a vertical swipe feed of short videos, one playing at a time. */
@OptIn(markerClass = UnstableApi.class)
public class ShortsActivity extends AppCompatActivity {
    private static final String[] QUERIES = {"#shorts", "shorts funny", "shorts music",
            "shorts trending", "shorts cricket", "shorts cooking", "shorts science",
            "shorts motivation", "shorts football", "shorts cars"};
    private static final int MAX_HEIGHT = 480;

    private final ExecutorService io = Executors.newFixedThreadPool(2);
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Set<String> known = new HashSet<>();

    private ViewPager2 pager;
    private ShortsAdapter adapter;
    private View loadingView;
    private TextView messageView;

    private ExoPlayer player;
    private DefaultHttpDataSource.Factory http;
    private ShortsAdapter.Holder attached;

    private Engine.Pager feedPager;
    private int queryIndex;
    private int emptyRounds;
    private boolean loadingFeed;
    private int current = -1;
    private int token;
    private boolean muted;

    private final Player.Listener playerListener = new Player.Listener() {
        @Override
        public void onRenderedFirstFrame() {
            if (attached != null) {
                attached.thumb.setVisibility(View.GONE);
            }
        }
    };

    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_shorts);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        final WindowInsetsControllerCompat controller =
                new WindowInsetsControllerCompat(getWindow(), getWindow().getDecorView());
        controller.hide(WindowInsetsCompat.Type.systemBars());
        controller.setSystemBarsBehavior(
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);

        http = new DefaultHttpDataSource.Factory()
                .setUserAgent(AstgDownloader.USER_AGENT)
                .setAllowCrossProtocolRedirects(true);

        pager = findViewById(R.id.shortsPager);
        loadingView = findViewById(R.id.shortsLoading);
        messageView = findViewById(R.id.shortsMessage);
        ((ImageButton) findViewById(R.id.shortsClose)).setOnClickListener(v -> finish());

        adapter = new ShortsAdapter(new ShortsAdapter.Actions() {
            @Override
            public void onTap() {
                if (player != null) {
                    if (player.isPlaying()) {
                        player.pause();
                    } else {
                        player.play();
                    }
                }
            }

            @Override
            public void onSave(final VideoEntry entry) {
                Library.toggleSaved(ShortsActivity.this, entry);
                Toast.makeText(ShortsActivity.this, R.string.shorts_saved,
                        Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onShare(final VideoEntry entry) {
                final Intent send = new Intent(Intent.ACTION_SEND);
                send.setType("text/plain");
                send.putExtra(Intent.EXTRA_TEXT, entry.title + "\n" + entry.url);
                startActivity(Intent.createChooser(send, getString(R.string.share)));
            }

            @Override
            public void onMute() {
                muted = !muted;
                adapter.setMuted(muted);
                if (player != null) {
                    player.setVolume(muted ? 0f : 1f);
                }
                adapter.notifyItemChanged(Math.max(0, current));
            }
        });
        pager.setAdapter(adapter);
        pager.setOffscreenPageLimit(1);
        pager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(final int position) {
                current = position;
                playCurrent();
            }
        });

        loadFeed();
    }

    // ---------- feed ----------

    private void loadFeed() {
        if (loadingFeed) {
            return;
        }
        loadingFeed = true;
        io.execute(() -> {
            try {
                List<VideoEntry> more;
                if (feedPager != null && feedPager.hasMore()) {
                    more = feedPager.loadMore();
                } else {
                    final Engine.Paged page = Engine.shortsPaged(QUERIES[queryIndex++ % QUERIES.length]);
                    feedPager = page.pager;
                    more = page.items;
                }
                final List<VideoEntry> fresh = new ArrayList<>();
                for (final VideoEntry e : more) {
                    if (known.add(e.url)) {
                        fresh.add(e);
                    }
                }
                ui.post(() -> onFeed(fresh, null));
            } catch (final Exception e) {
                ui.post(() -> onFeed(new ArrayList<>(), e));
            }
        });
    }

    private void onFeed(final List<VideoEntry> fresh, final Exception error) {
        loadingFeed = false;
        if (isDestroyed()) {
            return;
        }
        if (!fresh.isEmpty()) {
            emptyRounds = 0;
            final boolean first = adapter.getItemCount() == 0;
            adapter.addAll(fresh);
            loadingView.setVisibility(View.GONE);
            if (first) {
                pager.post(() -> {
                    current = 0;
                    playCurrent();
                });
            }
            return;
        }
        emptyRounds++;
        if (error == null && emptyRounds < QUERIES.length) {
            loadFeed(); // that search had no shorts: try the next topic
            return;
        }
        loadingView.setVisibility(View.GONE);
        if (adapter.getItemCount() == 0) {
            messageView.setText(error == null ? getString(R.string.shorts_empty)
                    : getString(R.string.error_prefix, String.valueOf(error.getMessage())));
            messageView.setVisibility(View.VISIBLE);
        }
    }

    // ---------- playing ----------

    private void createPlayer() {
        player = new ExoPlayer.Builder(this)
                .setLoadControl(new DefaultLoadControl.Builder()
                        .setBufferDurationsMs(5_000, 20_000, 500, 1_500).build())
                .build();
        player.setRepeatMode(Player.REPEAT_MODE_ONE);
        player.setVolume(muted ? 0f : 1f);
        player.addListener(playerListener);
    }

    private void playCurrent() {
        if (current < 0 || current >= adapter.getItemCount()) {
            return;
        }
        if (player == null) {
            createPlayer();
        }
        final int position = current;
        final int myToken = ++token;
        player.pause();
        attach(position, 0);

        final VideoEntry entry = adapter.get(position);
        io.execute(() -> {
            try {
                final MediaSource source = buildSource(Engine.load(entry.url));
                ui.post(() -> {
                    if (myToken != token || player == null) {
                        return;
                    }
                    if (source == null) {
                        Toast.makeText(this, R.string.no_streams, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    player.setMediaSource(source);
                    player.prepare();
                    player.setPlayWhenReady(true);
                });
            } catch (final Exception e) {
                ui.post(() -> {
                    if (myToken == token) {
                        Toast.makeText(this, String.valueOf(e.getMessage()),
                                Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });

        final List<VideoEntry> all = adapter.items();
        Engine.prefetch(new ArrayList<>(all.subList(position + 1,
                Math.min(all.size(), position + 3))), 2);
        if (position >= all.size() - 3) {
            loadFeed();
        }
    }

    /** Puts the player into the view of the page that is on screen. */
    private void attach(final int position, final int attempt) {
        final RecyclerView inner = (RecyclerView) pager.getChildAt(0);
        final RecyclerView.ViewHolder holder = inner == null ? null
                : inner.findViewHolderForAdapterPosition(position);
        if (!(holder instanceof ShortsAdapter.Holder)) {
            if (attempt < 5) {
                pager.postDelayed(() -> attach(position, attempt + 1), 60);
            }
            return;
        }
        final ShortsAdapter.Holder h = (ShortsAdapter.Holder) holder;
        if (attached != null && attached != h) {
            attached.playerView.setPlayer(null);
            attached.thumb.setVisibility(View.VISIBLE);
        }
        h.thumb.setVisibility(View.VISIBLE);
        h.playerView.setPlayer(player);
        attached = h;
    }

    private MediaSource buildSource(final StreamInfo info) {
        final DefaultMediaSourceFactory factory = new DefaultMediaSourceFactory(http);
        final List<VideoStream> muxed = Engine.muxed(info);
        for (final VideoStream s : muxed) {
            if (Engine.height(s) <= MAX_HEIGHT) {
                return factory.createMediaSource(MediaItem.fromUri(s.getContent()));
            }
        }
        final AudioStream audio = Engine.bestAudio(info);
        if (audio != null) {
            for (final VideoStream s : Engine.videoOnlyMp4(info)) {
                if (Engine.height(s) <= MAX_HEIGHT) {
                    final ProgressiveMediaSource.Factory pf = new ProgressiveMediaSource.Factory(http);
                    return new MergingMediaSource(
                            pf.createMediaSource(MediaItem.fromUri(s.getContent())),
                            pf.createMediaSource(MediaItem.fromUri(audio.getContent())));
                }
            }
        }
        if (!muxed.isEmpty()) {
            return factory.createMediaSource(
                    MediaItem.fromUri(muxed.get(muxed.size() - 1).getContent()));
        }
        final String hls = info.getHlsUrl();
        if (hls != null && !hls.isEmpty()) {
            return factory.createMediaSource(MediaItem.fromUri(hls));
        }
        return null;
    }

    // ---------- lifecycle ----------

    @Override
    protected void onStart() {
        super.onStart();
        if (current >= 0 && adapter.getItemCount() > 0) {
            playCurrent();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        token++;
        if (attached != null) {
            attached.playerView.setPlayer(null);
            attached.thumb.setVisibility(View.VISIBLE);
            attached = null;
        }
        if (player != null) {
            player.removeListener(playerListener);
            player.release();
            player = null;
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        io.shutdownNow();
    }
}
