# ShantiMobile — Data Attribution

ShantiMobile bundles layout/dictionary data derived from OpenBangla Keyboard,
OmicronLab Avro Keyboard, and ShantiMobile's Arabic layout assets. All
retained Bangla engine/data attribution goes to OpenBangla Keyboard and `riti`
contributors.

## Bundled data files

| File | Source | License |
|------|--------|---------|
| `assets/layouts/avrophonetic.json` | OmicronLab Avro Phonetic (~1700+ pattern mappings) | OmicronLab (see `data/Readme.txt`) |
| `assets/layouts/khipro.json` | OpenBangla Khipro | OpenBangla / GPL-compatible |
| `assets/layouts/Avro_Easy.json` | OpenBangla / Avro Keyboard | OpenBangla / OmicronLab |
| `assets/layouts/Borno.json` | OpenBangla / Avro Keyboard | OpenBangla / OmicronLab |
| `assets/layouts/Munir_Optima.json` | OpenBangla / Avro Keyboard | OpenBangla / OmicronLab |
| `assets/layouts/National_Jatiya.json` | OpenBangla / Avro Keyboard | OpenBangla / OmicronLab |
| `assets/layouts/Probhat.json` | OpenBangla / Avro Keyboard | OpenBangla / OmicronLab |
| `assets/layouts/UniBijoy.json` | OpenBangla / Avro Keyboard | OpenBangla / OmicronLab |
| `assets/layouts/kyo.json` | Abdullah Al Mahmud — Arabic Phonetic (Kyo) (https://www.facebook.com/almahmud1234, shipped by default, disabled by default) | GPL-3.0-or-later |
| `assets/layouts/Arabic_Standard.json` | PC Arabic 101 standard layout (shipped by default, disabled by default) | GPL-3.0-or-later |
| `assets/dictionary.json` | OpenBangla / riti | OpenBangla / riti contributors |
| `assets/regex.json` | OpenBangla / riti phonetic patterns | OpenBangla / riti contributors |
| `assets/suffix.json` | OpenBangla / riti suffix inflection | OpenBangla / riti contributors |
| `assets/arabic_dictionary.json` | Arabic word list for RTL candidate suggestions | GPL-3.0-or-later |
| `assets/kalpurush.ttf` | Kalpurush Bengali font | SIL OFL (verify) |
| `whisper.cpp` (on-device STT) | Georgi Gerganov and whisper.cpp contributors | MIT (GPL-3.0-or-later compatible) |

## Repositories & Engine Attribution

The Rust engine is a port of the ShantiKeyboard engine, which builds on the
`riti` and `okkhor` phonetic engines used by OpenBangla Keyboard and Avro
Keyboard.

- ShantiMobile: https://github.com/OG-VIBERS/ShantiMobile
- ShantiKeyboard (Linux): https://github.com/OG-VIBERS/ShantiKeyboard
- OpenBangla Keyboard: https://github.com/OpenBangla/OpenBangla-Keyboard
- riti: https://github.com/OpenBangla/riti
- okkhor: https://github.com/OpenBangla/okkhor
- Avro Keyboard: https://www.omicronlab.com/avro-keyboard.html
- whisper.cpp: https://github.com/ggml-org/whisper.cpp

## License

ShantiMobile is licensed under **GPL-3.0-or-later** (see `LICENSE`), matching
upstream ShantiKeyboard, OpenBangla Keyboard, `riti`, and `okkhor`. Bundled data files, fonts,
and third-party components remain subject to their respective upstream licenses:
OmicronLab / MPL-2.0 (Avro Keyboard), SIL OFL (`kalpurush.ttf`), and MIT
(`whisper.cpp`, GPL-3.0-or-later compatible).

## Privacy Policy

- Typing, phonetic conversion, dictionary lookup, and layout transforms run 100% offline on-device.
- ShantiMobile requests zero network (`INTERNET`) permission and zero storage permissions.
- ShantiMobile collects zero telemetry, analytics, or keystroke logs.
- Clipboard history stays strictly local on the device and is never transmitted.
- Password and masked fields automatically bypass composing and candidate suggestions (`M11`).
- Optional Whisper speech-to-text models are downloaded via external browser links and imported locally using Android's Storage Access Framework (`OpenDocument`), remaining stored locally in `no_backup_dir/whisper/`.
