# Build Information

## Project Information
  - **Project Name:** Cardex
  - **Package Name:** com.rootminusone8004.cardex

## Build Environment
  - **Android Studio** or **IntelliJ IDEA** with Android support
  - **Gradle Version:** 8.12 (wrapper)
  - **Java Version:** 17
  - **Kotlin Version:** 2.0.21

## SDK and tools
  - **compileSdkVersion:** 35
  - **minSdkVersion:** 24 (git sync is offered on API 26 and newer)
  - **targetSdkVersion:** 35

## Gradle
  - **AGP Version** = "8.7.3"
  - **KSP Version** = "2.0.21-1.0.28"

## Dependencies
  - `androidx.core:core-ktx:1.15.0`, `androidx.appcompat`, `androidx.activity:activity-ktx:1.9.3`
  - `org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0`, `kotlinx-coroutines-play-services`
  - `androidx.room:room-runtime:2.6.1`
  - `androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7`
  - `androidx.lifecycle:lifecycle-livedata-ktx:2.8.7`
  - `com.google.android.material:material:1.12.0`
  - `io.coil-kt:coil:2.7.0`
  - `androidx.camera:camera-camera2:1.4.2`, `camera-lifecycle`, `camera-view`
  - `androidx.exifinterface:exifinterface:1.4.1`
  - `cz.adaptech.tesseract4android:tesseract4android:4.9.0` (from JitPack, limited to this group in `settings.gradle`)
  - `org.eclipse.jgit:org.eclipse.jgit:5.13.3.202401111512-r` (git sync; the 5.13 line still runs on Java 8 APIs, and needs Android 8.0, so sync is offered only there)
  - `androidx.work:work-runtime-ktx:2.10.0`
  - Test only: `org.json:json:20240303` (Android's own `org.json` is a stub in local unit tests)
  - Bangla Tesseract model: `app/src/main/assets/tessdata/ben.traineddata` from [tessdata_fast](https://github.com/tesseract-ocr/tessdata_fast)
  - `com.google.android.gms:play-services-mlkit-text-recognition:19.0.2`

## Build Status
  - **Success:** Yes
  - **Unit tests:** 39, all passing
  - **APK size:** release about 9.9 MB (ARM only), debug about 21 MB (adds x86_64, unshrunk)

---

## Build Instructions

### Common steps

1. **Clone the repository**
    - Make sure [git](https://git-scm.com) is installed.

    ```bash
    sudo pacman -S git
    ```

    - Open a terminal and clone the project repository:

    ```bash
    $ git clone "https://github.com/rootminusone8004/Cardex"
    $ cd Cardex
    ```

### Android Studio / IntelliJ IDEA

1. **Install prerequisites**
    _Notice_: The commands given apply for *Arch Linux and its derivatives*.

    - [Android Studio](https://developer.android.com/studio) (AUR: `android-studio`) or [IDEA](https://www.jetbrains.com/idea) set up for Android development.
    - Java Development Kit (JDK) 17: here, [openjdk](https://openjdk.org) is used.

    ```bash
    sudo pacman -S jdk17-openjdk
    ```

2. **Open the project**
    - Select the option of opening an existing project.
    - Navigate to the cloned project repository and select it.

3. **Sync project with gradle files**
    - After the project opens, sync it with gradle files.

4. **Run**
    - Connect a device with Google Play services (or use an emulator image with Google Play) and run the `app` configuration.

### Command line

```bash
$ ./gradlew testDebugUnitTest   # unit tests: card detection, image clean-up, OCR merging, parsing, sync
$ ./gradlew assembleDebug       # app/build/outputs/apk/debug/app-debug.apk
$ ./gradlew assembleRelease     # signed with keystore.properties or app/release.jks if present, else the debug key
```

### Tests

All tests run on the desktop JVM; no device is needed.
  - `scan/`: edge detection on synthetic scenes, the steadiness tracker, the lighting clean-up, merging of the two OCR engines, and the card parser (English, Bangla, noisy text).
  - `sync/GitSyncTest`: two simulated devices syncing through a real git repository in a temporary folder: first upload, joining with the passphrase, edits, deletions, wrong and changed passphrases, tampered files, and a check that no plain text reaches the repository.

### First build

The first build downloads the dependencies, including Tesseract4Android from JitPack (about 13 MB), which can be slow. Later builds use Gradle's cache.

### Database

The Room schema is exported to `app/schemas/`. Version 2 adds a lasting `uid` for every card and a `deleted_cards` table for sync; `CardDatabase.MIGRATION_1_2` upgrades version 1 databases.

### Native libraries

Tesseract ships native code. Release builds include only `arm64-v8a` and `armeabi-v7a` (phones); debug builds add `x86_64` so they run on emulators.

### Shrinking

Release builds are shrunk with R8. `app/proguard-rules.pro` keeps the Room entities, the Tesseract and Leptonica classes used by native code, and JGit's class names (its messages are found by class name and filled in by reflection).

### Release signing

The release build looks for a keystore in this order:
  1. `keystore.properties` in the project root (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`)
  2. `app/release.jks` or `app/cardex.jks`, with passwords from `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`

Without either, it falls back to the debug key.

### Versioning

The version name comes from, in order: the `-PversionName` property, an exact `v*` git tag, a version in the latest commit message (for example `v0.1.0`), or the top entry of `CHANGELOG.md`. The version code is `major * 10000 + minor * 100 + patch`.

### Continuous integration

`.github/workflows/release.yml` runs the unit tests, builds a signed release APK and publishes a GitHub release for pushes to `main`, `master` and `v*` tags. Configure these repository secrets for signing: `RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`.

Git hooks in `.githooks` (enabled automatically by the first Gradle build) keep the README release badge in sync with `CHANGELOG.md` and version commits.
