# Dictation

[فارسی](README.fa.md)

On-device voice typing for Android. A small microphone button appears where you type and writes what you say into the field, next to the keyboard you already use. It is not a keyboard.

## Features

- Speech is recognized on your phone, with 38 downloadable language packs
- Cancel, copy or switch language while recording
- A Transcribe screen: record, open an audio file or share a voice message, then edit the text
- Button size, color and position; per-app show or hide; drag to the bin to dismiss
- English and Persian interface; follows the system's light or dark theme
- No ads, analytics or accounts

## Requirements

Android 9 or later on a 64-bit ARM device. About 40 MB of free space per language pack.

## Install

Download `dictation-<version>.apk` from the Releases page. To verify it:

    sha256sum -c dictation-<version>.apk.sha256
    apksigner verify --print-certs dictation-<version>.apk

Certificate SHA-256: *(add yours after creating the release key)*

## First use

1. Allow the microphone.
2. Turn on the accessibility service. If Android calls it a restricted setting, follow the instructions on screen.
3. Download a language pack and choose a language.
4. Tap a text field, tap the microphone, speak, and tap again.

With **Android 17 Advanced Protection** on, Android blocks the accessibility service, so the floating button does not work. The Transcribe screen still does.

## Privacy

Nothing you say or type leaves your phone. See the [privacy policy](PRIVACY.md).

## Build and contribute

See the [developer guide](docs/DEVELOPER.md).

## Credits

- Speech engine and models: [TinyASR](https://github.com/dkaraush/tinyasr) ([model card](https://huggingface.co/TelegramMessenger/TinyASR)), GPL-3.0-or-later
- Training data: primarily [YODAS v3](https://huggingface.co/datasets/espnet/yodas3) by ESPnet (CC BY 3.0). W. Chen, S. Takamichi, S. Shiota, S. Fukayama, S. Cornell and S. Watanabe, “YODAS v3: Over 1 Million Hours of High-Bandwidth, Stereophonic, Multilingual Speech”, Interspeech 2026, doi:10.21437/Interspeech.2026-386
- The Uzbek model was trained in collaboration with [kotib.ai](https://kotib.ai/)
- Voice activity detection: [Silero VAD](https://github.com/snakers4/silero-vad), MIT. The bundled model is from commit `446da2ad95fc90d67a3b12e12ea3f5410b9b3ec4`, SHA-256 `f6f4407b41e05e277e7f5cfd9b9ae957b1dfe763c6076a934734c0b448e09b31`
- [Vazirmatn](https://github.com/rastikerdar/vazirmatn) font, OFL 1.1
- [Material Symbols](https://fonts.google.com/icons), Apache-2.0

## License

[GPL-3.0-or-later](LICENSE). No warranty.
