# VYORA Runner — Android source (v0.1.0)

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
2. Standalone runner: supply legal/open-source Android ARM64 Bionic-linked PIE executable Node.js >=22.12.0, compatible dependent .so files, complete npm package directory (bin/npm-cli.js plus node_modules), optionally FFmpeg Android ARM64 PIE. Run `scripts/install-runtime.sh /path/node /path/npm /path/ffmpeg /path/libs` (last two arguments optional). Include the original runtime licenses. Then assemble again. The native executable is installed in the APK's extracted native library directory, not copied from arbitrary writable storage. The app invokes it through ProcessBuilder. Desktop Linux/glibc binaries are not compatible.
   
A custom Android Node distribution must be built/tested separately, e.g. Node upstream android-configure/NDK. Android support is not guaranteed upstream; verify binary on an actual device and check NDK/backtrace compatibility. See https://github.com/nodejs/node/blob/main/android_configure.py and https://github.com/nodejs/node/issues/58505. FFmpeg needs its own Android build and licensing compliance. Do not take native files from proprietary reference APK without permission.

## Build via GitHub Actions
1. Create an empty repo, upload all files including hidden .github/workflows/build.yml.
2. If you want actual runtime, stage native/npm files first. Large runtime binaries may require a suitable licensed distribution/artifact strategy.
3. GitHub > Actions > Build Android APK > Run workflow. Optionally check build_node to attempt the experimental upstream Node v22.22.0/NDK cross-build (can take a long time or fail; no FFmpeg; not tested here). The default is preview-only unless you supplied a runtime.
4. Download the debug APK artifact after the workflow succeeds. It will explicitly warn if runtime is absent.
A website-to-APK converter does not compile this native project.

## VYORA MD compatibility (audited against the original source ZIP)
The reference is the original **VYORA MD v3.4.0** source, not the renamed duplicate. It declares Node.js `>=22.0.0` and uses ESM. The Runner's experimental Node build targets Android ARM64; this only solves the JavaScript engine, not native npm modules.

Known compatibility gates found in the original source:
- `sharp` is a top-level import in `src/handler.js`; a missing or incompatible binary can prevent the bot from starting before any plugin is used. It is also imported by `src/lib/vyora-socket.js`.
- `@ffmpeg-installer/ffmpeg` and `fluent-ffmpeg` are imported by `src/lib/vyora-socket.js`; the npm FFmpeg installer must not be assumed to provide an Android executable.
- `@napi-rs/canvas` is used by multiple plugins and level/sticker features. These N-API binaries must match Android ARM64/Bionic; desktop Linux binaries are not interchangeable.
- The bot uses `@whiskeysockets/baileys` 6.7.24 and a local `vyora` shim. Those JavaScript packages still need runtime/network smoke tests after installation.
- Plugin loading is dynamic, so some native modules may fail only when the relevant plugin is imported or invoked.

Recommended validation order:
1. Build and test the Android ARM64 Node executable on a real ARM64 device; confirm `node -v` reports >=22.0.0.
2. Run a tiny ESM script and a child-process/stdin smoke test before attempting npm.
3. Attempt dependency installation and record which packages resolve Android ARM64 binaries. Do not copy Linux prebuilds into the APK.
4. Make native-dependent features optional/lazy only where the source can safely degrade; do not silently disable core WhatsApp connection, database, or security behavior.
5. Test bot startup, pairing, reconnect, messaging, and then native-dependent plugins individually. Keep session/database backups private.

A successful Android APK compile does not mean the VYORA bot can run. Until these gates pass, this project remains a UI preview with no bundled Node/npm runtime.\n\nThe console is not a full PTY/terminal emulator. Stop terminates the direct child; detached grandchildren may remain. Android battery management may kill background processes; no always-on guarantee. No automatic restart, CPU/RAM process monitor or auto-backup in this first version.

## Smoke test (after actual device build)
- Import a trusted ZIP containing package.json and index.js. Use `examples/smoke-test.zip`.
- Test Node -v, start, send a line in stdin, stop.
- Switch project, test editor/backup. Verify ZIP has DB/session when present.
- Install a pure JavaScript dependency; then test bot pairing separately with trusted SC.
WARNING: imported source executes with the runner app's privileges. Run only trusted source, and keep backup/session private.
