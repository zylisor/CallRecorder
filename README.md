# Call Recorder (personal use, sideloaded)

A personal Android call recorder. Not for the Play Store. No cloud, no account, no analytics.
All recordings stay on your phone. The app declares the internet permission only because Android
requires it for any socket: recording method E uses it to talk to this phone's own adb daemon on
127.0.0.1. Nothing is sent off the device.

Legal note: recording a call without the other person's consent is illegal in some places.
This app is for your own personal use. You are responsible for following your local law.

You do NOT need Android Studio. GitHub builds the APK for you.

---

## Updating from an older version

If the repository already exists: unzip the new ZIP, copy ALL files over the old ones in your repo
folder (replace everything, including the `app/src` folder), then commit and push. GitHub builds
a new APK. Install it over the old app. Your recordings and settings are kept.

## Step 1: Create the GitHub repository

1. Open https://github.com and sign in.
2. Click the "+" at the top right, then "New repository".
3. Repository name: `CallRecorder`. Choose "Private". Do NOT tick "Add a README".
4. Click "Create repository".

## Step 2: Upload the files

Unzip `CallRecorder.zip` on your computer first.

### Option A: terminal (Linux Mint, recommended because it keeps the hidden `.github` folder)

Open a terminal inside the unzipped `CallRecorder` folder and run (replace YOUR_NAME):

    git init
    git add .
    git commit -m "Call recorder v1"
    git branch -M main
    git remote add origin https://github.com/YOUR_NAME/CallRecorder.git
    git push -u origin main

GitHub asks for a username and password. For the password, use a Personal Access Token:
GitHub > your photo > Settings > Developer settings > Personal access tokens >
Tokens (classic) > Generate new token > tick "repo" and "workflow" > Generate.
Copy the token and paste it as the password.

### Option B: browser upload

1. In your new repository click "uploading an existing file".
2. In your file manager press Ctrl+H to show hidden folders, so you can see `.github`.
3. Select EVERYTHING inside the unzipped folder (including `.github`, `app`, `gradle.properties`, etc.)
   and drag it into the browser window. Wait until all files are listed.
4. Click "Commit changes".
5. Check that the repository shows the folder `.github/workflows/build.yml`.
   If `.github` is missing: click "Add file" > "Create new file", type
   `.github/workflows/build.yml` as the name (typing the slashes creates the folders),
   paste the content of that file, and commit.

## Step 3: Run the build

The build starts by itself after you upload. To start it by hand:

1. Open the repository > "Actions" tab.
2. Click "Build debug APK" on the left > "Run workflow" > green "Run workflow" button.
3. Wait about 3 to 6 minutes. A green tick means success. A red cross means failure:
   open the run, click the failed step, copy the red text and send it to Claude.

## Step 4: Download and install the APK

1. Open the finished (green) run.
2. Scroll to "Artifacts" at the bottom and click `call-recorder-debug-apk`. A ZIP downloads.
3. Unzip it. Inside is `app-debug.apk`. Copy it to your phone (USB, Telegram "Saved messages", Google Drive, etc.).
4. On the phone open the APK with the Files app. If Android asks, allow "Install unknown apps" for that app.
5. If Play Protect warns about an unknown app, tap "More details" > "Install anyway".
   It is your own app.
6. Open "Call Recorder" and follow the Setup screen.

To update the app later: upload the changed files, let GitHub build again, and install the new APK
over the old one. Your recordings are kept, because this project uses one fixed debug signing key
(`app/debug.keystore`, included on purpose; it is only for your personal debug builds).
If Android ever says "App not installed" or "package conflicts", share the recordings you want
to keep first, then uninstall the old app and install again.

## What the app can and cannot do

- Android 10 and newer do NOT let normal apps record the other side of a call directly.
- Method A (accessibility) and B (microphone) both record from the microphone. On many phones the
  other person is only audible if the speakerphone is on.
- Whether the other person is recorded clearly depends on your phone and ROM. Test it.
- After a phone restart, open the app once. Android 12 and newer block starting a microphone service
  from the background.

## Folder structure

    CallRecorder/
      .github/workflows/build.yml
      build.gradle.kts, settings.gradle.kts, gradle.properties, .gitignore
      README.md, CHANGELOG.md
      app/build.gradle.kts
      app/src/main/AndroidManifest.xml
      app/src/main/java/com/sakib/callrecorder/   (all Kotlin files)
      app/src/main/res/                            (icons, strings, xml configs)
