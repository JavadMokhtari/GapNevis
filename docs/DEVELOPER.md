# Developer guide

[فارسی](DEVELOPER.fa.md)

## Build

You need JDK 17+, the Android SDK, NDK 28.2.13676358, rustup (the toolchain is pinned in `rust/rust-toolchain.toml`) and:

    cargo install cargo-ndk --version 4.1.2 --locked

Then:

    ./gradlew assembleDebug      # installs as "Dictation debug", next to the release app
    ./gradlew assembleRelease    # unsigned: see Signing

## Test

    scripts/fetch-test-model.sh                       # about 32 MB, SHA-256 checked
    (cd rust && cargo test --release --locked)        # transcribes the sample WAV
    ./gradlew testDebugUnitTest
    ./gradlew connectedDebugAndroidTest               # arm64 device

The sample `jfk.wav` is from John F. Kennedy's 1961 inaugural address (public domain), taken from the whisper.cpp samples, SHA-256 `59dfb9a4acb36fe2a2affc14bacbee2920ff435cb13cc314a08c13f66ba7860e`.

## Signing

Android refuses unsigned APKs with "App not installed". Create your key once, back it up in two places and never commit it:

    keytool -genkeypair -keystore release.jks -alias dictation -keyalg RSA -keysize 4096 -validity 10000
    base64 -w0 release.jks        # macOS: base64 -i release.jks

In GitHub, under Settings → Secrets and variables → Actions, add `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and, if it differs from the store password, `KEY_PASSWORD`.

CI then produces these artifacts:

| Artifact | Use |
|---|---|
| `release-apk` | Install this. A file name containing `TEST-SIGNED` means no key was configured: fine for trying, never for publishing. |
| `release-unsigned-NOT-INSTALLABLE` | For signing on your own machine. |
| `debug-apk` | Debug build. Each run uses a new key, so uninstall the previous one first. |

Android also refuses an update signed with a different key: uninstall the old app first (this deletes downloaded packs).

To sign locally, use `apksigner` from build-tools **34.0.0** (F-Droid cannot verify signatures made by 35 and later):

    "$ANDROID_HOME/build-tools/34.0.0/apksigner" sign --ks release.jks --out dictation.apk app-release-unsigned.apk

## Configuration

| To change | Edit |
|---|---|
| App name | `app_name` in `res/values/strings.xml` and `res/values-fa/strings.xml`; `fastlane/**/title.txt` |
| Application ID (**before the first release; permanent**) | `applicationId` in `app/build.gradle.kts`; rename `docs/fdroid/org.example.dictation.yml`. Leave `namespace` as it is. |
| Developer name, repository URL | `res/values/config.xml`. The name appears in About; the URL adds "Source code" and "Report a problem". |
| Default UI language | `uiLanguage` in `Settings.kt` |
| Default button size, color, visibility | `Settings.kt` |
| Color swatches | `swatches` in `ui/SettingsScreen.kt` |
| Icons | `res/drawable/ic_*.xml`, `res/mipmap-anydpi-v26/ic_launcher.xml` |
| Download source | `ModelSource.DEFAULT` |
| Language pack list | `scripts/gen-catalog.py <folder of .tzf.gz> <revision>`, then `scripts/verify-catalog.py`. Download the files from Hugging Face, not GitHub: the gzip files differ. |
| Speech engine | `scripts/update-tinyasr.sh` |

To add an interface language: add `res/values-xx/strings.xml` and offer it in the language lists in `ui/SettingsScreen.kt` and `ui/Onboarding.kt`.

## Layout

| Path | Contents |
|---|---|
| `app/.../service` | Accessibility service, floating button, recording, text insertion |
| `app/.../editor`, `audio` | Transcribe screen state, audio file decoding and resampling |
| `app/.../ui` | Compose screens |
| `app/.../models` | Language pack catalog and downloads |
| `rust/core` | Engine wrapper exposed to Kotlin through UniFFI |

## How it behaves

- Recording runs inside the accessibility service, without a foreground service. Confirmed on a Samsung SM-S731B (API 37); test other devices.
- Text is inserted through the accessibility input connection (Android 13+), then `ACTION_SET_TEXT`, then paste. If all fail it stays on the clipboard.
- Android 10+ does not let a background app read the clipboard, so paste cannot restore its earlier content.
- Fields that are not standard text fields (many terminals and games) are not detected.
- A downloaded model is unloaded after a minute of rest and when the screen turns off.

## Before each release: check on a device

- [ ] Install the signed release APK (R8 shrinks it; debug builds are not enough).
- [ ] Download the `en-fa` pack; dictate in both languages in airplane mode.
- [ ] Insertion at the start, middle and end of existing text: a native field, a web page in each browser, a chat app.
- [ ] Password fields, also with "show password" on: no button.
- [ ] While recording: cancel, copy, switch language, close the keyboard, rotate, turn the screen off.
- [ ] Drag to the bin; it returns the next time you type.
- [ ] Exclude an app, then "only selected apps".
- [ ] Open an MP3, an M4A and an OGG voice message; share one from a chat app.
- [ ] Persian interface: right-to-left layout, font, dark theme.
- [ ] TalkBack: the buttons are announced and the move and hide actions work.
- [ ] `adb shell dumpsys meminfo <application id>` a minute after use: the model is released.

## Release

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Add `fastlane/metadata/android/{en-US,fa}/changelogs/<versionCode>.txt` (500 characters at most).
3. Commit, then `git tag v<versionName> && git push origin v<versionName>`.

CI publishes a GitHub release with the signed APK and its checksum. It refuses a test-signed one.

## Publishing

### Before anything

1. Choose the name and application ID. Stores reject `org.example` and `com.example` placeholders.
2. Set up signing, fill in `config.xml`, and put the certificate SHA-256 in both READMEs.
3. Add at least two screenshots to `fastlane/metadata/android/en-US/images/phoneScreenshots/`.

### Google's developer verification

Certified Android devices are beginning to require that apps be registered by a verified developer. The global rollout starts in January 2027 with Google Play and six other stores, then widens to all installation sources over several months. Unregistered apps can still be installed through ADB or Android's "advanced flow".

- Publishing outside Google Play: verify in the [Android Developer Console](https://android.google.com/developerconsole) and register your application ID and key.
- A free limited distribution account needs no government ID and covers up to 50 devices.
- Registering an app that is also on an open-source registry such as F-Droid: see the [open-source guide](https://developer.android.com/developer-verification/guides/open-source-app-registration).
- F-Droid opposes this program. With a reproducible build it ships your own signature, so your registration covers that copy.

Current details: [developer.android.com/developer-verification](https://developer.android.com/developer-verification).

### F-Droid

1. In a fork of [fdroiddata](https://gitlab.com/fdroid/fdroiddata), copy `docs/fdroid/*.yml` to `metadata/` and replace `OWNER`, `REPO` and the signing key.
2. Run `fdroid lint <application id>` and `fdroid build -v -l <application id>`. The draft has not been run through these.
3. Open a merge request. To ship your signature, F-Droid's build must match your release; `diffoscope` shows differences.

The `NonFreeNet` anti-feature is declared because models come from Hugging Face.

### Google Play

1. Build a bundle and sign it with your upload key: `./gradlew bundleRelease`, then `jarsigner -keystore release.jks app/build/outputs/bundle/release/app-release.aab dictation`.
2. In Play Console create the app and accept Play App Signing. Play then signs with its own key unless you give it yours.
3. Complete the store listing (text and graphics are in `fastlane/`), privacy policy URL (link `PRIVACY.md`), content rating, target audience and Data safety (no data collected or shared).
4. Declare the Accessibility API use. State that it locates the focused text field and inserts dictated text. The app already shows the required disclosure and consent first. Keep `isAccessibilityTool` unset unless the app is primarily meant for people with disabilities.
5. New personal accounts must run a closed test with 12 testers for 14 days before production.

Google reviews accessibility use strictly, so approval is not certain. Play policies change: check them when you submit.

### Android 17 Advanced Protection

It revokes accessibility access from apps that are not declared accessibility tools. The floating button stops working for those users; the Transcribe screen keeps working.

Google counts voice-based input tools among accessibility tools. If you design and present this app for people who cannot type comfortably, you can set `android:isAccessibilityTool="true"` in `res/xml/accessibility_service.xml`, which keeps it working in that mode. Google Play reviews this claim, so make it only if it is true.
