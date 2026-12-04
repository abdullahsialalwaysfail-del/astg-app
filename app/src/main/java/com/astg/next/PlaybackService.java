package com.astg.next;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import androidx.annotation.Nullable;

import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.DefaultLoadControl;
import com.google.android.exoplayer2.ExoPlayer;
import com.google.android.exoplayer2.MediaItem;
import com.google.android.exoplayer2.Player;
import com.google.android.exoplayer2.audio.AudioAttributes;
import com.google.android.exoplayer2.source.DefaultMediaSourceFactory;
import com.google.android.exoplayer2.source.MediaSource;
import com.google.android.exoplayer2.source.MergingMediaSource;
import com.google.android.exoplayer2.source.ProgressiveMediaSource;
import com.google.android.exoplayer2.source.SingleSampleMediaSource;
import com.google.android.exoplayer2.ui.PlayerNotificationManager;
import com.google.android.exoplayer2.upstream.DefaultHttpDataSource;

import java.util.ArrayList;
import java.util.List;

/** Owns the player so playback keeps going in the background, with a notification. */
public class PlaybackService extends Service {
    private static final int NOTIFICATION_ID = 42;
    private static final String CHANNEL_ID = "astg_playback";

    /** Gives the activity access to this service. */
    public class LocalBinder extends Binder {
        public PlaybackService getService() {
            return PlaybackService.this;
        }
    }

    private final IBinder binder = new LocalBinder();

    private DefaultHttpDataSource.Factory http;
    private DefaultMediaSourceFactory defaultFactory;
    private ExoPlayer player;
    private PlayerNotificationManager notifications;

    private String nowUrl;
    private String nowTitle = "";
    private String nowArtist = "";
    private PendingIntent contentIntent;
    private final Handler sleepHandler = new Handler(Looper.getMainLooper());
    private final Runnable sleepTask = () -> {
        if (player != null) {
            player.pause();
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        http = new DefaultHttpDataSource.Factory()
                .setUserAgent(AstgDownloader.USER_AGENT)
                .setAllowCrossProtocolRedirects(true);
        defaultFactory = new DefaultMediaSourceFactory(http);

        player = new ExoPlayer.Builder(this)
                .setMediaSourceFactory(defaultFactory)
                .setLoadControl(new DefaultLoadControl.Builder()
                        .setBufferDurationsMs(15_000, 50_000, 1_000, 2_000)
                        .build())
                .build();
        player.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(), true);
        player.setHandleAudioBecomingNoisy(true);
        player.setWakeMode(C.WAKE_MODE_NETWORK);

        notifications = new PlayerNotificationManager.Builder(this, NOTIFICATION_ID, CHANNEL_ID)
                .setChannelNameResourceId(R.string.playback_channel)
                .setMediaDescriptionAdapter(new PlayerNotificationManager.MediaDescriptionAdapter() {
                    @Override
                    public CharSequence getCurrentContentTitle(final Player p) {
                        return nowTitle;
                    }

                    @Nullable
                    @Override
                    public PendingIntent createCurrentContentIntent(final Player p) {
                        return contentIntent;
                    }

                    @Nullable
                    @Override
                    public CharSequence getCurrentContentText(final Player p) {
                        return nowArtist;
                    }

                    @Nullable
                    @Override
                    public Bitmap getCurrentLargeIcon(final Player p,
                            final PlayerNotificationManager.BitmapCallback callback) {
                        return null;
                    }
                })
                .setNotificationListener(new PlayerNotificationManager.NotificationListener() {
                    @Override
                    public void onNotificationPosted(final int id,
                            final Notification notification, final boolean ongoing) {
                        if (ongoing) {
                            try {
                                startForeground(id, notification);
                            } catch (final RuntimeException e) {
                                // not allowed right now; the notification still shows
                            }
                        } else {
                            stopForeground(false);
                        }
                    }

                    @Override
                    public void onNotificationCancelled(final int id,
                            final boolean dismissedByUser) {
                        stopSelf();
                    }
                })
                .build();
        notifications.setSmallIcon(R.drawable.ic_headphones);
        notifications.setUseStopAction(true);
        notifications.setUseNextAction(false);
        notifications.setUsePreviousAction(false);
        notifications.setPlayer(player);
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
     * (used for higher qualities).
     */
    public void play(final String pageUrl, final String title, final String artist,
                     final PendingIntent open, final String videoUrl, final String audioUrl,
                     final long positionMs, final String subtitleUrl,
                     final String subtitleMime, final String subtitleLang) {
        nowUrl = pageUrl;
        nowTitle = title == null ? "" : title;
        nowArtist = artist == null ? "" : artist;
        contentIntent = open;

        final List<MediaSource> sources = new ArrayList<>();
        if (audioUrl == null) {
            sources.add(defaultFactory.createMediaSource(MediaItem.fromUri(videoUrl)));
        } else {
            final ProgressiveMediaSource.Factory factory = new ProgressiveMediaSource.Factory(http);
            sources.add(factory.createMediaSource(MediaItem.fromUri(videoUrl)));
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
        notifications.invalidate();
    }

    /** Pauses playback after the given minutes. 0 cancels the timer. */
    public void setSleepTimer(final int minutes) {
        sleepHandler.removeCallbacks(sleepTask);
        if (minutes > 0) {
            sleepHandler.postDelayed(sleepTask, minutes * 60_000L);
        }
    }

    @Override
    public int onStartCommand(final Intent intent, final int flags, final int startId) {
        return START_NOT_STICKY;
    }

    @Nullable
    @Override
    public IBinder onBind(final Intent intent) {
        return binder;
    }

    @Override
    public void onTaskRemoved(final Intent rootIntent) {
        super.onTaskRemoved(rootIntent);
        if (!player.isPlaying()) {
            stopSelf();
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        sleepHandler.removeCallbacks(sleepTask);
        notifications.setPlayer(null);
        player.release();
    }
}
