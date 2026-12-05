# Kitty

Share the subscriptions you pay for (Spotify, Google One, Netflix…) and get everyone's share back.
Android app (Kotlin, Jetpack Compose, Material 3). No server of its own: Firebase Auth + Firestore on the free plan,
updates from GitHub releases.

- **Owner** pays the bill, sets the price and split, approves people, confirms payments.
- **Members** see what they owe, pay with one tap (MB WAY, PayPal, Revolut, IBAN…), mark it paid, propose a different
  share, ask to leave, agree to or decline new splits, and chat in each subscription's activity feed.
- Reminders (due soon, overdue) are worked out on each phone; activity notifications are pulled about every 15 minutes
  in the background (every minute while the app is open).
- Invite-only: only emails in the private Firestore doc `config/access` (`creators: [emails]`) can create subscriptions,
  or everyone once `anyoneCanCreate: true`. Edit it in the Firebase console. Everyone else needs an invite code and
  the owner's approval to join.

## Layout

| Path | |
|---|---|
| `android/` | The app. `data/Ledger.kt` derives dues and balances (unit-tested); `data/Repo.kt` is every Firestore read/write. |
| `firebase/firestore.rules` | The permission model; deploy with `firebase deploy --only firestore:rules`. `rules-test.mjs` exercises it. |
| `docs/join/` | GitHub Pages invite page (`https://jpmarcelino.github.io/kitty/join?c=CODE`). |

## Build and release

`android/firebase.properties` (Firebase client config) and the signing key (`~/keystores/kitty.properties`) stay out of git.
The Firebase API key is restricted to this package and signing certificate.

```sh
android/build.sh                    # tests + signed release -> android/artifacts/Kitty.apk
android/publish.sh "what changed"   # bump versionCode/versionName first; makes a GitHub release
```
