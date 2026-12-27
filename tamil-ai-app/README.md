# தமிழ் AI - Tamil AI chat app (Android)

A small native Android chat app that talks to an AI in Tamil. Every screen is Java, the chat goes straight from the phone to the AI API, and the history stays on the phone. No WebView, no browser.

I built it because the Tamil input on the phone keyboard is slow and I wanted to just speak and get an answer in Tamil.

## What it does

- **Chat in Tamil.** Type, or hold the microphone and speak: the recording is sent for speech-to-text with Tamil selected, and the transcript is put in the text box so it can be corrected before sending.
- **Model picker** (the gear icon): three models on the Groq free tier, from a small fast one to a bigger one.
- **History on the phone**, no account, no server of mine in the middle.
- **No key in the app.** On first launch it asks for an API key, checks it against the provider and saves it in the app's private storage. The key is sent only to the API.

## How it is built

- Native Android, no Gradle: `javac` (JDK 17) + `aapt2`/`d8`/`zipalign`/`apksigner` from build-tools 34 + `android.jar` from platform 33. `build.sh` is the whole build.
- `src/lk/thiloth/thamizhai/MainActivity.java` - setup screen, chat UI, recording.
- `src/lk/thiloth/thamizhai/GroqClient.java` - the API calls in plain Java.
- Package `lk.thiloth.thamizhai`, minimum Android 5.0 (API 21), target 33.
- Permissions: internet and record audio, nothing else.

## Building it

```
./build.sh
```

Sign it with your own keystore (the paths are at the top of the script), otherwise Android will refuse to install it over an existing copy.

## Repo layout

```
src/lk/thiloth/thamizhai/  MainActivity.java, GroqClient.java
app/                       manifest, Tamil app name, launcher icon
build.sh                   one-command rebuild
```
