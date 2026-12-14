# Sumerian Abacus (Android)

An Android port of the desktop [Sumerian sexagesimal abacus](../sumerian-abacus), rewritten in
Kotlin and Jetpack Compose. It simulates a Mesopotamian base-60 bead frame with six places, a
movable radix marker (`;`), manual or automatic carrying, and a live cuneiform tablet.

## v1 scope

Ported from the desktop app:

- Bead Frame: 6 base-60 places, each with a tens rod (radix 6) and a ones rod (radix 10), plus one
  overflow bead per rod
- Procedurally drawn pressed-clay cuneiform strip synced to the board
- Readouts: base 60, decimal, exact fraction, Unicode cuneiform (copyable)
- Set value from decimal (`83.75`) or base 60 (`1,23;45`)
- Movable radix marker, manual bundle/unbundle, Auto-carry, Normalize, Clear
- Tablet presets (YBC 7289, Plimpton 322, and others)
- Synthesized bead clicks and exchange chimes, with a mute option

Not yet ported: Clay Token Board mode, step-by-step arithmetic walkthroughs, and the igi
reciprocal table.

## Touch controls

| Gesture | Action |
| --- | --- |
| Tap a rod below / above the bar | Raise / lower one bead |
| Swipe up / down on a rod | Add / remove one bead |
| Long-press a rod | Unbundle one bead into the rod to its right |
| Tap a glowing `10→1` / `6→1` badge | Bundle into the rod to its left |
| Drag the gold `;` marker sideways (or tap a gap between places) | Move the radix marker |

## Build

Requirements: Android SDK with platform `android-37.2` and build-tools `37.0.0`. Gradle
downloads a JDK 21 toolchain automatically if one is not installed.

```bash
./gradlew testDebugUnitTest   # core logic tests
./gradlew assembleDebug       # app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug        # install on a connected device
```

- Application ID: `ca.bitbot.abacus`
- minSdk 26 (Android 8.0), targetSdk 37

## Layout

```
app/src/main/java/ca/bitbot/abacus/
  core/    Pure Kotlin port of abacus_model / cuneiform (no Android deps, unit tested)
  audio/   SoundEngine: synthesized clips through a low-latency AudioTrack
  ui/      Compose screen, bead-frame canvas, geometry/hit-testing, theme
```

## Licenses

Noto Sans Cuneiform is bundled under the SIL Open Font License 1.1; see `NOTICE-fonts-OFL.txt`.
