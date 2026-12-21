# PhantomKeys • 0.3.0

An offline Android motion recorder for the Galaxy Note20. This version starts fresh. It has no keyboard calibration, tap detection, key predictions or autocorrection.

## Record a letter

1. Mount the phone above the table in landscape with wrists at the bottom of the rear camera view. Check that both hand skeletons are visible.
2. Tap **Letter** and pick A–Z. Tap **Start five rounds**. Each round uses the same letter.
3. **Before** (2.5 s) — Rest naturally. **CLICK** (1.2 s) — Pretend to press the chosen letter once, using the finger you naturally would. **After** (1.8 s) — Return to rest. Do this five times. All ten fingers are observed throughout when visible.
4. Check the count of frames with both hands. Export the ZIP before replacing the recording or leaving the app. No visible hands means no export. Stop or background the app to end early. The last window may be partial.
5. Share the ZIP privately and mention any missed cues. Avoid posting personal recordings to GitHub.

## What the ZIP contains

- **cues.csv** records the intended letter, round, stage, actual UI timer boundaries in milliseconds from start, tracking coverage, device model and Android API.
- **motion.csv** records frames by analysis start time with camera sensor timestamps, frame size, rotation, stage and all 21 landmarks per visible hand. Empty frames preserve tracking gaps. Slots are frame-local. The model's handedness label may be inverted on a rear camera. Its score describes handedness. X and Y are normalized to the rotated frame and Z is relative to the wrist.

CLICK is a prompt. It cannot establish when or whether contact happened. Frame timing includes camera pipeline uncertainty. The app saves no images or audio and requests no internet access. The ZIP is unencrypted. Use local storage to avoid cloud sync.

## Build

Use JDK 17, Android SDK 35, Build Tools 35.0.0 and the Gradle wrapper. Run `./gradlew assembleDebug testDebugUnitTest`. The first build fetches dependencies and the checksum-verified MediaPipe Hand Landmarker model. ARM64 uses CameraX and local inference. x86-64 uses labeled static fixtures for UI tests only.

## Later

Compare whole-hand motion across repeated letters before introducing recognition. Deferred controls include both palms up to clear, one hand down while the other rises and returns to delete once, and left or right waves to move the cursor one character.
