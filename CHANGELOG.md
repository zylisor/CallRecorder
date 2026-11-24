# Changelog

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
