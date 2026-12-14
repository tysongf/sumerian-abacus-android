package ca.bitbot.abacus.core

data class TabletPreset(val name: String, val subtitle: String, val state: AbacusState)

private fun fromSexagesimal(text: String): AbacusState {
    val v = requireNotNull(parseSexagesimal(text)) { "bad preset $text" }
    return AbacusState.fromScaledUnits(v.scaled, v.fracPlaces)
}

val TABLET_PRESETS: List<TabletPreset> = listOf(
    TabletPreset("YBC 7289 (√2)", "Old Babylonian tablet: 1;24,51,10 ≈ 1.414213", fromSexagesimal("1;24,51,10")),
    TabletPreset("Plimpton 322 (Row 1)", "(c/l)² = 1;59,00,15 from 119-120-169 triple", fromSexagesimal("1;59,00,15")),
    TabletPreset("Circle Degrees (360)", "6 geš = 6,00 in base 60", AbacusState.fromScaledUnits(360, 0)),
    TabletPreset("One Šar (3,600)", "1,00,00: fundamental great-unit of Sumer", AbacusState.fromScaledUnits(3600, 0)),
    TabletPreset("25 (for 25 ÷ 12)", "25;00, ready to divide by 12 via igi(12) = 0;05", AbacusState.fromScaledUnits(25 * pow60(2), 2)),
)

/** Initial board value, matching the desktop app: 1,23;45 (83.75). */
val DEFAULT_STATE: AbacusState = fromSexagesimal("1,23;45")
