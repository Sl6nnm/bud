# Master Project Rules — Sl6nnm/bud (Branch: sentinel)

## 1. Environment & Constraints
- **Host:** Non-rooted Android (`aarch64`) running Termux (Bionic `libc`, no `glibc`).
- **Filesystem:** Keep all repositories and temp files under `$HOME` (`~/projects/bud`, `$PREFIX/tmp`). Never place repos in `/sdcard`.
- **Shebangs & Binaries:** Never assume `/bin/bash` or `/usr/bin/python3`; use `$PREFIX/bin` or `env`. Avoid suggesting `glibc`-only CLI wrappers or heavy background daemons.

## 2. Build & CI Pipeline
- **Zero Local Gradle:** Do NOT instruct running `./gradlew` locally on the phone.
- **Remote CI:** All compilation, linting, and unit tests run on GitHub Actions (`ubuntu-latest`) via `.github/workflows/android.yml` using `actions/checkout@v4`, `actions/setup-java@v4` (Temurin JDK 17/21), and `android-actions/setup-android@v4`.
- **Deliverable:** Every push to `main` or `sentinel` builds `app-debug.apk` and uploads it as a GitHub Actions artifact for direct installation on Android.

## 3. Tech Stack & Code Conventions
- **Language & UI:** Kotlin, Jetpack Compose, Material 3 (`dynamicDarkColorScheme` / `dynamicLightColorScheme` where supported).
- **Architecture:** MVVM with unidirectional data flow (`StateFlow` + immutable UI state data classes), Kotlin Coroutines, and clean separation between UI, domain, and data layers.
- **Security:** Never hardcode API keys, signing keystores, or tokens in source or `local.properties`; inject secrets strictly via GitHub Actions Secrets or `BuildConfig` env vars.

## 4. Assistant Output Format
- Keep explanations brief and mobile-scannable.
- Output complete, drop-in Kotlin/XML/YAML files or clean unified diffs inside fenced code blocks ready for `cpcode` clipboard copy.
