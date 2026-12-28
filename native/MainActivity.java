package __PACKAGE__;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.webkit.JavascriptInterface;

import androidx.core.content.ContextCompat;

import com.getcapacitor.BridgeActivity;

import org.json.JSONObject;

public class MainActivity extends BridgeActivity {
    private static final int NOTIFICATION_PERMISSION_REQUEST = 7001;
    private BroadcastReceiver playbackReceiver;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (getBridge() != null && getBridge().getWebView() != null) {
            getBridge().getWebView().addJavascriptInterface(new RadioBridge(this), "AndroidRadio");
        }

        playbackReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (!RadioPlaybackService.ACTION_STATE.equals(intent.getAction())) return;
                String state = intent.getStringExtra(RadioPlaybackService.EXTRA_STATE);
                String message = intent.getStringExtra(RadioPlaybackService.EXTRA_MESSAGE);
                if (getBridge() == null || getBridge().getWebView() == null) return;
                String js = "window.onNativeRadioState && window.onNativeRadioState(" +
                        JSONObject.quote(state == null ? "idle" : state) + "," +
                        JSONObject.quote(message == null ? "" : message) + ");";
                runOnUiThread(() -> {
                    if (getBridge() != null && getBridge().getWebView() != null) {
                        getBridge().getWebView().evaluateJavascript(js, null);
                    }
                });
            }
        };

        IntentFilter filter = new IntentFilter(RadioPlaybackService.ACTION_STATE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(playbackReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(playbackReceiver, filter);
        }
    }

    @Override
    protected void onDestroy() {
        if (playbackReceiver != null) {
            try {
                unregisterReceiver(playbackReceiver);
            } catch (IllegalArgumentException ignored) {
            }
            playbackReceiver = null;
        }
        super.onDestroy();
    }

    private void askNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIFICATION_PERMISSION_REQUEST);
        }
    }

    public class RadioBridge {
        private final Context context;

        RadioBridge(Context context) {
            this.context = context.getApplicationContext();
        }

        @JavascriptInterface
        public void play(String url) {
            runOnUiThread(() -> askNotificationPermissionIfNeeded());
            Intent intent = new Intent(context, RadioPlaybackService.class)
                    .setAction(RadioPlaybackService.ACTION_PLAY)
                    .putExtra(RadioPlaybackService.EXTRA_URL, url);
            ContextCompat.startForegroundService(context, intent);
        }

        @JavascriptInterface
        public void pause() {
            Intent intent = new Intent(context, RadioPlaybackService.class)
                    .setAction(RadioPlaybackService.ACTION_PAUSE);
            context.startService(intent);
        }

        @JavascriptInterface
        public void stop() {
            Intent intent = new Intent(context, RadioPlaybackService.class)
                    .setAction(RadioPlaybackService.ACTION_STOP);
            context.startService(intent);
        }

        @JavascriptInterface
        public float getVolume() {
            return context.getSharedPreferences("radio_settings", Context.MODE_PRIVATE)
                    .getFloat("volume", 0.9f);
        }

        @JavascriptInterface
        public void queryState() {
            Intent intent = new Intent(context, RadioPlaybackService.class)
                    .setAction(RadioPlaybackService.ACTION_QUERY_STATE);
            context.startService(intent);
        }

        @JavascriptInterface
        public void setVolume(float volume) {
            Intent intent = new Intent(context, RadioPlaybackService.class)
                    .setAction(RadioPlaybackService.ACTION_VOLUME)
                    .putExtra(RadioPlaybackService.EXTRA_VOLUME, volume);
            context.startService(intent);
        }

        @JavascriptInterface
        public void setSleepTimer(int minutes) {
            Intent intent = new Intent(context, RadioPlaybackService.class)
                    .setAction(RadioPlaybackService.ACTION_SLEEP)
                    .putExtra(RadioPlaybackService.EXTRA_SLEEP_MINUTES, Math.max(0, minutes));
            context.startService(intent);
        }

        @JavascriptInterface
        public void updateMetadata(String title, String artist) {
            Intent intent = new Intent(context, RadioPlaybackService.class)
                    .setAction(RadioPlaybackService.ACTION_METADATA)
                    .putExtra(RadioPlaybackService.EXTRA_TITLE, title)
                    .putExtra(RadioPlaybackService.EXTRA_ARTIST, artist);
            context.startService(intent);
        }
    }
}
