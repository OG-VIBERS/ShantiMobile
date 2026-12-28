# ShantiMobile

ShantiMobile is an Android Input Method Editor (IME) for typing Bangla. It brings the
ShantiKeyboard engine from desktop Linux to Android, so you can type Bangla using Avro
Phonetic, Khipro, and other popular Bangla layouts right from your phone's keyboard.

## What it does

- Type Bangla using phonetic layouts (Avro Phonetic, Khipro) — press Latin keys that
  sound like the Bangla character you want
- Type Bangla using fixed layouts (Avro Easy, Borno, Munir Optima, National/Jatiya,
  Probhat, UniBijoy)
- Type Arabic using Arabic Phonetic (Kyo, by Abdullah Al Mahmud) or Arabic Standard (101)
- Get word suggestions in the candidate bar above the keyboard
- Switch between layouts with the globe key or IME picker
- Customize theme, key height, candidate orientation, and more in Settings

## Requirements

- Android 7.0 (API level 24) or later
- An Android phone or tablet

## Install

1. Download the latest APK from the [Releases](https://github.com/Kilo-Org/kilocode/releases)
   page (look for `app-release.apk`).
2. Open the downloaded file. If your phone asks, allow installing from this source.
3. After install, go to **Settings → Languages & input → On-screen keyboard** and turn on
   ShantiMobile.
4. Open any app with a text field, tap the keyboard icon, and choose ShantiMobile.

## Build from source

You need Rust with Android targets, the Android NDK, and the Android SDK.

```bash
# 1. Install Rust targets
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android

# 2. Install cargo-ndk
cargo install cargo-ndk

# 3. Build native libraries (release)
export ANDROID_NDK_HOME=$HOME/Android/Sdk/ndk/28.2.13676358
export ANDROID_HOME=$HOME/Android/Sdk
cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 -o app/src/main/jniLibs build --release

# 4. Build the APK
./gradlew :app:assembleRelease
```

The unsigned release APK appears at
`app/build/outputs/apk/release/app-release-unsigned.apk`.

## Project layout

```
Cargo.toml                  # Rust workspace (6 crates)
.cargo/config.toml          # cargo-ndk runners
crates/                     # Rust crates (keysyms, layout, paths, config, core, jni)
app/                        # Android app (Kotlin + resources + assets)
app/src/main/AndroidManifest.xml  # IME service declaration
app/src/main/res/           # Themes, strings, layouts, drawables
app/src/main/assets/        # Layout JSONs, dictionary, font
docs/                       # Documentation (user + developer)
```

## Upstream repositories

- ShantiMobile: https://github.com/OG-VIBERS/ShantiMobile
- ShantiKeyboard (Linux): https://github.com/OG-VIBERS/ShantiKeyboard
- OpenBangla Keyboard: https://github.com/OpenBangla/OpenBangla-Keyboard
- riti: https://github.com/OpenBangla/riti
- okkhor: https://github.com/OpenBangla/okkhor
- Avro Keyboard: https://www.omicronlab.com/avro-keyboard.html
- Kyo Arabic Phonetic layout: Abdullah Al Mahmud (https://www.facebook.com/almahmud1234)
- whisper.cpp: https://github.com/ggml-org/whisper.cpp

## License

ShantiMobile is released under **GPL-3.0-or-later** (matching upstream
ShantiKeyboard / OpenBangla-Keyboard-Shanti). Bundled layout, dictionary, font, and speech-recognition
components remain under their original licenses (including `whisper.cpp` under MIT,
GPL-3.0-or-later compatible) — see `docs/data_attribution.md` and `SPEC.md` section 5
for details.

## Contributing

Bug reports, fixes, and improvements are welcome. Open an issue or send a pull request.
Please run `cargo fmt --check`, `cargo clippy --all-targets -- -D warnings`, and
`cargo test --locked` before submitting changes.
