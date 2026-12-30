# Google Play

Rules this project follows, so that it can be published:

* Only `INTERNET`, `USE_BIOMETRIC` (with `USE_FINGERPRINT` for old phones) and `ACCESS_LOCAL_NETWORK` are
  requested, the last one only when the user connects to a server at home. No accessibility service, no
  `QUERY_ALL_PACKAGES`, no `MANAGE_EXTERNAL_STORAGE`. Files are opened with the system's file picker.
* Autofill uses `AutofillService`.
* The only native library is `libandroidx.graphics.path.so` from Compose, which is aligned for 16 KB
  pages. Check this again after adding a library: `zipalign -c -P 16 4 app.apk`.
* The themes and the icon do not use names or designs of other brands.
* The app can be tried without a key or a server: *Start new* creates both. Tell this to the reviewers.
* No analytics, no advertising. Data only goes to the server that the user enters.

To decide before the first upload, because it cannot be changed later: `applicationId` in
`app/build.gradle.kts`.

To do before the first upload:

* Check the name in `strings.xml`. The store allows 30 characters. "pass" is the name of the original
  program, so say in the description that the app is not made by its author. "Android" and "Unix" are
  trademarks, which matters if the description uses them.
* A signing key, a privacy policy, a description and screenshots.
* A public repository with the source code, linked in the app and the description (GPL).
* For a new personal developer account: 12 testers for 14 days.

A few times a year: update `targetSdk` and the libraries, and look up the libraries at https://osv.dev.
JGit has to stay on 5.13.x, later versions need Java features that Android lacks.
