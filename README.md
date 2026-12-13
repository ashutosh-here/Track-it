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
- Changelog and current state, round by round: [`docs/CHANGELOG.md`](docs/CHANGELOG.md) (start here if you are picking the work up)

## Install

Download the latest tested build on your phone:
[track-it.apk](https://github.com/ashutosh-here/Track-it/releases/download/latest-build/track-it.apk),
then open it (allow installs from your browser or file manager when Android asks).

Every push to `main` builds the app in GitHub Actions. The file you download is a release-type
build (not debuggable), signed with the JAR, v2 and v3 schemes. It replaces that link only when the
unit tests and the full end-to-end run on the emulator pass, and that exact file installs and opens on
Android 16 with 4 KB and 16 KB memory pages. Each run's APK is also under **Actions → Android** as the
`track-it-apk` artifact (and `track-it-debug-apk` for the debug build the tests use).

## Build locally

Needs JDK 17+ and the Android SDK.

```
./gradlew :core:test            # pure Kotlin logic, no Android SDK needed
./gradlew :app:assembleDebug    # APK in app/build/outputs/apk/debug/
```

## Backups

Track-it backs up once a day, at a time you choose, to a folder on the phone, to Google Drive,
or both. In the folder each day is a zip in `Track-it/backups/YEAR/MONTH/`, locked with a
4-digit PIN (AES-256, so 7-Zip or WinRAR opens it too). Zip the whole `Track-it` folder to move
everything to another phone and restore it there with the PIN. The PIN cannot be recovered.
Drive backups have no PIN and need a one-time Google Cloud setup by whoever builds the app; see
[docs/DRIVE_SETUP.md](docs/DRIVE_SETUP.md).

## License

MIT. The bundled fonts Fraunces and Instrument Sans are under the SIL Open Font License 1.1.
