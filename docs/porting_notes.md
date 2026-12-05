# ShantiMobile — Porting Notes

These notes document differences between ShantiKeyboard (desktop, GTK4/IBus)
and ShantiMobile (Android IME), and deliberate design decisions for the Android
port.

## Desktop contracts NOT ported

| Desktop contract | Android replacement | Reason |
|------------------|---------------------|--------|
| IBus bus name / component registration | `InputMethodService` + `BIND_INPUT_METHOD` | Android IME architecture |
| GTK4/libadwaita GUI | Kotlin Views + Material You | Android UI toolkit |
| GNOME top bar / panel integration | IME subtype picker (globe key) | Android has no top-bar extensions |
| Flatpak packaging / systemd drop-in | APK + Gradle | Android packaging |
| `~/.config/Shanti/Shanti.conf` | App-internal files dir (`shanti-paths`) | Android sandboxed storage |
| `~/.local/share/shanti-keyboard/` user data | App internal files/no-backup/cache dirs | Android sandboxed storage |
| CLI (`shanti-gui --version`, `--check-data`) | Settings → About → version + data check | No CLI on Android |

## Feature parity mapping

All ShantiDesktop keyboard features T1–T28 are mapped in SPEC.md section 1.
Desktop features explicitly NOT ported (D1–D5) are listed there with reasons.

Mobile-only features M1–M13 (Material You theming, haptics, one-handed mode,
gesture typing, resizable keyboard, emoji panel, clipboard manager, voice
typing, text-editing panel, globe switching, input-type-aware views,
fullscreen/landscape handling, app-level settings activity) are additive and
not present on desktop.

## Material You vs Adwaita

| Adwaita/GTK4 (desktop) | Material You (Android) |
|------------------------|------------------------|
| `Theme.Adwaita` / libadwaita | `Theme.Material3.Dynamic` |
| Header bars, stacked sidebars | Single IME window (input view + candidates view) |
| GTK symbolic icons | Material Symbols |
| Fixed 48px key size | 48×48dp minimum touch targets; scalable via settings |
| Settings dialog window | PreferenceFragmentCompat settings activity |
| No dynamic color | Dynamic color from wallpaper; light/dark/system toggle |

## Open questions (from SPEC.md section 7)

1. UI toolkit: custom Android `View` vs Jetpack Compose (current: custom View)
2. `riti` vendoring: submodule, path dependency, or copy source
3. Exact `minSdk`/`targetSdk` and NDK version (current: minSdk 24, targetSdk 36, NDK r28)
4. CI location and instrumented vs host unit tests
5. Release/signing keystore and distribution channel
