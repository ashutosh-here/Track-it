# Google Drive backups: one-time setup

Track-it saves encrypted backups to Google Drive through Google's own sign-in. Google only
allows that for an app it knows about, so the owner of a build registers it once. Until this
is done, the Backup screen offers a folder on the phone instead (pick any folder, including
one that the Google Drive or Files app syncs).

You need a Google account and about ten minutes.

1. Open the Google Cloud console at https://console.cloud.google.com and create a project,
   for example `track-it`.
2. Under **APIs and services > Library**, enable the **Google Drive API**.
3. Under **APIs and services > OAuth consent screen**, choose **External**, give the app a
   name and your email, and add the scope `https://www.googleapis.com/auth/drive.file`.
   This scope only lets the app see files it made itself. Add your own Google account as a
   test user.
4. Under **APIs and services > Credentials**, choose **Create credentials > OAuth client ID**,
   type **Android**, and enter:
   - Package name: `app.trackit`
   - SHA-1 certificate fingerprint of the key that signs the APK. For the APK built by
     this repository's CI (signed with the shared debug key in `app/signing`), it is:
     `B8:CF:12:FD:A3:50:78:53:0C:61:B5:E4:50:A9:E3:BB:3B:89:68:49`
     If you sign with your own key, get its SHA-1 with
     `keytool -list -v -keystore your.keystore`.
5. Save. Nothing needs to go into the app: Google matches the package name and certificate.
   It can take a few minutes to start working.

Then in Track-it open **Settings > Encrypted backup > Save to > Google Drive** and pick your
account. Backups go into a `Track-it backups` folder in your Drive.

The passphrase and recovery key never leave the phone. Google only ever sees encrypted files.
