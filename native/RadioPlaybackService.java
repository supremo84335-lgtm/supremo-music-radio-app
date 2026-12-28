package __PACKAGE__;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.text.TextUtils;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;

public class RadioPlaybackService extends Service {
    public static final String ACTION_PLAY = "com.supremomusic.radio.PLAY";
    public static final String ACTION_PAUSE = "com.supremomusic.radio.PAUSE";
    public static final String ACTION_TOGGLE = "com.supremomusic.radio.TOGGLE";
    public static final String ACTION_STOP = "com.supremomusic.radio.STOP";
    public static final String ACTION_VOLUME = "com.supremomusic.radio.VOLUME";
    public static final String ACTION_METADATA = "com.supremomusic.radio.METADATA";
    public static final String ACTION_SLEEP = "com.supremomusic.radio.SLEEP";
    public static final String ACTION_QUERY_STATE = "com.supremomusic.radio.QUERY_STATE";
    public static final String ACTION_STATE = "com.supremomusic.radio.STATE";

    public static final String EXTRA_URL = "stream_url";
    public static final String EXTRA_VOLUME = "volume";
    public static final String EXTRA_TITLE = "track_title";
    public static final String EXTRA_ARTIST = "track_artist";
    public static final String EXTRA_SLEEP_MINUTES = "sleep_minutes";
    public static final String EXTRA_STATE = "playback_state";
    public static final String EXTRA_MESSAGE = "playback_message";

    private static final String DEFAULT_STREAM_URL =
            "https://a12.asurahosting.com/listen/supremo-music_radio/radio.mp3";
    private static final String CHANNEL_ID = "supremo_radio_playback_v1";
    private static final int NOTIFICATION_ID = 4101;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private ExoPlayer player;
    private String streamUrl = DEFAULT_STREAM_URL;
    private String notificationTitle = "Supremo-Music Radio";
    private String notificationSubtitle = "LIVE • 192 KBPS";
    private boolean playRequested = false;
    private boolean foregroundStarted = false;
    private int retryAttempt = 0;
    private float volume = 0.9f;
    private Runnable reconnectRunnable;
    private Runnable bufferingWatchdogRunnable;
    private Runnable sleepRunnable;

    private final long[] retryDelaysMs = new long[]{2000L, 4000L, 8000L, 16000L, 30000L, 60000L};

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannel();
        volume = getSharedPreferences("radio_settings", MODE_PRIVATE).getFloat("volume", 0.9f);
    }

    private void initializePlayer() {
        DefaultLoadControl loadControl = new DefaultLoadControl.Builder()
                // A slightly larger buffer helps absorb short mobile-network fluctuations.
                .setBufferDurationsMs(30000, 90000, 5000, 10000)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build();

        player = new ExoPlayer.Builder(this)
                .setLoadControl(loadControl)
                .build();

        AudioAttributes audioAttributes = new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build();
        player.setAudioAttributes(audioAttributes, true);
        player.setHandleAudioBecomingNoisy(true);
        player.setWakeMode(C.WAKE_MODE_NETWORK);
        player.setVolume(volume);

        player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int playbackState) {
                if (!playRequested) return;

                if (playbackState == Player.STATE_BUFFERING) {
                    notificationSubtitle = "Se conectează / se încarcă streamul...";
                    broadcastState("buffering", notificationSubtitle);
                    updateNotification(true);
                    scheduleBufferingWatchdog();
                } else if (playbackState == Player.STATE_READY) {
                    cancelBufferingWatchdog();
                    if (player.getPlayWhenReady()) {
                        notificationSubtitle = "LIVE • 192 KBPS";
                        updateNotification(true);
                    }
                }
            }

            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                if (isPlaying) {
                    cancelBufferingWatchdog();
                    retryAttempt = 0;
                    notificationSubtitle = "LIVE • 192 KBPS";
                    broadcastState("playing", "În direct • Supremo-Music Radio");
                    updateNotification(true);
                } else if (!playRequested) {
                    broadcastState("paused", "Oprit • Apasă Play pentru reluare");
                    updateNotification(false);
                }
            }

            @Override
            public void onPlayerError(PlaybackException error) {
                cancelBufferingWatchdog();
                if (!playRequested) return;
                scheduleReconnect();
            }
        });
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
            playRequested = true;
            startAsForeground();
            startPlayback();
            return START_STICKY;
        }

        String action = intent.getAction();

        if (ACTION_PLAY.equals(action)) {
            String requestedUrl = intent.getStringExtra(EXTRA_URL);
            if (!TextUtils.isEmpty(requestedUrl) && requestedUrl.startsWith("https://")) {
                streamUrl = requestedUrl;
            }
            playRequested = true;
            retryAttempt = 0;
            cancelReconnect();
            notificationSubtitle = "Se conectează...";
            startAsForeground();
            broadcastState("connecting", "Se conectează la radio...");
            startPlayback();

        } else if (ACTION_TOGGLE.equals(action)) {
            if (playRequested && player != null && player.getPlayWhenReady()) {
                pausePlayback();
            } else {
                playRequested = true;
                retryAttempt = 0;
                cancelReconnect();
                notificationSubtitle = "Se conectează...";
                startAsForeground();
                broadcastState("connecting", "Se reconectează la radio...");
                startPlayback();
            }

        } else if (ACTION_PAUSE.equals(action)) {
            pausePlayback();

        } else if (ACTION_STOP.equals(action)) {
            playRequested = false;
            cancelReconnect();
            if (player != null) {
                player.stop();
                player.clearMediaItems();
            }
            broadcastState("paused", "Oprit • Apasă Play pentru reluare");
            cancelSleepTimer();
            stopForegroundCompat(true);
            stopSelf();

        } else if (ACTION_VOLUME.equals(action)) {
            volume = Math.max(0.0f, Math.min(1.0f, intent.getFloatExtra(EXTRA_VOLUME, volume)));
            getSharedPreferences("radio_settings", MODE_PRIVATE).edit().putFloat("volume", volume).apply();
            if (player != null) player.setVolume(volume);

        } else if (ACTION_METADATA.equals(action)) {
            String title = intent.getStringExtra(EXTRA_TITLE);
            String artist = intent.getStringExtra(EXTRA_ARTIST);
            if (!TextUtils.isEmpty(title)) notificationTitle = title;
            if (!TextUtils.isEmpty(artist)) notificationSubtitle = artist;
            if (playRequested) updateNotification(true);

        } else if (ACTION_QUERY_STATE.equals(action)) {
            if (playRequested && player != null && player.getPlayWhenReady()) {
                if (player.isPlaying()) {
                    broadcastState("playing", "În direct • Supremo-Music Radio");
                } else {
                    broadcastState("buffering", "Se conectează / se încarcă streamul...");
                }
            } else {
                broadcastState("paused", "Oprit • Apasă Play");
            }

        } else if (ACTION_SLEEP.equals(action)) {
            int minutes = Math.max(0, intent.getIntExtra(EXTRA_SLEEP_MINUTES, 0));
            cancelSleepTimer();
            if (minutes > 0) {
                sleepRunnable = () -> {
                    sleepRunnable = null;
                    if (playRequested) {
                        pausePlayback();
                        broadcastState("paused", "Oprit automat (Sleep Timer)");
                    } else {
                        stopSelf();
                    }
                };
                mainHandler.postDelayed(sleepRunnable, minutes * 60L * 1000L);
            }
        }

        if (!playRequested && player == null && sleepRunnable == null) {
            stopSelf(startId);
        }
        return playRequested ? START_STICKY : START_NOT_STICKY;
    }

    private void startPlayback() {
        cancelBufferingWatchdog();
        if (player == null) initializePlayer();
        try {
            player.setVolume(volume);
            player.setMediaItem(MediaItem.fromUri(streamUrl));
            player.prepare();
            player.play();
        } catch (RuntimeException error) {
            scheduleReconnect();
        }
    }

    private void pausePlayback() {
        playRequested = false;
        cancelReconnect();
        cancelBufferingWatchdog();
        cancelSleepTimer();
        if (player != null) player.pause();
        notificationSubtitle = "Oprit • Apasă Play pentru reluare";
        broadcastState("paused", notificationSubtitle);
        updateNotification(false);
        stopForegroundCompat(false);
    }

    private void scheduleReconnect() {
        if (!playRequested || reconnectRunnable != null) return;
        int index = Math.min(retryAttempt, retryDelaysMs.length - 1);
        long delay = retryDelaysMs[index];
        retryAttempt++;
        notificationSubtitle = "Conexiune întreruptă • reconectare...";
        broadcastState("buffering", "Conexiune întreruptă. Reconectare automată...");
        updateNotification(true);

        reconnectRunnable = () -> {
            reconnectRunnable = null;
            if (playRequested) startPlayback();
        };
        mainHandler.postDelayed(reconnectRunnable, delay);
    }

    private void cancelReconnect() {
        if (reconnectRunnable != null) {
            mainHandler.removeCallbacks(reconnectRunnable);
            reconnectRunnable = null;
        }
    }

    private void scheduleBufferingWatchdog() {
        cancelBufferingWatchdog();
        bufferingWatchdogRunnable = () -> {
            bufferingWatchdogRunnable = null;
            if (!playRequested || player == null) return;
            if (player.getPlaybackState() == Player.STATE_BUFFERING) {
                // A live stream can stall without immediately reporting an I/O error.
                // Reset the player after 30 seconds, then let the normal backoff reconnect it.
                player.stop();
                player.clearMediaItems();
                scheduleReconnect();
            }
        };
        mainHandler.postDelayed(bufferingWatchdogRunnable, 30000L);
    }

    private void cancelBufferingWatchdog() {
        if (bufferingWatchdogRunnable != null) {
            mainHandler.removeCallbacks(bufferingWatchdogRunnable);
            bufferingWatchdogRunnable = null;
        }
    }

    private void cancelSleepTimer() {
        if (sleepRunnable != null) {
            mainHandler.removeCallbacks(sleepRunnable);
            sleepRunnable = null;
        }
    }

    private void startAsForeground() {
        Notification notification = buildNotification(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
        foregroundStarted = true;
    }

    private void stopForegroundCompat(boolean removeNotification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(removeNotification ? STOP_FOREGROUND_REMOVE : STOP_FOREGROUND_DETACH);
        } else {
            //noinspection deprecation
            stopForeground(removeNotification);
        }
        foregroundStarted = false;
    }

    private void updateNotification(boolean playingOrConnecting) {
        Notification notification = buildNotification(playingOrConnecting);
        if (playingOrConnecting && !foregroundStarted) {
            startAsForeground();
            return;
        }
        NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification);
    }

    private int pendingIntentFlags() {
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return flags;
    }

    private Notification buildNotification(boolean playingOrConnecting) {
        Intent openIntent = getPackageManager().getLaunchIntentForPackage(getPackageName());
        PendingIntent openPendingIntent = null;
        if (openIntent != null) {
            openIntent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            openPendingIntent = PendingIntent.getActivity(
                    this, 1, openIntent,
                    pendingIntentFlags()
            );
        }

        Intent toggleIntent = new Intent(this, RadioPlaybackService.class).setAction(ACTION_TOGGLE);
        PendingIntent togglePendingIntent;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            togglePendingIntent = PendingIntent.getForegroundService(
                    this, 2, toggleIntent,
                    pendingIntentFlags()
            );
        } else {
            togglePendingIntent = PendingIntent.getService(
                    this, 2, toggleIntent,
                    pendingIntentFlags()
            );
        }

        String actionText = playingOrConnecting ? "Pauză" : "Redare";
        int actionIcon = playingOrConnecting ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play;

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(notificationTitle)
                .setContentText(notificationSubtitle)
                .setSubText("SUPREMO-MUSIC • LIVE")
                .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setOnlyAlertOnce(true)
                .setOngoing(playingOrConnecting)
                .setAutoCancel(false)
                .addAction(actionIcon, actionText, togglePendingIntent)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(notificationSubtitle));

        if (openPendingIntent != null) builder.setContentIntent(openPendingIntent);
        return builder.build();
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Supremo-Music Radio",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("Redare radio în fundal și controale Play/Pause");
            channel.setSound(null, null);
            channel.enableVibration(false);
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.createNotificationChannel(channel);
        }
    }

    private void broadcastState(String state, String message) {
        Intent intent = new Intent(ACTION_STATE);
        intent.setPackage(getPackageName());
        intent.putExtra(EXTRA_STATE, state);
        intent.putExtra(EXTRA_MESSAGE, message);
        sendBroadcast(intent);
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        // Do not stop a foreground radio stream when the user dismisses the app screen.
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        cancelReconnect();
        cancelBufferingWatchdog();
        cancelSleepTimer();
        if (player != null) {
            player.release();
            player = null;
        }
        foregroundStarted = false;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
