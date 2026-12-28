package com.supremomusic.radio;

import android.content.ComponentName;
import android.os.Build;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import androidx.media3.common.Player;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionCommand;
import androidx.media3.session.SessionToken;
import com.getcapacitor.BridgeActivity;
import com.google.common.util.concurrent.ListenableFuture;

public class MainActivity extends BridgeActivity {
    private ListenableFuture<MediaController> future;
    private MediaController radio;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        final android.content.SharedPreferences log = getSharedPreferences("diag", MODE_PRIVATE);
        final Thread.UncaughtExceptionHandler old = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            log.edit().putString("crash", android.util.Log.getStackTraceString(e)).commit();
            if (old != null) old.uncaughtException(t, e);
        });
        String crash = log.getString("crash", null);
        if (crash != null) {
            log.edit().remove("crash").apply();
            new android.app.AlertDialog.Builder(this).setTitle("Eroare anterioara")
                .setMessage(crash.substring(0, Math.min(crash.length(), 1800)))
                .setPositiveButton("OK", null).show();
        }
        getBridge().getWebView().addJavascriptInterface(new Bridge(), "AndroidRadio");
        if (Build.VERSION.SDK_INT >= 33)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        future = new MediaController.Builder(this,
            new SessionToken(this, new ComponentName(this, RadioService.class))).buildAsync();
        future.addListener(() -> {
            try { radio = future.get(); } catch (Exception e) { return; }
            radio.addListener(new Player.Listener() {
                @Override public void onEvents(Player p, Player.Events e) { report(); }
            });
            report();
        }, getMainExecutor2());
    }

    private java.util.concurrent.Executor getMainExecutor2() {
        return androidx.core.content.ContextCompat.getMainExecutor(this);
    }

    private void report() {
        if (radio == null) return;
        String s = !radio.getPlayWhenReady() ? "paused"
            : radio.getPlaybackState() == Player.STATE_READY ? "playing" : "buffering";
        getBridge().getWebView().evaluateJavascript("window.onNativeState && window.onNativeState('" + s + "')", null);
    }

    @Override public void onDestroy() {
        MediaController.releaseFuture(future);
        super.onDestroy();
    }

    private void run(Runnable r) {
        runOnUiThread(() -> { if (radio != null) r.run(); });
    }

    public class Bridge {
        @JavascriptInterface public void play() {
            run(() -> {
                radio.setMediaItem(RadioService.item("Supremo-Music Radio", "LIVE"));
                radio.prepare();
                radio.play();
            });
        }
        @JavascriptInterface public void pause() { run(() -> radio.pause()); }
        @JavascriptInterface public void ready() { run(() -> report()); }
        @JavascriptInterface public void setVolume(float v) { run(() -> radio.setVolume(v)); }
        @JavascriptInterface public void setMeta(String title, String artist) {
            // dezactivat temporar pentru test
        }
        @JavascriptInterface public void sleep(int min) {
            run(() -> {
                Bundle b = new Bundle();
                b.putInt("min", min);
                radio.sendCustomCommand(new SessionCommand("sleep", Bundle.EMPTY), b);
            });
        }
    }
}
