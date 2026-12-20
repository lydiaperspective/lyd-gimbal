# Lyd Gimbal

Control a DJI Osmo Mobile 3 over Bluetooth and keep one face in frame using your phone’s front or rear camera. Lyd Gimbal runs offline on Android 13 or newer and is designed for a Pixel 10 mounted in portrait or landscape.

[Download a signed APK](https://github.com/lydiaperspective/lyd-gimbal/releases) · [Build history](https://github.com/lydiaperspective/lyd-gimbal/actions/workflows/dev.yml)

> **Experimental hardware support.** The signed APK passed automated motion tests and signature verification. Manual arrows have worked on an Osmo Mobile 3. Automatic tracking still needs hardware verification. Check both axes before enabling **Follow me**.

## Install and update

For automatic update checks, use [Obtainium](https://github.com/ImranR98/Obtainium).

1. Open **Add App** and paste `https://github.com/lydiaperspective/lyd-gimbal`.
2. Enable **Include prereleases**. All development builds are GitHub prereleases.
3. Add the app and install `Lyd-Gimbal-dev.apk`.

For manual installation, download the APK from [Releases](https://github.com/lydiaperspective/lyd-gimbal/releases). If you installed the original debug APK, uninstall it once before installing the signed build. Android requires matching signatures for updates.

## Full-screen viewfinder

The live preview fills the display with a centered crop. Saved photos and videos can include more of the scene than the preview. The top overlay contains the Bluetooth connection, camera picker and **Settings**. Capture, Hold, Follow and manual movement controls sit above the bottom edge in portrait and in a right-hand panel in landscape.

Rotate to either landscape orientation before starting a video. Recording locks the orientation until you stop. Rotating the viewfinder cancels pending selfies and disarms Follow and Hold. Confirm the mount again once the phone is level.

Open **Settings** for the microphone, front framing, Osmo remote setup, axis directions, sensor readings, Bluetooth diagnostics, split writes and disarming.

## Follow speed

Adjust **Follow speed** in Settings or directly on the preview while tracking. Level 1 is slow, 2 matches the original timing, 3 is the new default, and 4–5 are for quicker subjects. Start at 3 and reduce it if the camera overshoots or oscillates. The app remembers the level for face and detail tracking. Manual arrows and Hold keep their own timing.

## Pinch, tap and track

Pinch the preview to zoom within the selected camera’s supported range. The zoom value appears beside the tracking status. Zoom before picking a detail, since changing scale releases a detail selection.

1. Connect the Osmo and confirm the mount for motor tracking. Without an armed gimbal, tapping only selects a focus area on supported cameras.
2. **Tap a face** to follow that person, even when several faces are visible. Tap another face to change subjects. Android face IDs are temporary. When unavailable, the app uses a nearby face of similar size and stops on ambiguous matches. This is not identity recognition.
3. **Tap a distinct detail** such as a sign, window corner or object logo to keep it centered. An amber ring marks the target. Tracking compares a small patch across preview frames locally. Plain walls, repeated patterns, rapid motion, occlusion and scale changes can cause loss. Tap again to select a new target.
4. **Double-tap the preview** or press **Stop** to release tracking and restore normal autofocus. Camera autofocus regions depend on hardware support.

The **Follow me** button still provides automatic single-face following. Use a face tap when you want the tracker to stop upon losing the selected face.

## Switch cameras

Tap **Front ▾** or **Rear ▾** next to the connection status and select a camera. The front preview is mirrored. The rear preview is unmirrored. The menu lists cameras Android exposes individually. Some phones group several physical lenses under one rear camera.

Switching keeps Bluetooth connected and stops tracking. Confirm the mount again and check the face marker with the new camera, then tap **Follow me** again. Face detection support can vary between cameras.

## Photos and video

- **Photo** saves a JPEG to **DCIM/Lyd Gimbal**. **Video** starts an MP4 there. Tap **Stop video** to finish. The app also ends recording when you leave it. Videos are silent unless you enable **Settings → Mic** before recording. Grant microphone access before connecting the gimbal, since a permission prompt can interrupt the connection.
- Tap **Palm off** to enable **Palm on · 3s** on either camera. Show an open palm to start a three-second photo countdown. Lower your hand for about one second after each shot before raising it again. **Cancel** skips just that photo. **Turn off** disables detection. The app remembers your choice between launches and keeps the viewfinder awake while watching. Detection pauses during video, settings, Bluetooth selection and background use. The bundled [MediaPipe Gesture Recognizer](https://ai.google.dev/edge/mediapipe/solutions/vision/gesture_recognizer) processes the preview on the phone.
- **Wide / Close** switches front framing on cameras with zoom support. The closer view can be a digital crop of the same sensor.

## Osmo shutter and zoom

These controls are experimental. After connecting, tap **Settings → Remote** and select **Record button · Learn**. Keep the gimbal still. Press and release only when prompted, twice, with a pause between. Repeat separately for **Zoom in** and **Zoom out**. Select video mode for start/stop or leave it unchecked for photos. Tap **Enable**. The rocker changes the camera zoom in steps. Tap **Settings → Remote → Off** to disable these mappings.

Mappings last until disconnect. Test them before recording. Setup looks for repeatable Bluetooth or external key signals. Some firmware may send no usable signal, and unrelated telemetry can cause a false match. The on-screen controls work independently.

## Hold position on a stand

Balance the clamp by hand. The app checks roll and steadiness, which cannot measure mechanical balance. After arming, test one horizontal and one vertical arrow while the handle stays stationary. Once steady, tap **Hold**. The app learns motor direction from those steps and corrects sustained pan or tilt drift over 1.2° in steps of at most 1°. The phone’s heading estimate can itself drift.

Tap **Release** before moving the stand. Manual arrows and Follow release the hold. Re-enable it at your new position when needed. Large motion or ineffective corrections disengage it automatically.

## First session

1. Secure and balance the phone. Place the gimbal on a stable stand with room to move, then power it on. Enable Bluetooth and disconnect other controllers.
2. Open Lyd Gimbal, allow **Camera**, tap **Connect**, and allow **Nearby devices**. Select your Osmo.
3. Hold the handle still on a stand with the mounted phone upright. Tap **Phone mounted · Zero pan** once enabled. Pan is relative to this position and can drift. Tilt and roll are relative to gravity. The Pixel cannot sense clamp engagement or weight distribution. Balance the phone mechanically before powering on. The Osmo stabilizes its own motors.
4. **Test the arrows one tap at a time.** Stand to the right of center in the preview. Tap → and check that your face moves closer to the center of the screen. Repeat vertically with ↑ when your face is above center. If an axis moves away, open **Settings → Manual arrows** and reverse that axis and retest.
5. Stand alone in view. Check that the mint ring follows your face, tap **Follow me**, and move slowly.
6. Tap **Stop** to end tracking. A movement already sent may finish. Leaving the app closes the camera and Bluetooth connection.

The rotation sensor must stay within 1° for about a second to arm. The app disarms beyond 12° of roll or 45° of tilt, on sensor loss, or when switching cameras. Tap **Settings → Disarm** before removing the phone. Arrow measurements are optional diagnostics. Follow becomes available once the phone is armed and a single face is detected. After an arrow tap, wait 0.8 seconds for its measurement to finish.

**Follow me can switch people.** Tracking pauses when the camera reports multiple faces or loses a confident detection. It resumes when a single face appears. The app does not identify people, so stop tracking before someone else enters the frame.

## Troubleshooting

| Symptom | What to check |
| --- | --- |
| Osmo missing from the picker | The 20-second scan lists connectable devices with an Osmo, DJI or OM3 name. Check Bluetooth, Nearby devices permission and other active connections, then retry. |
| Connected but no movement | Check the Osmo is awake and its joystick works. Try **Settings → Split writes**, confirm the mount again and retest. Report the measured movement and Osmo reply or “No reply yet”. A Bluetooth write alone does not confirm movement. |
| Follow moves away from you | Tap **Stop**, open **Settings → Follow me**, and toggle the affected axis. The front camera defaults to reversed left/right. Follow uses the original rear direction and saves each camera’s settings separately. Manual arrows have independent controls. |
| Follow me stays disabled | Connect the gimbal, grant Camera access, tap **Phone mounted · Zero pan** and check for one face in the preview. Cameras without face detection support allow manual control only. |
| Obtainium finds no releases | Check that prereleases are enabled and the source URL points to the repository root. |

## Privacy and limits

- **Camera** provides a live preview and Android Camera2 face coordinates. Requested photos and videos are saved locally in shared media storage. Other apps with media access, including gallery backup services, may sync these files. The camera driver controls hardware acceleration.
- **Nearby devices** lets the app scan for and connect to the selected gimbal over Bluetooth Low Energy.
- The app requests no internet or location permission. It uses no DJI SDK or account. MediaPipe includes Google Data Transport dependencies. The APK removes internet and network state permissions. Activation and firmware updates are outside its scope.

## Development

The app uses Kotlin and Jetpack Compose Material 3. Gradle fetches the pinned gesture model and verifies its SHA-256 during the build. With JDK 17, Android SDK 35 and Gradle 8.9 installed, run the following from the repository root.

```sh
gradle :app:testDebugUnitTest :app:assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Unit tests cover motion limits, portrait coordinates and command bytes.

### Bluetooth protocol

The controller uses the experimental DUML `04/14` relative-angle command based on community findings for [Mobile 2](https://github.com/Guilhermecorrea77/osmo-mobile-remote) and [OM SE](https://github.com/lipangza/osmo-face-follow). It requires service `FFF0`, writable characteristic `FFF5` and an ATT MTU of at least 24. Each request is limited to two degrees per axis. Tracking requests are spaced at least 75–240 ms apart depending on the speed level. Actual speed depends on the camera frame rate, Bluetooth and gimbal firmware. The app requests acknowledgements on FFF4 when available. Split writes sends the 21-byte command in two successive writes of 20 and 1 bytes. Commands are dropped while a write is in progress.

### Signed development releases

The [Dev APK workflow](.github/workflows/dev.yml) runs on relevant pushes to `main` or by manual dispatch on `main`. It tests, builds, signs and verifies the APK before publishing a GitHub prerelease. Each fresh run increments the Android version code. README-only changes skip the build.

<details>
<summary>Configure signing for a new repository</summary>

Use the existing signing key for updates. Only generate a new key for a new distribution. Enter your own repository name when prompted.

On your own computer with a JDK and authenticated GitHub CLI, run this once in Bash. Choose a strong unique password at the prompt. Keep an encrypted backup of the keystore and password. Replacing the key breaks Android updates. Base64 is only an encoding, so keep it private too.

```bash
(
  set -eo pipefail
  umask 077
  read -rp "Target GitHub repository (owner/name) " repo
  [[ "$repo" == */* ]] || exit 1
  key="$HOME/lyd-dev.p12"
  if [[ ! -e "$key" ]]; then
    keytool -genkeypair -storetype PKCS12 -keystore "$key" -alias lyd-dev \
      -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=Lyd Gimbal Dev"
  fi
  base64 < "$key" | tr -d '\r\n' | gh secret set DEV_KEYSTORE_BASE64 --repo "$repo"
  gh secret set DEV_KEYSTORE_PASSWORD --repo "$repo"
)
```

Enter the same password at the final prompt. The workflow expects the private key under alias `lyd-dev`. Verify it locally with `keytool -list -v -keystore "$HOME/lyd-dev.p12" -alias lyd-dev` and look for `PrivateKeyEntry`.

| Actions secret | Required value |
| --- | --- |
| `DEV_KEYSTORE_BASE64` | Base64 of the complete keystore file. An exported X.509 certificate alone cannot sign an APK. |
| `DEV_KEYSTORE_PASSWORD` | The shared keystore and private key password. |

If either secret is missing, the workflow builds the unsigned APK and skips publication. After configuring both secrets, select **Actions → Dev APK → Run workflow** on `main`.

</details>
