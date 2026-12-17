# Dance Booth

An Android app (Android 10+): pick a photo of a person, a song from your phone, a background and a dance style, and get a video of them dancing to your song. It uses your own Kling AI developer API keys.

## Install

Download [DanceBooth.apk](https://github.com/rene2015guillen-dotcom/dance/raw/main/DanceBooth.apk) in Chrome on your phone, tap the download, and allow installing from Chrome if Android asks.

## Use

1. Open **Settings** in the app and paste your Kling Access Key and Secret Key (from Kling's developer console). They stay on your phone.
2. Pick a photo of one person (face clearly visible, full body works best).
3. Pick a song from your phone and slide to the part you want. The app finds its tempo.
4. Pick a background (or describe your own) and a dance style: pop, hip-hop, reggaeton, salsa, bachata, cumbia, merengue, K-pop style, disco, breakdance, ballet, line dance or freestyle.
5. Confirm the person is OK with it and tap **Make them dance**.
6. The app places the person in the scene, has Kling animate the dance at the song's tempo, then adds your song to the video on the phone.
7. Tap **Save** (Movies/Dance Booth) or **Share**.

Each video uses Kling API credits for one image and one video. Dance routines are original; use music you're allowed to share if you post the result.

## Build

Needs JDK 17+ and the Android SDK (platform 35). Run `./gradlew assembleDebug`; the APK is in `app/build/outputs/apk/debug/`.
