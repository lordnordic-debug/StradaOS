# Building StradaOS without Android Studio

The whole project builds from the terminal with the Gradle wrapper that is already in the
repository. You do not need Android Studio, a separate Gradle installation or manual configuration.

## Requirements

- **JDK 17 or newer.** Check with `java -version`.
- **Internet access the first time** (Gradle and the dependencies download themselves).
- An Android SDK. If you do not have one, the repository script installs it.

## One-time setup

```bash
./scripts/setup-android-sdk.sh
```

The script:

1. downloads the official Android command-line tools;
2. accepts the licences;
3. installs `platform-tools`, `platforms;android-35` and `build-tools;35.0.0`;
4. writes `local.properties` with the SDK path.

If you already have the SDK, set `ANDROID_HOME` (or pass the path as an argument) and the script
reuses it:

```bash
./scripts/setup-android-sdk.sh "$HOME/Library/Android/sdk"
```

## Build

```bash
./gradlew assembleDebug        # test APK: app/build/outputs/apk/debug/
./gradlew installDebug         # builds and installs on the connected device (adb)
./gradlew lintDebug            # static analysis
./gradlew clean                # deletes build/
```

On Windows use `gradlew.bat` instead of `./gradlew`.

## Google Play build

The Play build is compiled with `-Pplay`. It changes `targetSdk`, `minSdk` and adds the billing
library:

```bash
./gradlew assembleRelease -Pplay -Pandroid.useAndroidX=true
```

## Signing

The release APK is signed only when these environment variables are defined (GitHub Actions does
this). Without them the APK stays unsigned, which is what F-Droid needs:

```bash
export STRADAOS_KEYSTORE=/path/to/release.jks
export STRADAOS_KEYSTORE_PASSWORD=…
export STRADAOS_KEY_ALIAS=…
export STRADAOS_KEY_PASSWORD=…
./gradlew assembleRelease
```

## Troubleshooting

| Symptom | Fix |
| --- | --- |
| `SDK location not found` | Run `./scripts/setup-android-sdk.sh` or create `local.properties` with `sdk.dir=…`. |
| `Unsupported class file major version` | Use JDK 17 or newer (`java -version`). |
| The first build takes a long time | Gradle downloads the wrapper, AGP and Kotlin. Later builds are incremental. |
| `Permission denied: ./gradlew` | `chmod +x gradlew`. |
