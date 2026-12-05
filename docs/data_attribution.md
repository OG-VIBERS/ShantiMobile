# ShantiMobile — Data Attribution

ShantiMobile bundles layout/dictionary data derived from OpenBangla Keyboard
and OmicronLab Avro Keyboard. All retained engine/data attribution goes to
OpenBangla Keyboard and `riti` contributors.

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
| `assets/dictionary.json` | OpenBangla / riti | OpenBangla / riti contributors |
| `assets/regex.json` | OpenBangla / riti phonetic patterns | OpenBangla / riti contributors |
| `assets/suffix.json` | OpenBangla / riti suffix inflection | OpenBangla / riti contributors |
| `assets/kalpurush.ttf` | Kalpurush Bengali font | SIL OFL (verify) |

## Engine attribution

The Rust engine is a port of the ShantiKeyboard engine, which itself builds on
the `riti` phonetic engine used by OpenBangla Keyboard and Avro Keyboard.

## License

ShantiMobile itself is GPL v3+ (matching ShantiKeyboard).
