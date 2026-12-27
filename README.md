# Tamil AI assistant apps (Android)

Two Android apps I built for talking to an AI from my phone, in Tamil:

- **Javis** (this folder) - a voice assistant: say "buddy" (or "படி" / "பட்டி") and it runs commands and answers out loud, mostly with no internet.
- **தமிழ் AI** (`tamil-ai-app/`) - a chat app: type or speak in Tamil and get an answer, with the history kept on the phone.

They are two separate apps (different packages, `lk.thiloth.javis` and `lk.thiloth.thamizhai`) built from the same idea: use my phone in Tamil instead of typing. They share a signing key, so both live in this one repository.

# 1. Javis - voice assistant

A voice assistant I built for my own phone (a Samsung Galaxy M31 running Android 12). I say **"buddy"** (or "படி" / "பட்டி") and it listens, runs the command and answers out loud. Most commands work with no internet at all, because the recognition and the commands run on the phone.

I also planned the hardware version of the same idea, an ESP32 pocket assistant, further down this file.

## What it does

- **Wakes on its name.** Calling the name opens a 5 second listening window; each thing you say pushes the window forward, and after an answer the window reopens for a follow-up.
- **Opens apps by name** (45 apps, Tamil or English spelling).
- **Searches YouTube**: "YouTube-ல <query> னு type பண்ணு" opens YouTube with the search already typed and run.
- **Alarms and reminders** from spoken numbers, including Tamil number words.
- **Calls** (opens the dialer) and **tells the time**.
- **Open questions** go to an AI model (Groq, gpt-oss-120b) and come back spoken in short English. The status line shows every step: heard, command, asking the AI, answer received, speaking, or the exact failure.
- Answers use the phone's own Tamil/English text to speech.

## What works offline

Wake word, app opening, YouTube search, alarms, reminders, calls and the time all run locally, so they work with no connection. Only the open questions need the internet, and with no connection the app says so in one short line.

## How it is built

- Native Android, no Gradle: Java sources compiled with JDK 17, `aapt2`/`d8`/`zipalign`/`apksigner` from build-tools 34, `android.jar` from platform 33. `build.sh` does the whole build in one command.
- Package `lk.thiloth.javis`, minimum Android 7.0 (API 24).
- The interesting parts are in `src/lk/thiloth/javis/`:
  - `WakeWord.java`, `Mfcc.java`, `TemplateBank.java`, `Segmenter.java` - the wake word matcher: MFCC features and a template bank, so the name is recognised on the phone without an always-on cloud service.
  - `Speech.java`, `ListenService.java` - recognition (Android's own recogniser, on-device when available) and the listening window.
  - `ActionParser.java`, `LocalActions.java`, `Actions.java` - turning a transcript into an app launch, a YouTube search, an alarm, a reminder or a call.
  - `TamilLatin.java` - transliterating Tamil app names to the Latin names the phone's app list uses.
  - `Engine.java`, `GroqClient.java` - the AI path for open questions.
  - `Store.java`, `Ui.java`, `MainActivity.java` - storage, one-screen UI, entry point.
- The Groq key is **not** in this repository: `Keys.java` has an empty string where the key goes. Put your own key there before building.

## Building it

```
./build.sh          # produces Javis-<version>.apk
```

The script needs JDK 17, Android build-tools 34 and `android.jar` from platform 33 (the paths are at the top of the script). No Android Studio, no Gradle.

## ESP32 pocket assistant (design stage)

The hardware version of the same idea, which I have not built yet:

- Seeed XIAO ESP32-S3 board (I have the board, not the Sense expansion board with its microphone).
- INMP441 I2S microphone, MAX98357A I2S amplifier, 3 W 8 ohm speaker, 3.7 V LiPo with a charger.
- Plan: press a button, speak, the board sends the audio to an AI API over WiFi and speaks the reply through the amplifier.
- Why it stalled: the microphone is the part I still have to buy, and the reference projects (a Xiaozhi-based pocket assistant and an offline "Jarvis" on the XIAO ESP32-S3) use a PDM microphone on the Sense board, so the firmware has to be changed for an INMP441.

That part is a plan and a parts list, not working code. I am not putting half-written firmware in here as if it worked.

## Repo layout

```
src/lk/thiloth/javis/   Javis: all Java sources
app/                    Javis: manifest, Tamil app name, launcher icon
build.sh                Javis: one-command rebuild
tamil-ai-app/           தமிழ் AI chat app: its own sources, manifest, build.sh and README
```
