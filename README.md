# PhantomKeys

Can a phone read two hands typing on a bare table? PhantomKeys is a camera-only Android experiment, starting with the Samsung Galaxy Note20. The long-term goal is to support a moving first-person camera on glasses.

**Phase 1 · Capture lab** — This app collects motion data and shows an experimental guess for each key. A tap is a hypothesis about contact, inferred from movement. A single camera cannot directly measure pressure or confirm contact. There is no autocorrect, system keyboard or measured typing accuracy yet.

## 0.2.0 · Index-first registration

Use either index finger for any letter. Blue previews the nearest letter and mint flashes on registration. An index tap outside letter range is ignored. Either thumb produces space only. Middle, ring and little fingers provide movement references. Keep them relaxed. No prediction or gestures run.

Start with **Index letters**. Type each displayed row once with your index fingers, then try repeated letters in bookkeeper. Follow with **Baseline** to measure false activations and **Thumb spaces** for separate space tests. Export each drill before the next. Default and approximate grids still display raw guesses. Treat those as diagnostics.

## First session on a Note20

1. Install the debug APK on an ARM64 phone running Android 10 or newer. Allow camera access. The app runs in landscape.
2. Use a stable mount with the rear camera above the table, looking down from your side. The screen should show your wrists at the bottom and fingertips pointing up. Keep both hands fully in frame in even light.
3. Choose **Baseline** and tap **Calibrate & start**. You have five seconds to put your fingers on imaginary A S D F and J K L ; keys. Leave room for G and H between the index fingers. Hold still for the last three seconds. Check the live hand count. If both hands appear but the fingertips overlap, the app can use an approximate grid. If it never sees both hands together, a default grid allows diagnostic recording. In either fallback, disregard key guesses and export the baseline so tracking can be checked. If no camera frames arrive, wait for the preview and retry.
4. Rest for ten seconds, then hover and move for ten seconds without tapping. Ignore the three-second preparation windows. Every guessed tap during the two active windows is a potential false positive.
5. Tap **Export ZIP** and choose a local folder such as Downloads. Export before another run or leaving the app. Stopping early preserves partial results in memory. Backgrounding stops an active drill. Closing the app or Android reclaiming it can lose unsaved data.
6. Repeat with **Index letters** and **Thumb spaces**. Tap once per number in the thumb drill. Save a separate ZIP for each drill.

For a useful first review, share those three ZIPs privately with a note describing the camera position, lighting and any missed prompts. Keep a second set from a separate sitting for evaluation. Never put real session archives in a public issue or commit.

| Drill | Question |
| --- | --- |
| Baseline | Do rest and hovering trigger false positives? |
| Ten fingers | Are index and thumb taps detected while other fingers stay silent? |
| Home row | Do estimated key centers match familiar short strings? |
| Alphabet | Are some rows or lateral reaches consistently misread? |
| Sentences | How do two speeds on the same phrase compare? |
| Free typing | What happens with natural movements? Use harmless sample text only. |

## What runs locally

CameraX keeps the latest frame, requests 640×480 RGBA and rotates it to the display. A single worker runs MediaPipe Hand Landmarker in video mode with up to two hands. The view displays the analyzed frame, skeletons, keyboard and recent key highlight in the same coordinates. The UI reports processed FPS and inference time. Neither measures end-to-end input latency.

Calibration estimates key pitch and home-row slope from the eight non-thumb tips. The overlay uses a fixed English letter layout plus space. Side comes from image position. Crossed hands, camera motion, strong perspective, motion blur and occlusion can break these assumptions.

The initial detector tracks fingertip depth relative to the median depth of the three inactive fingertips in units of key spacing. It looks for a downward excursion followed by a rebound, ignores repeats within 150 ms per finger and resets across tracking gaps. It checks downstroke speed, rebound and lateral travel, then ranks nearby letters using a position weighted toward the peak. Thresholds are experimental. Scores from the hand model describe handedness only. No calibrated probability of contact is available yet.

## Data and privacy

The APK needs camera permission. It has no internet or microphone permission, saves no camera images and does not upload data. Export uses Android's document picker. Selecting cloud storage can cause that provider to sync the file. The ZIP is unencrypted and can reveal hand motion, typed text and the device model. Delete saved ZIPs through the Files app when finished.

| File | Schema 1 contents |
| --- | --- |
| `session.json` | Device model, API, camera, model runtime, algorithm version, elapsed and planned time |
| `calibration.json` | Grid method, calibration frame counts ordered by zero, one and two visible hands, G center and key pitch in rotated image pixels |
| `frames.csv` | Relative analysis start in ms, camera timestamp in ns, size, rotation, hand count including zero, inference time, Android thermal status and cue ID |
| `landmarks.csv` | Frame ms, within-frame slot, handedness label/score and 21 MediaPipe x/y/z landmarks per visible hand. X/Y are normalized to frame size. Z is relative to the wrist, roughly scaled like x. |
| `motion.csv` | Side, finger, relative depth in pitches, speed and acceleration per second and second squared, distal angle in degrees |
| `taps.csv` | Peak and confirmation frame times, finger, excursion and ranked guesses. SPACE denotes the space key. A blank key means outside the board. |
| `trials.csv` | Planned windows including preparation, target, planned beat count, frames, guessed taps, raw text, character error rate, raw WPM and completion flag |

Times use a monotonic clock relative to drill start except sensor_ns, which comes directly from CameraX. Use differences within each clock. Slots can change between frames. Join by ms and reset detector state on cue changes. Beat windows begin at cue start and repeat each second. Prompts describe intent only. They do not label actual contact times. Replaying landmarks can compare detectors but cannot recover missing camera information.

Character error rate is edit distance divided by target length for fully timed, nonempty targets. It can exceed 1. Raw WPM uses five characters per word across the entire allotted interval. Both are rough diagnostics. Exclude preparation windows and inspect tracking coverage before comparing runs.

## Build and test

Use JDK 17, Android SDK Platform 35 and Build Tools 35.0.0. Set ANDROID_HOME or use Android Studio's local.properties. The Gradle wrapper pins Gradle 8.10.2.

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The first build needs internet for dependencies and Google's [Hand Landmarker model v1](https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/1/hand_landmarker.task). Gradle checks the model SHA-256 before packaging it. Subsequent builds can use cached dependencies and the existing asset with `--offline`. See the [MediaPipe guide](https://ai.google.dev/edge/mediapipe/solutions/vision/hand_landmarker/android) and the pinned digest in app/build.gradle.

**x86-64 emulator** — The MediaPipe dependency lacks x86-64 native vision support. Emulator runs deliberately show static synthetic hands marked SIMULATED. Their exports are labeled in the filename and metadata. Use them for navigation, timing and ZIP checks only. Validate camera permission, thermal behavior, tracking quality and latency on ARM64 hardware.

## Roadmap

1. **Capture lab** (here) — Collect baselines, individual fingers, prompted text, and tracking gaps. Validate the protocol on the Note20.
2. **Replay and tune** — Reconstruct sequences from ZIPs, compare contact detectors on identical input, add reviewed timing labels and report held-out results by finger. Optional audio experiments belong here, with separate consent and a camera-only baseline.
3. **Typing and corrections** — Preserve raw candidates alongside an offline text decoder. Reconsider earlier guesses as context arrives, allow undo and measure correction errors on unfamiliar phrases.
4. **Performance and portability** — Profile sustained sessions on the Note20, improve camera geometry, and evaluate moving first-person views for future glasses.

The recognition code in Engine.kt and session logic in Session.kt use plain Kotlin/JVM. Android camera, visualization and storage UI are separate so later replay tools can use the same detector.

### Check an exported session locally

From the project root, supply the absolute path to a trusted 0.2.0 ZIP outside the repository.

```sh
PHANTOM_SESSION="/absolute/path/to/session.zip" ./gradlew :app:testDebugUnitTest --tests '*ReplayTest' --rerun-tasks --info
```

The smoke test reconstructs frames from the archive, checks that the default detector reproduces the recorded events and prints tap counts for three thresholds. Without an archive it uses a synthetic fixture. Counts alone do not establish accuracy. The test reads ZIP entries directly without extracting them.
