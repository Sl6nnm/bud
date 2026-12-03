# Master Project Rules — Sl6nnm/bud (Branch: hub-app)

## 1. Environment & Constraints
- **Host:** Non-rooted Android (`aarch64`) running Termux (Bionic `libc`, no `glibc`).
- **Filesystem:** Keep repos under `$HOME` (`~/projects/bud`). Never run local `gradle` or `./gradlew` on device.
- **No `gradlew` in Repo:** CI runs `gradle --no-daemon --stacktrace assembleDebug` via `gradle/actions/setup-gradle` (Gradle 8.9, Temurin JDK 17).

## 2. App Stack & Dependencies (`app.hub`)
- **SDK & ABI:** `compileSdk = 34`, `targetSdk = 34`, `minSdk = 26`, `abiFilters = ["arm64-v8a"]`, `jniLibs.useLegacyPackaging = true`.
- **Core:** AGP `8.5.2`, Kotlin `2.0.20`, Compose BOM `2024.09.03`, Material 3, `activity-compose:1.9.2`, `core-ktx:1.13.1`, `kotlinx-coroutines-android:1.8.1`.
- **Bundled Libraries:** `com.tom-roush:pdfbox-android:2.0.27.0`, `org.jsoup:jsoup:1.17.2`, `io.github.junkfood02.youtubedl-android:library:0.17.4` + `ffmpeg:0.17.4`.

## 3. Code & Output Conventions
- **Architecture:** MVVM with unidirectional data flow (`StateFlow` + immutable UI state data classes) and Kotlin Coroutines.
- **Security:** Never hardcode API keys, signing keystores, or tokens; inject via GitHub Actions Secrets.
- **Assistant Output:** Brief explanations; complete, drop-in Kotlin/XML/YAML files or clean diffs inside fenced code blocks ready for `cpcode`.
