# Track-it

One Android app for both halves of personal money: what you spend and what you own.
It picks up transactions from bank SMS, takes manual entries with categories and
colour-coded tags, imports Axio exports, plans the month around a spending cap and
repeating bills, tracks every kind of asset, and backs itself up, encrypted, to your
own Google Drive every night. Everything stays on the phone.

- Designs: [`design/`](design/README.md) (Warm ink, dark)
- Requirements: [`docs/REQUIREMENTS.md`](docs/REQUIREMENTS.md)
- Implementation design: [`docs/DESIGN.md`](docs/DESIGN.md)
- Testing: [`docs/TESTING.md`](docs/TESTING.md)

## Install

Every push to `main` builds a debug APK in GitHub Actions. Open the latest green run under
**Actions → Android**, download the `track-it-debug-apk` artifact, unzip it and open the APK
on your phone (allow installs from your browser or file manager when Android asks).

## Build locally

Needs JDK 17+ and the Android SDK.

```
./gradlew :core:test            # pure Kotlin logic, no Android SDK needed
./gradlew :app:assembleDebug    # APK in app/build/outputs/apk/debug/
```

## Backups to Google Drive

Backups are encrypted on the phone with your passphrase before they leave it. Saving them
to Google Drive needs a one-time Google Cloud setup by whoever builds the app; see
[docs/DRIVE_SETUP.md](docs/DRIVE_SETUP.md). Without it, backups can go to any folder you
pick on the phone.

## License

MIT. The bundled fonts Fraunces and Instrument Sans are under the SIL Open Font License 1.1.
