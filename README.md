# PhantomKeys • 0.4.1

Offline training recorder for the Galaxy Note20 and a standard physical QWERTY keyboard. Collect synchronized movement and key labels in one session. Recognition remains off.

1. Leave the keyboard unplugged for guided training. Mount the phone in landscape, wrists at the bottom of the rear camera image.
2. Tap the centers of Q, P, M and Z in order on the preview. Check the projected letter and space borders. For light keys with dark gaps, optionally clear your hands and choose **Scan gaps / reset borders → Snap to gaps**. Reset if the fit is off. Keep the phone and keyboard fixed.
3. For unplugged practice, tap **Start training**. Move without pressing for five seconds. Hover over each highlighted key, press once on CLICK and release on REST. Use index fingers for letters and thumbs for space. The 84 prompts take about 5 minutes. Export before closing. The ZIP contains cues.csv with prompt times instead of keys.csv. Actual contact times and mistakes are unknown.

## Optional connected mode

Connect a Bluetooth or USB keyboard. Press physical Space to check input. Tap **Start training**. Hover and reach for 12 seconds without pressing.
4. Follow the highlighted keys using index fingers and thumbs for space. The first character is next. A wrong letter stays in the log and leaves the prompt unchanged. If hands disappear, bring them back and repeat the highlighted key.
5. Stay in the app through the final rest. Tap **Export ZIP** before closing. Stop or leaving the foreground ends recording early. Partial recordings with visible hands can be exported. Recording stops at 15 minutes or 16,000 frames.

## Data

Only type the exercise. In connected mode the ZIP contains all A–Z and space presses and releases during recording, including mistakes, in keys.csv. motion.csv contains normalized upright hand landmarks and camera timestamps. layout.csv contains estimated key centers. session.txt contains progress and the target. Key and frame times use Android uptime relative to session start. Camera delivery and Bluetooth delays can shift alignment. No video or audio is saved. Keep exports private.

## Build

Use JDK 17, Android SDK 35, Build Tools 35.0.0 and the Gradle wrapper. Run `./gradlew assembleDebug testDebugUnitTest`. The first build fetches dependencies and the checksum-verified MediaPipe Hand Landmarker model. ARM64 uses CameraX and local inference. x86-64 uses labeled static fixtures for UI tests only.

## Later

Compare whole-hand motion across repeated letters before introducing recognition. Deferred controls include both palms up to clear, one hand down while the other rises and returns to delete once, and left or right waves to move the cursor one character.
