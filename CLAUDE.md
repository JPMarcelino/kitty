# Kitty: notes for agents
- Android only (`android/`), Gradle + Compose. Build: `android/build.sh`. Release: bump `versionCode`/`versionName` in
  `android/app/build.gradle.kts`, commit, `android/publish.sh "notes"` (GitHub release = in-app update).
- Backend is Firebase project `kitty-38352` (free Spark plan). Rules in `firebase/firestore.rules`: change them together with
  `Repo.kt`, deploy with the Firebase CLI (`~/.local/share/firebase-tools/node_modules/.bin/firebase`).
- Never regenerate `~/keystores/kitty.keystore`; the API key is locked to its SHA-1. Never commit `android/firebase.properties`.
- Money is derived, never stored: dues from cycle + share history, balances from confirmed payments (`Ledger.kt`, tested).
- The `.gitignore`d firebase.properties must exist to build.
