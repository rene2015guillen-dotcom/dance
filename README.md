# Dance Booth

An Android app (Android 10+) that turns a photo of a person into a short video of them dancing, using your own Kling AI developer API keys.

## Install

Download [DanceBooth.apk](https://github.com/rene2015guillen-dotcom/dance/raw/main/DanceBooth.apk) in Chrome on your phone, tap the download, and allow installing from Chrome if Android asks.

## Use

1. Open **Settings** in the app and paste your Kling Access Key and Secret Key (from Kling's developer console). They stay on your phone.
2. Tap the box to pick a photo of one person (full body works best).
3. Pick a dance style and length, confirm the person is OK with it, and tap **Make them dance**.
4. When the video is ready, tap **Save** (Movies/Dance Booth) or **Share**.

Each video uses credits from your Kling API account. Videos have no music.

## Build

Needs JDK 17+ and the Android SDK (platform 35). Run `./gradlew assembleDebug`; the APK is in `app/build/outputs/apk/debug/`.
