package ca.bitbot.abacus.core

private fun cp(codePoint: Int): String = String(Character.toChars(codePoint))

// Tens: U+1230B (10), U+12399 (20), U+1230D (30), U+1240F (40), U+12410 (50)
private val TENS = arrayOf("", cp(0x1230B), cp(0x12399), cp(0x1230D), cp(0x1240F), cp(0x12410))

// Ones: U+12079 (1), U+1222B (2), U+12408..U+1240E (3..9)
private val ONES = arrayOf(
    "", cp(0x12079), cp(0x1222B), cp(0x12408), cp(0x12409),
    cp(0x1240A), cp(0x1240B), cp(0x1240C), cp(0x1240D), cp(0x1240E),
)

/** Medial zero separator U+12471. */
val CUNEIFORM_ZERO: String = cp(0x12471)

/**
 * Encodes one base-60 digit (tens + ones, may exceed 59 when unnormalized) as Unicode
 * Cuneiform. A zero digit returns the medial-zero sign when [showZero] is true.
 */
fun cuneiformDigit(tens: Int, ones: Int, showZero: Boolean = false): String {
    if (tens <= 0 && ones <= 0) return if (showZero) CUNEIFORM_ZERO else ""
    val sb = StringBuilder()
    var t = tens
    while (t > 5) {
        sb.append(TENS[5]); t -= 5
    }
    if (t > 0) sb.append(TENS[t])
    var o = ones
    while (o > 9) {
        sb.append(ONES[9]); o -= 9
    }
    if (o > 0) sb.append(ONES[o])
    return sb.toString()
}

/** Encodes the whole board as Unicode Cuneiform, optionally with a ';' radix marker. */
fun cuneiformState(
    state: AbacusState,
    includeRadixMarker: Boolean = true,
    showMedialZero: Boolean = true,
): String {
    val c = state.counts
    var highest = minOf(state.fracPlaces, NUM_PLACES - 1)
    for (p in NUM_PLACES - 1 downTo highest + 1) {
        if (c[p * 2] != 0 || c[p * 2 + 1] != 0) {
            highest = p
            break
        }
    }
    var lowest = state.fracPlaces
    if (state.fracPlaces > 0) {
        lowest = (0 until state.fracPlaces).firstOrNull { c[it * 2] != 0 || c[it * 2 + 1] != 0 }
            ?: state.fracPlaces
    }

    if (state.toScaledUnits() == 0L) return if (showMedialZero) CUNEIFORM_ZERO else "0"

    val out = StringBuilder()
    if (state.negative) out.append("- ")
    var firstEmitted = false
    for (p in highest downTo lowest) {
        if (includeRadixMarker && p == state.fracPlaces - 1) {
            out.append(if (firstEmitted) " ; " else "0 ; ")
            firstEmitted = true
        } else if (firstEmitted) {
            out.append(' ')
        }
        val tens = c[p * 2 + 1]
        val ones = c[p * 2]
        if (tens == 0 && ones == 0) {
            out.append(if (showMedialZero) CUNEIFORM_ZERO else "·")
        } else {
            out.append(cuneiformDigit(tens, ones, showMedialZero))
        }
        firstEmitted = true
    }
    return out.toString()
}
