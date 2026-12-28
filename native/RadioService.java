package com.supremomusic.radio;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import androidx.media3.common.*;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.session.MediaSession;
import androidx.media3.session.MediaSessionService;

public class RadioService extends MediaSessionService {
    static final String URL = "https://a12.asurahosting.com/listen/supremo-music_radio/radio.mp3";
    private ExoPlayer player;
    private MediaSession session;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable reconnect = () -> {
        if (!player.getPlayWhenReady()) return;
        player.setMediaItem(item("Supremo-Music Radio", "LIVE"));
        player.prepare();
    };
    private final Runnable sleep = () -> player.pause();

    static MediaItem item(String title, String artist) {
        return new MediaItem.Builder().setMediaId("live").setUri(URL)
            .setMediaMetadata(new MediaMetadata.Builder().setTitle(title).setArtist(artist).build())
            .build();
    }

    private void retry(long ms) {
        handler.removeCallbacks(reconnect);
        handler.postDelayed(reconnect, ms);
    }

    @Override public void onCreate() {
        super.onCreate();
        player = new ExoPlayer.Builder(this)
            .setLoadControl(new androidx.media3.exoplayer.DefaultLoadControl.Builder()
                .setBufferDurationsMs(30000, 60000, 5000, 10000).build())
            .setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build();
        player.addListener(new Player.Listener() {
            @Override public void onPlayerError(PlaybackException e) { retry(3000); }
            @Override public void onPlaybackStateChanged(int state) {
                handler.removeCallbacks(reconnect);
                if (state == Player.STATE_ENDED) retry(2000);
                if (state == Player.STATE_BUFFERING) retry(20000);
            }
            @Override public void onPlayWhenReadyChanged(boolean play, int reason) {
                if (!play) handler.removeCallbacks(reconnect);
            }
        });
        PendingIntent open = PendingIntent.getActivity(this, 0,
            new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        session = new MediaSession.Builder(this, player).setSessionActivity(open)
            .setCallback(new MediaSession.Callback() {
                @Override public MediaSession.ConnectionResult onConnect(MediaSession s, MediaSession.ControllerInfo c) {
                    return new MediaSession.ConnectionResult.AcceptedResultBuilder(s)
                        .setAvailableSessionCommands(MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                            .add(new androidx.media3.session.SessionCommand("sleep", Bundle.EMPTY)).build())
                        .build();
                }
                @Override public com.google.common.util.concurrent.ListenableFuture<androidx.media3.session.SessionResult> onCustomCommand(
                        MediaSession s, MediaSession.ControllerInfo c, androidx.media3.session.SessionCommand cmd, Bundle args) {
                    handler.removeCallbacks(sleep);
                    int min = args.getInt("min");
                    if (min > 0) handler.postDelayed(sleep, min * 60000L);
                    return com.google.common.util.concurrent.Futures.immediateFuture(
                        new androidx.media3.session.SessionResult(androidx.media3.session.SessionResult.RESULT_SUCCESS));
                }
                @Override public com.google.common.util.concurrent.ListenableFuture<java.util.List<MediaItem>> onAddMediaItems(
                        MediaSession s, MediaSession.ControllerInfo c, java.util.List<MediaItem> items) {
                    java.util.List<MediaItem> out = new java.util.ArrayList<>();
                    for (MediaItem i : items) out.add(i.buildUpon().setUri(URL).build());
                    return com.google.common.util.concurrent.Futures.immediateFuture(out);
                }
            }).build();
    }

    @Override public MediaSession onGetSession(MediaSession.ControllerInfo c) { return session; }

    @Override public void onTaskRemoved(Intent intent) {
        if (!player.getPlayWhenReady()) stopSelf();
    }

    @Override public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        session.release();
        player.release();
        super.onDestroy();
    }
}
