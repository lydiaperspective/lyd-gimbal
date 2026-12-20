# Lyd Gimbal

Experimental offline Android controller for a Pixel 10 mounted in portrait on a DJI Osmo Mobile 3. The app uses the front camera as a viewfinder. It does not capture video or photos.

## First run

1. Balance and secure the phone, put the gimbal on a stable stand with room to move, power it on and disconnect other controllers. Enable Bluetooth.
2. Open Lyd Gimbal. Allow Camera, tap **Connect**, allow Nearby devices and select your Osmo. The picker lists connectable devices advertising an Osmo, DJI or OM3 name for 20 seconds.
3. Check the arrows one tap at a time. Each requests a small relative movement. Use **Reverse pan** or **Reverse tilt** if needed. For the mirrored front camera, check that the right arrow points the camera toward a face on the right of the preview, bringing it closer to center. Check both axes before following. If the gimbal ignores the arrows, leave Follow off.
4. Stand alone in view. Check that the mint ring follows your face, then tap **Follow me**. Move slowly at first. If it moves away, tap **Stop** and check axis reversal. Stop ends new commands. A step already sent may finish. Leaving the app closes the camera and connection.

Follow uses Android Camera2 face metadata. It pauses when there is no single confident detection and resumes on the next single face, which could be someone else. There is no identity matching. Stop before someone else enters. The camera driver decides whether to use dedicated hardware. If the front camera exposes no face detection, only manual controls work.

## Compatibility

No hardware test yet. Connected means Android found a writable FFF5 characteristic under service FFF0 and negotiated an ATT MTU of at least 24. It does not confirm motor response. Some firmware may require additional initialization or a different protocol. There is no DJI account, activation or firmware support.

The experimental DUML 04/14 relative angle format is based on community findings for [Mobile 2](https://github.com/Guilhermecorrea77/osmo-mobile-remote) and [OM SE](https://github.com/lipangza/osmo-face-follow). Each request is capped at two degrees per axis and sent at most every 165 ms. Busy writes are dropped. No velocity stream is used.

## Privacy and build

No internet or location permission, DJI SDK, third-party runtime dependencies, analytics, saved frames or background service. Bluetooth commands go directly to the selected device.

Open the project in Android Studio with SDK 35, JDK 17 and Gradle 8.9, or run `gradle :app:assembleDebug` with that setup. Requires Android 13+. To run the standalone motion checks from the repository root:

```sh
mkdir -p build/check
javac -d build/check app/src/main/java/dev/lyd/gimbal/Motion.java tests/Check.java
java -cp build/check dev.lyd.gimbal.Check
```

## Development updates via Obtainium

On your own computer with a JDK and authenticated GitHub CLI, run this once in Bash. Choose a strong unique password at the prompt. Keep an encrypted backup of the keystore and password. Replacing the key breaks Android updates. Base64 is only an encoding, so keep it private too.

```bash
(
  set -eo pipefail
  umask 077
  repo=lydiaperspective/lyd-gimbal
  key="$HOME/lyd-dev.p12"
  if [[ ! -e "$key" ]]; then
    keytool -genkeypair -storetype PKCS12 -keystore "$key" -alias lyd-dev \
      -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=Lyd Gimbal Dev"
  fi
  base64 < "$key" | tr -d '\r\n' | gh secret set DEV_KEYSTORE_BASE64 --repo "$repo"
  gh secret set DEV_KEYSTORE_PASSWORD --repo "$repo"
)
```

Enter the same password at the final prompt. For manual setup, use the keytool command above with the same key path. Paste the single-line output of `base64 < "$HOME/lyd-dev.p12" | tr -d '\r\n'` into [Actions repository secrets](https://github.com/lydiaperspective/lyd-gimbal/settings/secrets/actions) as `DEV_KEYSTORE_BASE64`. Add the password as `DEV_KEYSTORE_PASSWORD`. Never commit either value.

Run [Dev APK](https://github.com/lydiaperspective/lyd-gimbal/actions/workflows/dev.yml) on main. Pushes to main affecting app code, tests, settings or the workflow also trigger builds. Missing secrets skip publication. Each new run increments the Android version code and creates a matching GitHub prerelease when signed. Use a fresh run for a new version.

In Obtainium choose **Add app**, enter `https://github.com/lydiaperspective/lyd-gimbal`, enable **Include prereleases** and add the app. If prompted, select Lyd-Gimbal-dev.apk. Uninstall the original test APK once before installing the first signed build because its signature differs. Subsequent builds use the same app ID and signing key.
