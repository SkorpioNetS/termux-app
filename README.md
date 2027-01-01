# AI Control app

AI Control (the dashboard in Termux, `127.0.0.1:8766`) as an Android app, with Ultron's full page (`127.0.0.1:8770`) inside it.
One Java file, no outside libraries. Every push to this branch builds a signed APK (Actions > "AI Control app").

- Only those two addresses open in the app. Every other link opens in the browser. Plain http works to `127.0.0.1` only.
- Permissions: microphone (both pages), camera (Ultron only), vibration, fingerprint. No storage, contacts, location or backup.
- The AI Control key isn't in here: `aictl-open app` in Termux sends it to the app once.
- "Unlock with fingerprint": the SSH passphrase is encrypted with a key in Android's secure hardware that needs a fingerprint for every use (`askFinger`). It is never in the repo, the APK or a backup, and a newly added fingerprint makes it unusable.
- Signed with the same key as the SkorpioNet Termux build (Actions secrets only, never in the repo; see `skorpio-signing/README.md` on the `skorpio-rounded-keys` branch).
- **This repo is public.** Nothing private goes in here: no dashboard code, addresses, keys or screenshots of real devices.

Notes, install script and the tested APK: `skorpionet-brain/devices/s25-ai-control-app/`.
