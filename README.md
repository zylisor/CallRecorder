# Call Recorder

A personal Android call recorder. Not for the Play Store. No cloud, no account, no analytics.
All recordings stay on your phone.

The app records calls automatically, shows them in a list with the caller's name, and plays them
inside the app. It has a dark and a white theme, six accent colours, favourites, search, sharing,
auto-delete, and an optional folder where a copy of every recording is saved.

Legal note: recording a call without the other person's consent is illegal in some places.
This app is for your own personal use. You are responsible for following your local law.

## Download and install

1. Open the [Releases page](https://github.com/zylisor/CallRecorder/releases).
2. Download the newest `CallRecorder-<version>.apk`.
3. Copy it to your phone and open it with the Files app. If Android asks, allow
   "Install unknown apps" for that app.
4. If Play Protect warns about an unknown app, tap "More details" > "Install anyway".
   It is your own app.
5. Open "Call Recorder" and follow the Setup screen.

To update: download the newest APK and install it over the old app. Your recordings and settings
are kept. The build is signed with a release key that CI supplies (base64 secret
`RELEASE_KEYSTORE_B64`), so new APKs install over old ones.

The app also checks GitHub for a newer release when it starts, and Settings > Updates has a
"Check for updates" row. A newer release shows the popup "New version available" with the release
notes and two buttons: "Update now" and "Cancel". The popup shows again at the next app start
while the new version is still there.

## Recording methods

Android 10 and newer do not let normal apps record the other side of a call directly. The app has
several methods, and Auto picks the best one that works:

- Method A (accessibility) and B (microphone): record from the microphone. On many phones the
  other person is audible only if the speakerphone is on, so the app can switch it on itself.
  Whether the other person is clear depends on your phone and ROM. Test it.
- Method D (Shizuku): records the phone's internal call audio, both voices, without the loud
  speaker. It needs the Shizuku app running.
- Method E (in-app ADB): the same internal call audio without the Shizuku app. The app pairs with
  this phone's own adb daemon through Developer options > Wireless debugging, keeps its own adb
  key in app storage, and talks to 127.0.0.1 only. Nothing leaves the phone.

In Auto, the app tries Shizuku first, then the in-app ADB connection, then the microphone methods,
so a call is never lost because one method is down.

When method E is on, the notification center shows an "ADB connection" notification. It asks for
the pairing port and the pairing code, then the connect port, and says "Connected successfully"
when linked. You can disconnect or close it from there. After a phone restart, wireless debugging
must be turned on again, and the connect port changes.

## Permissions

- Microphone: to record calls.
- Phone state and call log: to know when a call starts and ends, and to cut the ring time off
  outgoing calls.
- Contacts: to show the caller's name.
- Notifications: to show the recording and ADB status.
- Battery optimization exemption: so Android does not stop the recorder.
- Accessibility service: Android only lets an app record call audio when its accessibility service
  is on. The service does not read the screen.
- Internet: Android requires it for any socket. Method E uses it only for this phone's own adb
  daemon on 127.0.0.1. The app sends nothing off the device, except the version check that reads
  this repository's public release list.

After a phone restart, open the app once. Android 12 and newer block starting a microphone service
from the background.

## Build and release

GitHub Actions builds a release only from a version tag `v<version>`. The tag must match
`versionName` in `app/build.gradle.kts`. The workflow runs the tests, builds the release APK, checks
that it is signed with the release key and not debuggable, then publishes it with a `SHA256SUMS`
file and short notes. A release that already exists is never overwritten. The workflow keeps the
newest 5 releases and deletes older ones.

To build locally, you need JDK 17 and the release key (never commit it):

    ./gradlew assembleRelease

Without the release key and its passwords a release build fails. It never falls back to the debug
key. The update check in the app verifies the release signing certificate before any download is
installed.

## Folder structure

    CallRecorder/
      .github/workflows/build.yml, .github/dependabot.yml
      gradlew, gradlew.bat, gradle/wrapper/      (Gradle 8.9 wrapper)
      build.gradle.kts, settings.gradle.kts, gradle.properties, .gitignore
      app/gradle.lockfile                        (locked dependency versions)
      README.md, CHANGELOG.md
      app/build.gradle.kts
      app/src/main/AndroidManifest.xml
      app/src/main/java/com/sakib/callrecorder/   (all Kotlin files)
      app/src/main/res/                            (icons, strings, xml configs)

See [CHANGELOG.md](CHANGELOG.md) for the changes in each version.
