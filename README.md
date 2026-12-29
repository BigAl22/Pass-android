# New Android Pass

A fork of [pass](https://www.passwordstore.org/), the standard unix password manager by Jason A.
Donenfeld, with an app for Android in the flat style of Windows 10. Both use the same files, so a
store can be shared between a phone and any computer with `pass`.

| Folder | Content | License |
| --- | --- | --- |
| `src`, `man`, `contrib`, `tests` | The original pass, unchanged | GPL-2.0-or-later, see `COPYING` |
| `android/core` | Store, encryption, synchronisation and generators, without a user interface | GPL-3.0-only, see `LICENSE` |
| `android/app` | The app | GPL-3.0-only, see `LICENSE` |

The app contains work from [Android Password Store](https://github.com/agrahn/Android-Password-Store)
(GPL-3.0-only) and the long word list of the Electronic Frontier Foundation (CC BY 3.0 US). It is not
affiliated with the authors of pass or Android Password Store.

## How entries are protected from damage

* An encrypted entry is checked before it replaces the previous one, and it is replaced in one step.
  If the encryption fails, or the phone turns off, the previous version is still there.
* Synchronising never merges the content of encrypted files. If an entry was changed on both sides,
  both versions are kept.
* A damaged file from the server never replaces an intact one, and damaged files are never sent.
* The page *Health* finds damaged entries and restores them from the history.

## Building

Needs a JDK 21 and the Android SDK 37.

    cd android
    ./gradlew :core:test :app:testDebugUnitTest   # also draws all screens into app/build/screens
    ./gradlew :app:assembleDebug
    interop/run.sh                                # compares the app with the real pass and gpg
