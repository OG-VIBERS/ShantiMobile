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
| `assets/layouts/kyo.json` | ShantiMobile Arabic Phonetic (Kyo) (shipped by default, disabled by default) | Project license |
| `assets/layouts/Arabic_Standard.json` | PC Arabic 101 standard layout (shipped by default, disabled by default) | Standard keymap / project license |
| `assets/dictionary.json` | OpenBangla / riti | OpenBangla / riti contributors |
| `assets/regex.json` | OpenBangla / riti phonetic patterns | OpenBangla / riti contributors |
| `assets/suffix.json` | OpenBangla / riti suffix inflection | OpenBangla / riti contributors |
| `assets/arabic_dictionary.json` | Arabic word list for RTL candidate suggestions | Project license |
| `assets/kalpurush.ttf` | Kalpurush Bengali font | SIL OFL (verify) |

## Repositories & Engine Attribution

The Rust engine is a port of the ShantiKeyboard engine, which builds on the
`riti` and `okkhor` phonetic engines used by OpenBangla Keyboard and Avro
Keyboard.

- ShantiMobile: https://github.com/OG-VIBERS/ShantiMobile
- OpenBangla Keyboard: https://github.com/OpenBangla/OpenBangla-Keyboard
- riti: https://github.com/OpenBangla/riti
- okkhor: https://github.com/OpenBangla/okkhor
- Avro Keyboard: https://www.omicronlab.com/avro-keyboard.html

## License

The repository `LICENSE` file specifies the **MIT License**, while `SPEC.md`
and OpenBangla-derived assets reference **GPL v3+** for compatibility with
OpenBangla Keyboard and `riti`. Bundled data files and fonts remain subject to
their respective upstream licenses (OmicronLab, OpenBangla, and SIL OFL).

## Privacy Policy

- Typing, phonetic conversion, dictionary lookup, and layout transforms run 100% offline on-device.
- ShantiMobile collects zero telemetry, analytics, or keystroke logs.
- Clipboard history stays strictly local on the device and is never transmitted.
- Password and masked fields automatically bypass composing and candidate suggestions (`M11`).
- Optional Whisper speech-to-text models are downloaded only when initiated by the user and stored locally in `no_backup_dir/whisper/`.
