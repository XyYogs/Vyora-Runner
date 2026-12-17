# VYORA Runner — Android source (v0.3.0)

Original Java/Android UI for managing local Node.js projects. This is a **source project**, not a ready-to-install APK. No code or binary from the supplied reference APK was reused.

## Features implemented in source
- Import a ZIP using Android document picker; rejects path escape and caps expanded size at 2 GiB / 50,000 entries.
- Multi-project selector, package.json main detection, editable entrypoint.
- Start JS directly (CommonJS or ESM as determined by Node); npm install / npm start; stop.
- Live console using process pipes and interactive stdin, foreground service notification.
- Basic file browser/editor and private backup export ZIP (excludes node_modules/.git; includes existing database and session). Stop before backup.
- No accounts, web server, hidden auto-follow, or network upload of project data by the runner itself.

## Important: two build stages
1. UI preview: install Android SDK 35, JDK 17, Gradle 8.9 (AGP 8.7.3), run `gradle assembleDebug`. APK: app/build/outputs/apk/debug/app-debug.apk. Preview allows ZIP import/edit/backup but cannot run JavaScript without native runtime. Java source and Gradle build have not been compiled here.
2. Standalone runner: supply legal/open-source Android ARM64 Bionic-linked PIE executable Node.js >=22.12.0, compatible dependent .so files, complete npm package directory (bin/npm-cli.js plus node_modules), optionally FFmpeg Android ARM64 PIE. Run `scripts/install-runtime.sh /path/node /path/npm /path/ffmpeg /path/libs` (last two arguments optional). Include the original runtime licenses. Run `python3 scripts/patch-npm-android.py app/src/main/assets/npm` before assembly (GitHub Actions applies and tests this automatically), then assemble again. The native executable is installed in the APK's extracted native library directory, not copied from arbitrary writable storage. The app invokes it through ProcessBuilder. Desktop Linux/glibc binaries are not compatible.
   
A custom Android Node distribution must be built/tested separately, e.g. Node upstream android-configure/NDK. Android support is not guaranteed upstream; verify binary on an actual device and check NDK/backtrace compatibility. See https://github.com/nodejs/node/blob/main/android_configure.py and https://github.com/nodejs/node/issues/58505. FFmpeg needs its own Android build and licensing compliance. Do not take native files from proprietary reference APK without permission.

## Build via GitHub Actions
1. Create an empty repo, upload all files including hidden .github/workflows/build.yml.
2. If you want actual runtime, stage native/npm files first. Large runtime binaries may require a suitable licensed distribution/artifact strategy.
3. GitHub > Actions > Build Android APK > Run workflow. Optionally check build_node to attempt the experimental upstream Node v22.22.0/NDK cross-build (can take a long time or fail; no FFmpeg; not tested here). The default is preview-only unless you supplied a runtime.
4. Download the debug APK artifact after the workflow succeeds. It will explicitly warn if runtime is absent.
A website-to-APK converter does not compile this native project.

## VYORA MD compatibility
Android has different native module ABI and OS restrictions. npm install may fail for Sharp, better-sqlite3, NAPI Canvas, FFmpeg installer and other native dependencies; no Android equivalents are bundled. Do not assume a successful APK build makes VYORA MD run. npm requires its full dependency tree and a shell-compatible Android runtime; scripts invoking a node binary by PATH, native addons or child processes may need adaptation. Test `node -v` then a simple ESM/CJS test project before attempting VYORA.
The console is not a full PTY/terminal emulator. Stop terminates the direct child; detached grandchildren may remain. Android battery management may kill background processes; no always-on guarantee. No automatic restart, CPU/RAM process monitor or auto-backup in this first version.

## Smoke test (after actual device build)
- Import a trusted ZIP containing package.json and index.js. Use `examples/smoke-test.zip`.
- Test Node -v, start, send a line in stdin, stop.
- Switch project, test editor/backup. Verify ZIP has DB/session when present.
- Install a pure JavaScript dependency; then test bot pairing separately with trusted SC.
WARNING: imported source executes with the runner app's privileges. Run only trusted source, and keep backup/session private.

## v0.2.2: Android npm lifecycle adapter
Npm's selected JS CLI commands (including prebuild-install and node-gyp) are interpreted by the APK's Node instead of directly executing scripts in writable app data. This retains shell exit codes and lifecycle hooks; it does not supply native addons, Python, a C/C++ toolchain, or FFmpeg. Explicit paths, quoted command names and arbitrary non-JS executables are not covered. The app keeps target SDK 35. Native dependencies still require compatible Android builds or changes to the bot. npm install uses foreground scripts for clearer logs. Start accepts a file name or a simple `node index.js` input (no arbitrary shell arguments). Host integration tests run against the bundled npm distribution; Android device testing is still required.



## v0.3.0
Dashboard, project management and terminal are separate tabs. Project selection is shared.
Live CPU and RAM are estimates from fresh Node telemetry only, not whole-phone readings; RAM is summed RSS (shared memory can be counted twice), CPU 100% equals one core. Uptime is current launched process duration. If Node cannot report, the cards display unavailable. Node preload is local, samples every 1.5 seconds, never transmits telemetry or changes stdin/stdout, and is not used during npm install.
Opt-in auto restart for direct Start only: nonzero process exit, five-second delay, max three retries per user start. Stop cancels pending retries. It is disabled for npm start, npm install and normal exit. It cannot guarantee cleanup of detached descendants or survive Android killing the app.
Export recent terminal text to a chosen private file; the log remains bounded in memory and may contain sensitive session/pairing details. Source/project rename and delete only while idle; backup before deleting.
The cached Node and npm runtime build is unchanged. FFmpeg and native addon toolchain are not bundled. Device/long-running tests are still required. Debug APK signatures can differ between CI builds; back up all projects before installing an APK that cannot update in place.


## v0.3.1: verified backup and damaged ZIP recovery
Stop the bot before selecting Backup ZIP. The app creates a private temporary archive, checks all entries and CRCs, writes the chosen document and compares SHA-256 after reopening the saved file. Wait for "Backup terverifikasi" before deleting anything or uninstalling. The archive includes source and data, excludes node_modules, .git and symlinks, and is bounded to 50,000 entries and 2 GiB uncompressed. Keep it private.
To recover a truncated VYORA MD backup, first import the matching original clean Android Edition source without starting/pairing. Select that project, select the old damaged ZIP, and tap "Pulihkan data backup". Recovery scans only fully readable CRC-checked entries in database, legacy database and session directories, stops at the first invalid entry, and makes a separate project. Session restoration requires a complete registered creds.json; even then other keys may be missing and pairing again may be necessary. Source changes and arbitrary paths are not recovered. The original archive and base project are not modified.
