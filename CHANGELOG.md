# Supremo-Music Radio 1.0.1

## Android playback stability update

- Moves live radio playback out of the WebView into a native Android foreground service using AndroidX Media3 ExoPlayer.
- Keeps the stream playing when the screen is locked or the app is sent to the background.
- Adds automatic reconnect with an increasing retry delay when the stream or network fails.
- Uses a larger network buffer to reduce interruptions during short mobile-network fluctuations.
- Detects long buffering stalls and restarts the stream with the normal reconnect backoff.
- Sets Android 6.0 (API 23) as the minimum supported version, matching Media3 1.11.2.
- Adds native notification Play/Pause controls and system audio-focus handling.
- Applies the volume slider to the native player and remembers the selected volume.
- Runs the Sleep Timer in the Android service so it can still fire while the screen is locked.
- Keeps the original HTML interface, visual assets, station links and now-playing display.
- Adds bounded metadata requests so a slow now-playing API cannot hold up the interface.

The browser version continues to use the HTML audio element as a fallback. Android uses the native player.
