# Architecture

## Data layout

All app data lives under `filesDir/hub/` in four folders (`Store.Folder`):

| Folder | Content |
|---|---|
| INBOX | Imported originals, never modified |
| AI | Markdown copies produced by "Make AI-ready" |
| ANSWERS | Model replies |
| DOWNLOADS | Media and articles from links |

Names are made unique on import. Zip archives are extracted with zip-slip protection.

## Modules (`app/src/main/java/app/hub/`)

| File | Role |
|---|---|
| `HubApp.kt` | Application class. Initializes Prefs, Store, PDFBox and YoutubeDL/FFmpeg (background thread). |
| `Prefs.kt` | API key, model, default prompt, auto-send flag (SharedPreferences). |
| `Store.kt` | Folder layout, `importUri`, unique names, zip extraction, `saveNote`. |
| `Convert.kt` | `toText` (pdf via PDFBox, docx, html via jsoup, md/txt/log/code), `bundle`, UTF-8-safe `chunk`, `htmlToMd`. |
| `OpenRouter.kt` | Chat-completions call over `HttpURLConnection`. |
| `Downloader.kt` | `media`, `update`, `article`, `saveLink`. |
| `WorkService.kt` | Foreground service (dataSync) so long jobs survive leaving the app. Begin/end counters. |
| `Hub.kt` | Shared state (`log`, `busy`, `rev`, `progress`) and actions: `copy`, `makeAiReady`, `ask`, `link`, `shareFiles`, `open`, `saveToDevice`. |
| `ShareActivity.kt` | Receives `SEND` and `SEND_MULTIPLE` for `*/*`; import then action screen. |
| `MainActivity.kt`, `Ui.kt` | Compose UI: five tabs, file rows, editor, settings, share screen. |

## Flows

**Share**: share intent, `ShareActivity`, `Store.importUri` into INBOX, action screen.

**AI-ready**: file, `Convert.toText`, `Convert.bundle`/`chunk` (UTF-8-safe parts), written to AI as Markdown. Original untouched.

**Ask AI**: file, `toText` (capped at about 200 KB), plus prompt, `OpenRouter` call inside `WorkService`, reply saved to ANSWERS.

**Link**: URL, `Downloader.media` (yt-dlp + ffmpeg) or `article` (jsoup to Markdown), saved to DOWNLOADS.

## Android integration

- Permissions: INTERNET, FOREGROUND_SERVICE, FOREGROUND_SERVICE_DATA_SYNC, POST_NOTIFICATIONS.
- `extractNativeLibs=true` and `useLegacyPackaging=true` (needed by the bundled yt-dlp/ffmpeg binaries).
- FileProvider authority `${applicationId}.files` for sharing out; MediaStore Downloads for "save to device" (Android 10+).
- Application id `app.hub`; only `arm64-v8a` packaged.

## Privacy

Nothing leaves the device unless the user taps an AI action (or enables auto-send). The API key is stored in app preferences only. No analytics.

## Planned

Gemini audio transcription, share-crash-log button, fixed debug keystore, move to a dedicated repository.
