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
