# Building Wavecast 1.3

Use JDK 17 and an Android SDK containing platform 36 and Build Tools 35.0.0. Set `ANDROID_HOME` to your SDK. The checked-in Gradle wrapper downloads Gradle 8.13 and verifies its checksum.

## Build and test

On macOS or Linux, run these commands from the repository root.

```sh
sh gradlew assembleCompact testDebugUnitTest
sh gradlew connectedCompactAndroidTest
```

On Windows, use `gradlew.bat` in place of `sh gradlew`. The second command needs a connected Android device or emulator. You can also open the project in Android Studio.

The compact build uses R8 to remove unused library code. The APK is written to `build/outputs/apk/compact/Wavecast-compact.apk`. For an unshrunk build, run `sh gradlew assembleDebug`. Both variants use the local Android debug keystore and disable debugging. The public APK uses the original local signing key, which is excluded from this repository. A self-built APK signed by a different key cannot update an existing installation.

## Offline speech

All three files in `model/` are needed. The build joins them into the unmodified English Vosk model and checks the result against the original SHA-256. This avoids a separate model download on first launch. See [credits](src/main/assets/NOTICE.txt) and [third-party license](LICENSE-Apache-2.0.txt).

## Optional lossless repacking

The release APK also uses Zopfli to recompress DEFLATE streams. Run these commands with Python 3.12, an isolated Python environment, and Android Build Tools on PATH. The final signing command prompts for the password of your own keystore.

```sh
python -m pip install zopfli==0.4.3
original=build/outputs/apk/compact/Wavecast-compact.apk
python tools/repack.py "$original" build/repacked.apk
zipalign -f -P 16 4 build/repacked.apk build/aligned.apk
apksigner sign --ks /path/to/your.keystore --v1-signing-enabled false --out build/Wavecast.apk build/aligned.apk
apksigner verify --verbose build/Wavecast.apk
zipalign -c -P 16 4 build/Wavecast.apk
python tools/repack.py --verify-only "$original" build/Wavecast.apk
```

Repacking discards the original APK signature, so sign again before installation. The verification step compares the list of files and every decompressed byte with the compact build.
