# VYORA Runner — owner signing and safe migration

The normal CI debug APK is a test distribution using the existing debug signing
convention. A fresh CI debug keystore can differ between runs. Do not assume
that two APKs with the same package name can update each other.

In Settings > Runtime Doctor > Kesehatan HP, the SHA-256 certificate fingerprint
is public information. Compare it with the next APK using
`apksigner verify --print-certs new.apk` before installing.

For long-term sideload distribution, Yoga should create and keep a private
release keystore (Android Studio Generate Signed APK, or keytool). Preserve
the same key and alias for future releases, keep an encrypted offline backup,
and never send the keystore or passwords in chat or commit them to the repo.

Optional CI: configure repository Actions secrets
`VYORA_RELEASE_KEYSTORE_BASE64` (base64 of the owner's keystore),
`VYORA_RELEASE_STORE_PASSWORD`, `VYORA_RELEASE_KEY_ALIAS`,
`VYORA_RELEASE_KEY_PASSWORD` privately. Dispatch Build Android APK on main with
release_signed enabled. Keep the default disabled until the owner has secured
the key. For a local build, instead set VYORA_RELEASE_KEYSTORE to a local
keystore path and the other three environment variables, then assembleRelease.
Use the release artifact, not the debug artifact, for future signed updates.

If the installed APK has a different certificate, the first migration to the
new key may require uninstall. Before any uninstall, stop all local bots,
make a verified ZIP backup of each project via Backup ZIP, keep it privately
outside the app, and check its archive contents. A backup can contain active
sessions and personal data; never share it. Panel credentials may need to be
entered again. Do not delete the installed app until the backups are verified.
Restore the project from the ZIP after installation. Whether the saved session
can reconnect depends on the bot and WhatsApp; this is not a guarantee that
pairing will never be required again. Subsequent updates with the same owner
key should preserve app data. Never switch back to a differently signed debug
APK as an update.
