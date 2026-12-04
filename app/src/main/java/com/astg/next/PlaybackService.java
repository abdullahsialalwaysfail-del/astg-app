package com.astg.next;

import android.app.PendingIntent;
import android.content.Intent;
import android.net.Uri;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.MergingMediaSource;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;
import androidx.media3.exoplayer.source.SingleSampleMediaSource;
import androidx.media3.session.MediaSession;
import androidx.media3.session.MediaSessionService;

import java.util.ArrayList;
import java.util.List;

/**
 * Owns the player. As a Media3 session service it gives lock-screen controls,
 * a media notification and headset/Bluetooth button support, and keeps playing in the background.
 */
@OptIn(markerClass = UnstableApi.class)
public class PlaybackService extends MediaSessionService {
    private ExoPlayer player;

    /** Action used by our own activity to bind and get the player directly. */
    public static final String ACTION_LOCAL = "com.astg.next.LOCAL";

    /** Gives the activity access to this service. */
    public class LocalBinder extends Binder {
        public PlaybackService getService() {
            return PlaybackService.this;
        }
    }

    private final IBinder localBinder = new LocalBinder();
    private final Handler sleepHandler = new Handler(Looper.getMainLooper());
    private final Runnable sleepTask = () -> {
        player = new ExoPlayer.Builder(this)
        if (player != null) {
            player.pause();
        }
    };

    private DefaultHttpDataSource.Factory http;
    private DefaultMediaSourceFactory defaultFactory;
    
    private MediaSession session;
    private String nowUrl;

    @Override
    public void onCreate() {
        super.onCreate();
        http = new DefaultHttpDataSource.Factory()
                .setUserAgent(AstgDownloader.USER_AGENT)
                .setAllowCrossProtocolRedirects(true);
        defaultFactory = new DefaultMediaSourceFactory(http);

                .setMediaSourceFactory(defaultFactory)
                .setLoadControl(new DefaultLoadControl.Builder()
                        .setBufferDurationsMs(15_000, 50_000, 1_000, 2_000)
                        .build())
                .setSeekBackIncrementMs(10_000)
                .setSeekForwardIncrementMs(10_000)
                .build();
        player.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(), true);
        player.setHandleAudioBecomingNoisy(true);
        player.setWakeMode(C.WAKE_MODE_NETWORK);

        session = new MediaSession.Builder(this, player).build();
    }

    @Nullable
    @Override
    public MediaSession onGetSession(final MediaSession.ControllerInfo controllerInfo) {
        return session;
    }

    @Nullable
    @Override
    public IBinder onBind(@Nullable final Intent intent) {
        if (intent != null && ACTION_LOCAL.equals(intent.getAction())) {
            return localBinder;
        }
        return super.onBind(intent);
    }

    public ExoPlayer getPlayer() {
        return player;
    }

    @Nullable
    public String getNowUrl() {
        return nowUrl;
    }

    /**
     * Starts playing. If audioUrl is not null, videoUrl and audioUrl are merged
     * (used for higher qualities). A subtitle can be added too.
     */
    public void play(final String pageUrl, final String title, final String artist,
                     final String artworkUrl, final PendingIntent open,
                     final String videoUrl, final String audioUrl, final long positionMs,
                     final String subtitleUrl, final String subtitleMime,
                     final String subtitleLang) {
        nowUrl = pageUrl;
        session.setSessionActivity(open);

        final MediaMetadata.Builder meta = new MediaMetadata.Builder()
                .setTitle(title == null ? "" : title)
                .setArtist(artist == null ? "" : artist);
        if (artworkUrl != null) {
            meta.setArtworkUri(Uri.parse(artworkUrl));
        }
        final MediaItem mainItem = new MediaItem.Builder()
                .setUri(videoUrl)
                .setMediaMetadata(meta.build())
                .build();

        final List<MediaSource> sources = new ArrayList<>();
        if (audioUrl == null) {
            sources.add(defaultFactory.createMediaSource(mainItem));
        } else {
            final ProgressiveMediaSource.Factory factory = new ProgressiveMediaSource.Factory(http);
            sources.add(factory.createMediaSource(mainItem));
            sources.add(factory.createMediaSource(MediaItem.fromUri(audioUrl)));
        }
        if (subtitleUrl != null) {
            final MediaItem.SubtitleConfiguration subtitle =
                    new MediaItem.SubtitleConfiguration.Builder(Uri.parse(subtitleUrl))
                            .setMimeType(subtitleMime)
                            .setLanguage(subtitleLang)
                            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                            .build();
            sources.add(new SingleSampleMediaSource.Factory(http)
                    .createMediaSource(subtitle, C.TIME_UNSET));
        }
        final MediaSource source = sources.size() == 1 ? sources.get(0)
                : new MergingMediaSource(sources.toArray(new MediaSource[0]));

        player.setMediaSource(source, positionMs);
        player.prepare();
        player.setPlayWhenReady(true);
    }

    /** Pauses playback after the given minutes. 0 cancels the timer. */
    public void setSleepTimer(final int minutes) {
        sleepHandler.removeCallbacks(sleepTask);
        if (minutes > 0) {
            sleepHandler.postDelayed(sleepTask, minutes * 60_000L);
        }
    }

    @Override
    public void onTaskRemoved(@Nullable final Intent rootIntent) {
        super.onTaskRemoved(rootIntent);
        final Player p = session.getPlayer();
        if (!p.getPlayWhenReady() || p.getMediaItemCount() == 0
                || p.getPlaybackState() == Player.STATE_ENDED) {
            stopSelf();
        }
    }

    @Override
    public void onDestroy() {
        sleepHandler.removeCallbacks(sleepTask);
        session.release();
        player.release();
        super.onDestroy();
    }
}
