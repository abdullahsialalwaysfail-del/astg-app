package com.astg.next;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.widget.ProgressBar;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.google.android.exoplayer2.ExoPlayer;
import com.google.android.exoplayer2.MediaItem;
import com.google.android.exoplayer2.PlaybackException;
import com.google.android.exoplayer2.Player;
import com.google.android.exoplayer2.source.DefaultMediaSourceFactory;
import com.google.android.exoplayer2.ui.StyledPlayerView;
import com.google.android.exoplayer2.upstream.DefaultHttpDataSource;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Full screen landscape player. */
public class PlayerActivity extends AppCompatActivity {
    public static final String EXTRA_URL = "url";
    public static final String EXTRA_TITLE = "title";

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());

    private StyledPlayerView playerView;
    private ProgressBar progress;
    private ExoPlayer player;

    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_player);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        playerView = findViewById(R.id.playerView);
        progress = findViewById(R.id.playerProgress);

        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        final WindowInsetsControllerCompat controller =
                new WindowInsetsControllerCompat(getWindow(), playerView);
        controller.hide(WindowInsetsCompat.Type.systemBars());
        controller.setSystemBarsBehavior(
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);

        final String videoUrl = getIntent().getStringExtra(EXTRA_URL);
        io.execute(() -> {
            try {
                final String playable = Engine.resolvePlayableUrl(videoUrl);
                ui.post(() -> startPlayback(playable));
            } catch (final Exception e) {
                ui.post(() -> {
                    progress.setVisibility(View.GONE);
                    Toast.makeText(this, String.valueOf(e.getMessage()), Toast.LENGTH_LONG)
                            .show();
                });
            }
        });
    }

    private void startPlayback(final String url) {
        if (isDestroyed()) {
            return;
        }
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
            public void onPlayerError(final PlaybackException error) {
                progress.setVisibility(View.GONE);
                Toast.makeText(PlayerActivity.this, String.valueOf(error.getMessage()),
                        Toast.LENGTH_LONG).show();
            }
        });
        playerView.setPlayer(player);
        player.setMediaItem(MediaItem.fromUri(url));
        player.prepare();
        player.setPlayWhenReady(true);
    }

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
