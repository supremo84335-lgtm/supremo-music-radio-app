import shutil
app = 'android/app/'
for f in ('MainActivity.java', 'RadioService.java'):
    shutil.copy('native/' + f, app + 'src/main/java/com/supremomusic/radio/' + f)
m = app + 'src/main/AndroidManifest.xml'
s = open(m).read()
perms = ''.join(f'    <uses-permission android:name="android.permission.{p}" />\n'
    for p in ('WAKE_LOCK', 'FOREGROUND_SERVICE', 'FOREGROUND_SERVICE_MEDIA_PLAYBACK', 'POST_NOTIFICATIONS'))
service = '''    <service android:name=".RadioService" android:exported="true" android:foregroundServiceType="mediaPlayback">
            <intent-filter><action android:name="androidx.media3.session.MediaSessionService" /></intent-filter>
        </service>
    '''
s = s.replace('</application>', service + '</application>').replace('</manifest>', perms + '</manifest>')
open(m, 'w').write(s)
open(app + 'build.gradle', 'a').write('''
dependencies {
    implementation "androidx.media3:media3-exoplayer:1.4.1"
    implementation "androidx.media3:media3-session:1.4.1"
}
''')
