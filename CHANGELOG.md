# Changelog

## 1.5.11 - ADB pairing notification on Android 13+, reliable update check
- Fixed: on Android 13 and newer (for example Android 15) the "ADB connection" notification did
  not show, so the pairing steps were missing. The app now asks for the notification permission
  when you turn on in-app ADB (method E). If notifications are still blocked, Settings and the
  ADB screen show a warning with an "Allow notifications" button.
- Fixed: "Check for updates" often said "Could not check. Check the internet and try again." even
  with a good internet connection. The update check now retries a few times with a fresh
  connection and longer timeouts, then uses the public GitHub release page if the GitHub API is
  slow or refuses. The APK download also retries.

## 1.5.10 - safer updates and release pipeline
- An update is checked before it is installed: it must be signed with the release key, be this app,
  and be a newer version. If not, the update stops and a message is shown.
- Update files are only taken from GitHub over HTTPS.
- Release builds now fail if the signing key is not set, instead of falling back to the debug key.

## 1.5.8 - new version popup at app start
- When a new version is on GitHub, the popup "New version available" shows each time the app is
  opened. Buttons: "Update now" and "Cancel". Cancel does not hide it forever.

## 1.5.7 - no app lock, first recording ready to play
- Removed the app lock: no PIN, no lock screen. The app opens straight to the list.
- The newest recording is picked for the small player by default. The small player shows it, and one
  tap on play starts it.

## 1.5.6 - audit fixes
- Fixed: starting a call in method E (in-app ADB) did all its adb work on the main thread: the live
  check, putting the helper on the phone and waiting up to 1.5 s for it. That work now runs on a
  worker thread, so the screen cannot freeze at the start of a call.
- Fixed: when the helper failed to start, its shell process could keep running on the phone for the
  rest of the call. It is now told to stop, and the cleanup runs on a worker.
- Fixed: if a call ended while the ADB helper was still starting, the helper was left running. It is
  now stopped right away.
- Fixed: connecting or disconnecting in two places at once (for example tapping Connect while the
  app was also reconnecting) could replace the live connection and leak the old one. Connect and
  disconnect now run one at a time, and the automatic reconnect does nothing when the link is up.
- Fixed: turning the in-app ADB switch off closed the socket on the main thread. It now runs in the
  background.
- Fixed: when the recorder service was stopped during a call, finishing the recording (stopping the
  recorder, decoding the file, rewriting the index) ran on the main thread. It now runs on a worker.
- Fixed: starting the service also started a needless "stop recording" worker when the phone was
  already idle.
- Fixed: rotating the phone recreated the screen, which stopped the recording that was playing in
  the small player. Rotation is now handled in place.
- Fixed: opening a recording that cannot be read leaked its player.
- Fixed: a failed copy into the chosen folder could leave a half-written file there. It is removed now.
- Fixed: the auto-delete check at app start read the index and deleted files on the main thread. It
  now runs in the background.

## 1.5.5 - less text on the screens
- Shortened the extra description text on every screen to 1-2 lines, or removed it: Settings,
  Both voices, My Profile, How to use, Setup guide steps, the Diagnostics legend, the Home header
  line and popup dialogs.
- The ADB setup screen and guide, and Setup guide step 9 (Shizuku) and step 10 (in-app ADB) are
  kept in full.

## 1.5.4 - Home header, ADB notification flow, scroll memory
- Home: the tick button that started selection mode is removed. Long-press a recording or use its
  menu > Select to select recordings.
- Home: the profile picture is a little bigger (34 dp) and there is a small gap between it and the
  "Call Recorder" title.
- In-app ADB notification: when method E is on and the app is not connected, the notification now
  asks for the pairing port, then the 6 digit code, then the connect port right in the notification
  center. When connected, it says "Connected successfully" and can be closed (swiped away) or
  disconnected with its button.
- Scroll position: going back to a screen now shows the same scroll position where you were.
  The home list also keeps its tab and scroll position.

## 1.5.3 - ADB check at call start off the main thread
- Fixed: when a call started, the app checked the in-app ADB link with a socket round trip on the
  main thread. That live check now runs on a background thread. The normal microphone methods start
  right after it when the link is down; when no ADB connection is known, they start at once as
  before.
- If the call ends before the background check returns, the check is dropped and no recording
  starts. A second start request during the check is ignored.

## 1.5.2 - ADB connect and disconnect fixes
- Fixed: opening the app could freeze for a moment when the in-app ADB link was dead. The reconnect
  check that runs on resume now does all its socket work on a background thread.
- Fixed: after using Disconnect or Connect in the ADB notification, the ADB status on the app's
  screens now updates at once.

## 1.5.1 - ADB connection in the notification center
- New: while method E (in-app ADB, no Shizuku app) is on, the notification center now shows an
  "ADB connection" notification. It says whether the app is linked to the phone's adb and has a
  "Connect" button that uses the saved port, so you can connect from the notification without
  opening the app. When connected it shows a "Disconnect" button instead.
- If a connect attempt fails, the notification says why and the Connect button stays there to try
  again. Tap the notification body to open the in-app ADB setup screen (for example to type the new
  port after a phone restart).
- The notification comes back after a phone restart. It is removed when method E is switched off.

## 1.5.0 - update check
- New: the app now tells you when a newer version is on GitHub. When the app starts it looks for the
  latest release, and if there is a newer one a popup says so, with the release notes. Tap "Download"
  to fetch the APK and open the phone's install screen, or "Later" to hide it for that version.
- New: Settings has an "Updates" section with "Check for updates". It shows your version, checks GitHub
  and says either that you have the latest version or which one is available.
- The repo is public, so the app reads the release list from GitHub with no key or account.
- New: the build workflow now keeps only the last 5 releases on GitHub and deletes the older ones.

## 1.4.11 - a review of the whole app
- Fixed: the version shown on My Profile and in the Diagnostics report was frozen at 1.4.7, because it
  was a hand-written constant. It is now read from the installed APK, so it always matches the build.
- Fixed: the app could freeze for a moment at the end of every call. Finishing a recording - stopping
  the recorder, decoding the file to judge the sound, rewriting the index, and on method E waiting up
  to 12 seconds for the adb helper - ran on the main thread. It now runs on a worker thread, and a
  new call waits for it to finish instead of starting on top of it.
- Fixed: after a call ended, looking up the contact name and rewriting the recordings index also ran
  on the main thread while the app was open. Both stay on the worker thread now.
- Fixed: the player could show a pause button while nothing played, when the file had reached its end
  and play was tapped. It now restarts from the beginning, only claims to be playing when it really
  is, resets itself when a recording cannot be read, and keeps the position at the full length after
  the last call in the list finishes.
- Fixed: the recorder kept the file names of every earlier call for as long as the service ran.
- Fixed: Setup step 9 showed a debug counter ("Connecting... (#37)").
- Faster: a picked profile photo is decoded and shrunk off the main thread, and the bulk "copy the
  existing recordings" pass reuses one index instead of building it twice per file.

## 1.4.10
- While a call is being recorded the header says so: the line under "Call Recorder" turns into
  "Recording - name" (or just "Recording" until the name is known) in solid white, and it goes back
  to the usual line when the call ends. It is the one line that was already there, so nothing is
  pushed down and no card came back above the list.

## 1.4.9
- The "Ready - waiting for calls" card is gone from the call list. A small dot now sits under the
  profile picture in the header: green while the recorder is ready for calls, red while the set up is
  not finished. Tapping the red dot asks you to finish the set up and then opens Settings; the green
  dot opens Settings as well.
- The How to use screen points at the dot instead of the old line.

## 1.4.8
- Appearance now has a "Dark mode" choice: On (the default), Off for the white look, or Follow phone to
  use the phone's own dark or light setting. The colour dots under it still pick the accent colour, and
  the background changes as soon as one is tapped.
- The call list has a small player under the header, above the All / Incoming / Outgoing / Favourite
  tabs: the person's initial, their name and the length, previous / play / next, and a thin progress
  line. Playing a recording no longer opens a separate screen; tapping a call plays it there, and the
  rest of the list keeps playing one after another.
- Bulk select: the tick is now a small circle at the left of every row - an empty ring, filled with a
  check mark once the call is picked - instead of the large button on the right.

## 1.4.7
- Call direction is colour-coded: the Incoming tab and every incoming call show a green arrow, the
  Outgoing tab and every outgoing call a red one.
- Appearance: pick an accent colour - Pink, Blue, Teal, Purple, Orange or Graphite - and the
  header gradient, buttons, tabs and highlights change with it. Dark, White and Follow phone still
  choose the background.
- New "App icon" section in Settings: the same handset icon on a Pink, Black, White, Blue, Teal,
  Purple, Orange or Graphite background. The launcher can take a few seconds to show the new one.
- Profile replaces the settings button on the home screen: tap the round avatar in the top left to
  open My Profile. You can pick a photo from the phone, remove it, and set the name that is shown.
  The photo is copied into the app's own storage and shrunk to 512 px; nothing is uploaded.
- The Settings screen is unchanged and now opens from the profile (My Profile > Open settings);
  every option is exactly where it was inside it.
- Playing a recording now opens a music-player screen instead of the small bar under the row: the
  person's picture in the middle, then their name and number, the call's time, day, direction and
  length, a seek bar, and play/pause with previous and next buttons that move through the list of
  calls you are looking at. One call rolls into the next when it ends.
- Bulk selecting shows a tick on every row: a filled circle with a check mark once the call is
  picked, an empty ring while it is not, next to the tinted card.
- Recordings now open on an "All" tab, with every call in one list; Incoming, Outgoing and
  Favourite sit next to it and work as before.
- In-app ADB: the port field in step 3 no longer wraps its label onto two lines.
- The launcher icon art is now also shipped as ordinary PNG icons for every screen density, so
  installers and security scanners that cannot read Android's adaptive icon show the new handset
  icon instead of an old cached one.

## 1.4.6
- In-app ADB setup now has the full guide on the screen itself: turning on Developer options (tapping
  the MIUI version seven times), USB debugging and USB debugging (Security settings), Wireless
  debugging, pairing, connecting with the right port, testing, what to do after a restart, and what
  each error message means. A "Open About phone" row is there too, so step 1 can be reached from it.
- Step 3's instruction is now a single line at a smaller size instead of wrapping onto two lines.
- App icon: the phone handset and the recording light sit closer together (same size, still centred
  on the safe zone).

## 1.4.5
- Fixes found in a full review of the app, none of which change how recording behaves:
  - Settings and the Setup guide no longer talk to the adb socket while the screen is being drawn;
    the connection state is read from memory, so the screens cannot stall or crash on it. The real
    check still happens before a recording starts.
  - Turning method E off with "Off" in the ADB screen now also turns its switch off, and the app no
    longer reconnects to adb on every app start when that switch is off.
  - Auto-delete now also removes the copy in the folder you picked, instead of leaving old calls
    there for ever.
  - The capture helper is put on the phone when the app connects instead of during the first call,
    so that first call does not lose its beginning to the upload.
  - Diagnostics builds its report in the background, so opening it cannot freeze the screen.
  - The Auto method description now mentions method E, and the status text no longer tells you to
    tap a Reconnect button that is not on that card.

## 1.4.4
- Recordings list redesign: each call shows a profile circle with the person's initial and a small
  incoming/outgoing arrow, their name, the number, and the time, day and length of the call.
- Play is now a round play button on the row itself, and it turns into a pause button while that call
  is playing; the progress bar appears under the row.
- Share, rename, delete, favourite and select moved into a three-dot menu at the right of each row.
- Bulk select: tap the check mark in the top bar or long-press a call, then All / None, share or
  delete the picked calls together. Picked rows are highlighted.
- More polish: rounder rows with a soft border, selected-row tint, tidier spacing.

## 1.4.3
- App icon centring: the handset and the recording light are now one group whose combined bounds are
  centred on the icon, instead of being pulled to the lower left. Looks straight inside round,
  squircle and square launcher masks.

## 1.4.2
- New app icon: a white phone handset with a recording light, on the app's pink-to-magenta gradient
  (the old one was a red dot on a blue background). It also has a themed-icon layer, so Android 13+
  recolours it to match the wallpaper.

## 1.4.1
- The "Both voices" card (the Shizuku and in-app ADB switches) is no longer on the home screen. It
  now lives only in Settings > Both voices, so the call list is not pushed down by it.

## 1.4.0 - method E: both voices without the Shizuku app
- New recording method E. It records the same internal call audio as method D (your voice AND the
  other person, no loud speaker), but the app now gets the needed rights itself: it pairs with the
  phone's own adb daemon through Developer options > Wireless debugging with a six digit code,
  keeps its own adb key in app storage, and starts the capture helper as the adb user (uid 2000)
  over 127.0.0.1. No Shizuku app, no computer, no root. Everything stays on the phone.
- Nothing in method D was changed. Shizuku keeps working exactly as before; in Auto the app uses
  Shizuku first, then the in-app ADB connection, then the normal microphone methods, so one call is
  never lost because of either.
- New Settings > Recording folder: pick any folder with the system folder chooser (internal storage,
  an SD card, anywhere the chooser offers). Every finished recording is also copied there, and
  "Copy the existing recordings there" copies the older ones too. Deleting a recording in the app
  removes its copy as well. Recordings still live in app storage, because cutting the ringing off an
  outgoing call and measuring the audio level need a normal file.
- Looks: rounded gradient header with a subtitle, softer colours in both themes, a status pill on the
  home screen, gradient caller bubbles, and tidier section titles and cards.
- Two switches, on the home screen and in Settings > Both voices: one for Shizuku (method D) and
  one for the in-app ADB connection (method E). Each can be turned on or off by itself; turning one
  off leaves the other untouched, and with both off the app records through the microphone.
- New screen Settings > Advanced > In-app ADB setup: pair with a code, connect with the port, and
  Test capture (writes a two second file, no phone call needed). Setup guide step 10 explains it and
  Diagnostics shows the ADB state.
- The helper is the same ShellCapture code as method D, started by the app instead of by Shizuku.
- New permission: INTERNET. Android requires it for any socket, including the loopback one the app
  uses to talk to this phone's own adb. The app still sends nothing anywhere.
- Wireless debugging must be turned on again after a phone restart and the connect port changes;
  while it is off the app falls back to the normal methods.

## 1.3.0 - method D: both voices through Shizuku (experimental)
- New recording method D. With Shizuku running, the call is captured as the phone's INTERNAL call
  audio (audio source VOICE_CALL): your voice and the other person, without the loud speaker.
  Android only allows this for the adb shell, and Shizuku gives this app a small helper process
  that runs with those rights. The helper encodes AAC and writes the .m4a itself.
- Auto mode uses method D whenever Shizuku is ready, and falls back to Accessibility / microphone
  if Shizuku is not running or fails to start, so a call is never lost because of Shizuku.
- Setup guide step 9: install / start / allow Shizuku, and a "Test capture" button that checks the
  whole chain without a phone call. Diagnostics shows the Shizuku status.
- Outgoing calls in method D are also cut at the answer using the call log, like the other methods.
- Fixed: the recorder could switch to another microphone source after 4 seconds when the amplitude
  read 0 (which is unreliable for call audio). Each switch started a new file and could cut one
  call into pieces. Switching is now off; one call is one file.
- Needs Android 11 or newer for Wireless debugging. Shizuku must be started again after every
  phone restart. Not tested on a real phone yet: please run "Test capture" and send the result.

## 1.2.1 - bug fixes found in review
- Fixed: a call that is being recorded could show up in the list as an extra "Unknown caller" entry
  (and could be deleted by accident while it was still being written).
- Fixed: if the recorder had to switch audio source during a call, the app kept the loudest short
  piece instead of the longest one with sound, so most of the call could be lost. The longest file
  that has sound now wins, and the loudness check looks at the whole file (stops early once loud).
- Fixed: the call-log lookup used to cut the ringing could miss the call on dialers that write the
  call-log row when you dial. It now also matches by time, and never picks the previous call.
- The report now says plainly when the phone app refused to switch the loud speaker on (Android 12+
  often does), and Settings tells you to tap the loud-speaker button yourself in that case.

## 1.2.0 - no more ringing in outgoing calls, safer speaker
- Outgoing calls: the old method waited for the call timer to appear on the in-call screen. It could
  not be trusted (it read the screen, and the 12 s fallback started during the ringing). It is gone.
  Now an outgoing call is recorded from dialling, so no word of the conversation is lost, and after
  the call the app reads the talk time that Android itself wrote in the call log and cuts everything
  before the answer off (no re-encoding). If nobody answered, the recording (only ringing) is removed.
  Both can be switched off in Settings > Advanced. Needs the call log permission (Setup step 3).
- The accessibility service no longer reads the screen (it only has to be switched on).
- Speakerphone: removed the step that changed the call's audio mode (it could cut the sound for the
  other person). The speaker is now checked again at 1.5, 4 and 8 s and switched back on if the
  phone moved the call to the earpiece, and the call volume is turned up while recording and put
  back afterwards. The report shows what each check found.
- Fixed: the back arrow, gear, search, star and tab icons showed as strange letters on some phone
  fonts; they are now drawn shapes. Content no longer runs under the Android navigation bar.
- Fixed: the loudness check looked only at the first 2.5 s of a recording; it now looks at 10 s.

## 1.1.7 - starts at the answer, both voices
- An outgoing call no longer records from the moment you dial. Recording starts when the other
  person picks up, so the ring-back tone is gone; Android has no public "answered" event, so the
  accessibility service reports the call timer appearing on the in-call screen. If that is never
  seen (another dialer app, accessibility off) recording still starts 12 s after dialling so a call
  is never lost. Incoming calls start the moment they are answered, as before.
- Speakerphone auto-on now tries two routes (Android 12+ communication device, then audio-mode +
  speaker switch) and writes which one worked into the log and the call report.
- Speakerphone auto-on is on by default. Android gives a normal app no access to the call's
  internal mix, so the microphone can only hear the other person through the loud speaker.
- The report now says plainly when only your own side was recorded and why.

## 1.1.6 - sound is actually captured
- Cause confirmed on the phone: with the accessibility service ON, a call recorded at real level
  instead of silence. Plain MIC was still muted by the call, VOICE_RECOGNITION was the source that
  delivered audio, so it is now tried first. The first 4 s of a call are no longer spent on a
  source that is muted, and the whole call stays in one file.
- MIC and VOICE_COMMUNICATION remain as fallbacks if the first source cannot start.

## 1.1.5 - why calls were silent, and the fix
- Cause found: while a call is running Android mutes the microphone for a normal app, so every
  audio source wrote pure digital silence (measured level 0 on MIC, VOICE_RECOGNITION and
  VOICE_COMMUNICATION). Android allows recording during a call only for an app whose
  accessibility service is switched on.
- Setup guide step 5 (accessibility) is now marked as needed for sound instead of optional, and
  step 9 reminds you of it and of Speakerphone auto-on.
- The report for a silent call now says whether the accessibility service was off, and what to do.
- The recording row now reads "No sound captured - turn on Accessibility (Setup step 5)".

## 1.1.4 - silent recordings judged correctly
- A call is no longer labelled "No sound captured" just because Android's maxAmplitude reading is 0:
  the finished file is decoded and its real audio level is measured instead.
- Each audio source attempt now keeps its own file, so an attempt that did capture sound is no
  longer deleted when the next source is tried. The loudest attempt is kept, the rest removed.
- MIC is tried first (it is the only source that can hear the other side through the speakerphone
  on Android 10+), and the switch happens after 4 s instead of 6 s so short calls get a chance.
- When every source really is silent, the report says why and what can be done about it.


## 1.1.3 - release-signed APK
- Builds are now release builds signed with a dedicated release key instead of a debug key, and are
  no longer marked debuggable. This is the APK to install from now on; it is what Android expects
  for a normal app install.


## 1.1.2 - status notification fully hidden
- The "Ready - waiting for calls" notification no longer appears in the notification shade, on the
  lock screen or in the status bar. Android still gets the entry it requires for a running recorder,
  so recording keeps working; it is simply not shown. Older visible channels are removed.
- Setup guide step 9 text updated to match.

## 1.1.1 - quieter notification, setup guide and fixes
- The "Ready - waiting for calls" notification is now silent: no sound, no icon in the status bar and
  nothing on the lock screen. A running recorder must keep one notification by Android rules.
- Setup guide: an "Allow" button is replaced by a green "Granted" mark as soon as the permission is
  given, so it is clear that the step is finished. Battery: No restrictions does the same.
- Setup guide: removed the leftover "(check #N)" text from the intro.
- Fixed: recordings showed a too short length when the app had switched audio source during the call.
- Fixed: the quality and "active" percentage only described the last audio source, not the whole call.
- Fixed: the app asked for the PIN again when the screen was rotated.

## 1.1.0 - new look, contact names, themes
- New design: pink gradient header, Incoming / Outgoing / Favourite tabs, rounded cards, search.
- Two themes: Dark pink (default) and White. Also "Follow phone". Change in Settings > Appearance.
- Shows the name of the person: in the live notification ("Recording: Name"), on the home screen and in the list.
  Names come from Contacts. If the number was hidden during the call, it is filled in from the call log after the call.
- Simple home screen. Everything complex moved to Settings (Advanced, Setup guide, Diagnostics, How to use).
- Settings: Enabled, Outgoing / Incoming switches, Who to record (all / unknown / selected / ignored, with lists).
- Favourites (star), search by name or number.
- App lock with a 4 to 6 digit PIN (asked when the app is opened after 30 seconds away).
- New permission: READ_CONTACTS (optional, for names and lists).
- Old recordings and settings are kept when you install over version 1.0.0.
- Not included: Voice Recorder tab, pattern lock, app language switch, ads.

## 1.0.0 - first version
- Foreground service (microphone type) that watches call state and records automatically.
- Recording engine with three layered strategies: A accessibility-assisted, B microphone, C root (experimental).
- Automatic silent-source detection: if a source gives pure silence for 6 seconds, the next source is tried.
- Optional automatic speakerphone.
- Recordings saved as .m4a (AAC) in app-private storage: date_time_number_direction.m4a, plus a small index.json.
- Recordings list: play, pause, seek, share, delete, rename.
- Settings: auto-record, method, speakerphone, auto-delete (never / 7 / 30 / 90 days).
- Setup screen with step-by-step permissions and Xiaomi settings.
- Diagnostics screen: strategy used, quality (SILENT / QUIET / OK), copyable report, shareable log.
- GitHub Actions workflow that builds the debug APK.
- Versions: AGP 8.7.3, Gradle 8.9, Kotlin 1.9.25, Compose BOM 2024.09.00, compileSdk/targetSdk 35, minSdk 29.
- Fixed debug signing key included (app/debug.keystore) so new APKs install over old ones without losing recordings.
