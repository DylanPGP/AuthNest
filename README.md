# AuthNest

Lightweight native Android GitHub client (Kotlin, Jetpack Compose, Material 3) to manage repositories, files, commits, GitHub Actions and releases from a phone, without Termux or a computer.

> **Status: first version, not yet compiled or tested on a device by its author's tooling.** The code was written without access to the Android toolchain, so the first CI run may reveal compile errors. Push it, read the log of the failed step, and fix; see "First build" below.
> The app has **not** had an independent security audit.

## Features

- Fine-grained PAT login (works with classic tokens too), replace / disconnect, username and token expiry shown.
- Permission-aware UI: nothing is assumed. Read access is probed with harmless GET requests; write access is shown as *unknown* and handled when the real operation answers (401, 403, 404, 409, 422 and rate limits are explained).
- Dashboard, repository list/create (private by default)/edit description/delete (type the exact name to confirm).
- File browser: browse, view, create, edit, rename, delete files, create folders (`.gitkeep` placeholder).
- Upload manager: folder (Storage Access Framework), ZIP (safe extraction) or multiple files; structure preview, destination repo/branch (new branches are created from the default branch), commit message, author/committer identity, progress, cancel. Uses the Git Database API (blobs, trees, one commit). Existing files are compared by Git blob hash; conflicts must be explicitly overwritten.
- Sensitive-file scan (`.env`, private keys, keystores, credentials, tokens, passwords, plus content patterns). Flagged files are excluded by default.
- Git identity (app-level only): author/committer name, email, dates, default message, GitHub noreply helper.
- Actions: workflows, runs, jobs, logs, artifact download, run (`workflow_dispatch`), enable/disable, create workflow YAML.
- Releases: list, create (tag, notes, draft/pre-release), upload APK/ZIP/other assets with progress, download and delete assets, delete releases.
- Appearance: system/light/dark, 5 accent colors, background image from the photo picker with opacity, preview before applying.
- Languages: exactly English and Spanish, selectable in Settings.

## Project structure

```
app/src/main/java/com/authnest/app/
  AuthNestApp.kt, MainActivity.kt      app container (manual DI), single activity
  core/                                pure Kotlin: PathSafety (zip-slip), GitHash, SensitiveDetector, Limits
  data/secure/TokenStore.kt            AES-256-GCM key in Android Keystore, ciphertext in SharedPreferences
  data/prefs/                          SettingsStore (non-sensitive prefs), GitIdentity
  data/github/                         GitHubApi (OkHttp), models, GitHubException (error kinds)
  data/upload/                         GitUploader (Git Database API), UploadController (scan, conflicts, upload)
  data/Session.kt                      auth state, user, repositories
  ui/                                  Nav, shared components, theme/, screens/
app/src/test/                          unit tests (path safety, hashes, sensitive files, identity, string parity)
.github/workflows/android-build.yml    CI build
```

## Security decisions

- Token encrypted with a non-exportable Android Keystore key (AES-GCM). Never logged, never in source, never in saved instance state; no HTTP logging interceptor is installed.
- The token is only attached to requests for `https://api.github.com/` and `https://uploads.github.com/` (anything else is refused in code). OkHttp drops the Authorization header when GitHub redirects downloads to storage hosts.
- Cleartext traffic disabled, `allowBackup=false`, only the `INTERNET` permission. Files are read through system pickers; downloads are written through the system "save as" picker.
- No analytics, ads, trackers or custom backend. No GitHub password is ever requested.
- ZIP extraction: entry names are normalized and rejected if absolute or containing `..`; the canonical path must stay inside the temp folder; entry count and total size are capped; `.git`, `__MACOSX`, `.DS_Store` are skipped.
- Uploads never silently overwrite (conflict check + explicit "overwrite"), never silently publish sensitive files, and ask for confirmation (extra warning for public repositories). Branch updates use `force=false`.

## Known limitations

- Uploads run while the app process is alive; there is no WorkManager background service yet (a foreground service would be the next step for very large uploads).
- Files above 30 MB are not sent through the Git Data API (use a release asset instead). Empty repositories: the first file is committed through the Contents API, the rest through the Git Database API.
- Workflow dispatch does not support `inputs` yet. Log viewer shows the last 120,000 characters of a job log.
- Folder renaming is not implemented (files only). Git LFS, submodules and symlinks are not handled.
- Minification (R8) is enabled for release builds and has not been verified; if it breaks, set `isMinifyEnabled = false` in `app/build.gradle.kts`.

## First build (GitHub Actions)

1. Create a repository and push this project to `main`.
2. Open the **Actions** tab. The workflow `Android Build` runs on pushes to `main`, pull requests and manually (**Run workflow**, where you can set the artifact retention in days).
3. The Gradle wrapper jar is not included in the zip; the workflow generates it with Gradle 8.9 if missing. You can commit the generated `gradlew`, `gradlew.bat` and `gradle/wrapper/gradle-wrapper.jar` afterwards.
4. The job runs unit tests, builds `assembleDebug`, then `assembleRelease`, and fails if any step fails.

### Download the APK

Open the workflow run → scroll to **Artifacts** → download **AuthNest-debug** (contains `AuthNest-debug.apk`) and, if built, **AuthNest-release** (`AuthNest-release-unsigned.apk`, or `AuthNest-release-signed.apk` when signing is configured). Unzip and install the debug APK (allow installs from your file manager/browser).

### Optional release signing

Add these repository **Secrets** (Settings → Secrets and variables → Actions). If any is missing, the release APK is simply unsigned and debug still builds:

| Secret | Content |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | your keystore file, base64-encoded (`base64 -w0 release.jks`) |
| `ANDROID_KEYSTORE_PASSWORD` | keystore password |
| `ANDROID_KEY_ALIAS` | key alias |
| `ANDROID_KEY_PASSWORD` | key password |

Never commit keystores or passwords (`.gitignore` already blocks `*.jks`, `*.keystore`, `keystore.properties`). Optionally set the repository variable `ARTIFACT_RETENTION_DAYS`.

## Recommended token permissions

Create a fine-grained token at https://github.com/settings/personal-access-tokens/new and grant only what you use: Metadata (read, automatic); Contents (read/write) for files, uploads and releases; Actions (read/write) for workflows; Administration (write) only for creating/deleting repositories (GitHub may require broader access for creation).

## Logo

`app/src/main/res/drawable-nodpi/authnest_logo.png` and `mipmap-nodpi/ic_launcher.png` are byte-for-byte copies of the provided logo. It is shown without tint, clipping or effects.
