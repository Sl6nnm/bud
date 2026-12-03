# Hub

A standalone Android app that is the single place you share anything to: PDFs, zips, text, links.
It stores the original untouched, can make an AI-ready Markdown copy on demand, can send files to
OpenRouter, and can download videos and articles from links.

> Private project. Do not make this repository public: the release contains a debug-signed APK.

## Problem

Android's share sheet and "Open with" dialog ask the user to pick an app every time.
Goal: one app that accepts every share, keeps originals unaltered, prepares files for AI chats that
limit attachments, and downloads media from links (yt-dlp / SealPlus style).

## How it is used

1. Share any file, several files, text or a link to **Hub** (pin it first in the share sheet).
2. Pick an action:
   - **Ask AI now**: sends the converted text plus the default instruction to OpenRouter. The answer is saved under Answers.
   - **Make AI-ready (Markdown)**: writes a Markdown copy (split into parts) under AI/Prepared. The original stays in Inbox.
   - Do nothing: the item stays in Inbox.
   - ZIP archives stay in Inbox; their contents are extracted as derived files under AI/Extracted.
3. Links: choose video, audio or article. Results appear under Downloads.
4. From any tab: open, copy, share (FileProvider) or save to device (MediaStore Downloads). Inbox originals are read-only; editing creates a separate copy under AI/Prepared. Derived files can be deleted after confirmation.
5. Settings: OpenRouter key, model id (default `openrouter/auto`), default instruction, auto-send (off by default, about 200 KB cap), yt-dlp update.

## How it is built (workflow)

There is no Android SDK on the authoring machine, so GitHub Actions is the compiler.

1. Source is written locally and pushed to the `hub-app` branch of `Sl6nnm/bud` (orphan branch, `main`/default branch untouched).
2. `.github/workflows/build.yml` runs on every push to `hub-app` and on manual dispatch:
   Java 17, Gradle 8.9, `assembleDebug`, uploads artifact `hub-debug-apk`, then publishes release `hub-app-latest` with `Hub.apk`.
3. The release is downloaded in a browser logged in to GitHub (private repo) and installed.
4. Crashes or defects are reported, fixed in source, pushed, rebuilt.

## Stack

Kotlin 2.0.20, AGP 8.5.2, Gradle 8.9, Jetpack Compose (Material3 BOM 2024.09.03), compileSdk 34, minSdk 26, arm64-v8a only.
Libraries: youtubedl-android 0.17.4 (+ffmpeg), pdfbox-android 2.0.27.0, jsoup 1.17.2.

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for modules and data flow.

## Known limitations

- Audio (for example WhatsApp `.opus` voice notes) is imported but not converted to text yet. Planned: Gemini transcription.
- Debug builds from CI may be signed with a different key each run, so installing over an older build can fail until a fixed keystore is committed.
- Runtime testing on a device is in progress; only share and import have been confirmed.
