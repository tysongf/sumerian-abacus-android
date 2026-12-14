package ca.bitbot.abacus.core

/** Number of base-60 places on the board. */
const val NUM_PLACES = 6

/** Two sub-columns per place: index 0 = rightmost ones, 11 = leftmost tens. */
const val NUM_SUBCOLS = NUM_PLACES * 2

/** Display metadata for one sub-column (rod). */
data class SubcolInfo(
    val subcol: Int,
    val place: Int,
    val isTens: Boolean,
    val radix: Int,
    val exponent: Int,
    val sumerianName: String,
    val weightLabel: String,
)

/**
 * Immutable state of the sexagesimal abacus.
 *
 * counts[s] holds the number of active beads in sub-column s. Even sub-columns are the
 * ones rods (radix 10), odd sub-columns are the tens rods (radix 6). The value is
 * sum(place_value(p) * 60^p) scaled by 60^-fracPlaces.
 *
 * Operations that may be refused return null instead of mutating.
 */
data class AbacusState(
    val counts: List<Int> = List(NUM_SUBCOLS) { 0 },
    val fracPlaces: Int = 2,
    val negative: Boolean = false,
    val overflowFlag: Boolean = false,
) {
    init {
        require(counts.size == NUM_SUBCOLS) { "counts must have $NUM_SUBCOLS entries" }
    }

    fun isOverflowing(s: Int): Boolean =
        s in 0 until NUM_SUBCOLS && counts[s] >= subcolRadix(s)

    fun anyOverflow(): Boolean = (0 until NUM_SUBCOLS).any { isOverflowing(it) }

    /** Place value (0..59 when normalized, may exceed 59 if unnormalized). */
    fun placeValue(place: Int): Int = counts[place * 2] + 10 * counts[place * 2 + 1]

    /** Signed exact integer value in units of 60^-fracPlaces. */
    fun toScaledUnits(): Long {
        var total = 0L
        var weight = 1L
        for (p in 0 until NUM_PLACES) {
            total += (counts[p * 2] + 10L * counts[p * 2 + 1]) * weight
            weight *= 60
        }
        return if (negative) -total else total
    }

    /** Moves the radix marker without changing bead positions. */
    fun withFracPlaces(newFrac: Int): AbacusState = copy(fracPlaces = newFrac.coerceIn(0, NUM_PLACES))

    /** Clears beads and flags but keeps the radix position. */
    fun cleared(): AbacusState = AbacusState(fracPlaces = fracPlaces)

    /**
     * Changes sub-column [s] by [delta]. With [autoCarry] the change is applied to the
     * whole value and re-normalized; otherwise the count must stay within 0..[maxCap].
     */
    fun addSubcol(s: Int, delta: Int, autoCarry: Boolean, maxCap: Int): AbacusState? {
        if (s !in 0 until NUM_SUBCOLS || delta == 0) return null
        if (autoCarry) {
            var weight = pow60(s / 2)
            if (s % 2 == 1) weight *= 10
            return fromScaledUnits(toScaledUnits() + delta * weight, fracPlaces)
        }
        val next = counts[s] + delta
        if (next < 0 || next > maxCap) return null
        return withCount(s, next)
    }

    /** Sets sub-column [s] directly; normalizes when [autoCarry] is on. */
    fun setSubcol(s: Int, value: Int, autoCarry: Boolean): AbacusState {
        if (s !in 0 until NUM_SUBCOLS) return this
        val next = withCount(s, maxOf(0, value))
        return if (autoCarry) next.normalized() else next
    }

    /** Manual bundle: remove radix(s) from [s] and add 1 to s+1 (or flag top overflow). */
    fun exchangeSubcol(s: Int): AbacusState? {
        if (s !in 0 until NUM_SUBCOLS) return null
        val radix = subcolRadix(s)
        if (counts[s] < radix) return null
        val c = counts.toMutableList()
        c[s] -= radix
        return if (s + 1 < NUM_SUBCOLS) {
            c[s + 1] += 1
            copy(counts = c)
        } else {
            copy(counts = c, overflowFlag = true)
        }
    }

    /** Manual unbundle: remove 1 from [s] and add radix(s-1) to s-1, if it fits under [maxCap]. */
    fun borrowSubcol(s: Int, maxCap: Int = 99): AbacusState? {
        if (s <= 0 || s >= NUM_SUBCOLS) return null
        if (counts[s] <= 0) return null
        val lowerRadix = subcolRadix(s - 1)
        if (counts[s - 1] + lowerRadix > maxCap) return null
        val c = counts.toMutableList()
        c[s] -= 1
        c[s - 1] += lowerRadix
        return copy(counts = c)
    }

    fun normalized(): AbacusState = fromScaledUnits(toScaledUnits(), fracPlaces)

    fun formatSexagesimal(normalized: Boolean = false): String {
        if (normalized) return normalized().formatSexagesimal(false)

        val digits = IntArray(NUM_PLACES) { placeValue(it) }

        var highest = minOf(fracPlaces, NUM_PLACES - 1)
        for (p in NUM_PLACES - 1 downTo highest + 1) {
            if (digits[p] != 0) {
                highest = p
                break
            }
        }

        var lowest = fracPlaces
        if (fracPlaces > 0) {
            lowest = (0 until fracPlaces).firstOrNull { digits[it] != 0 } ?: fracPlaces
        }

        val scaled = toScaledUnits()
        val out = StringBuilder()
        if (negative && scaled != 0L) out.append('-')

        if (fracPlaces == NUM_PLACES) {
            out.append('0')
        } else {
            for (p in highest downTo fracPlaces) {
                if (p != highest) out.append(',')
                val d = digits[p]
                if (p != highest && d < 10) out.append('0')
                out.append(d)
            }
        }

        if (fracPlaces > 0 && lowest < fracPlaces) {
            out.append(';')
            for (p in fracPlaces - 1 downTo lowest) {
                if (p != fracPlaces - 1) out.append(',')
                val d = digits[p]
                if (d < 10) out.append('0')
                out.append(d)
            }
        } else if (fracPlaces > 0 && scaled == 0L) {
            out.append(";00")
        }
        return out.toString()
    }

    fun formatDecimal(maxFracDigits: Int = 12): String {
        val num = toScaledUnits()
        if (num == 0L) return "0"
        val isNeg = num < 0
        val abs = if (isNeg) -num else num
        val den = pow60(fracPlaces)
        val intPart = abs / den
        var rem = abs % den

        val out = StringBuilder()
        if (isNeg) out.append('-')
        out.append(intPart)
        if (rem == 0L || maxFracDigits <= 0) return out.toString()

        val frac = StringBuilder()
        var i = 0
        while (i < maxFracDigits && rem != 0L) {
            rem *= 10
            frac.append(('0' + (rem / den).toInt()))
            rem %= den
            i++
        }
        val truncated = rem != 0L
        if (!truncated) {
            while (frac.isNotEmpty() && frac.last() == '0') frac.setLength(frac.length - 1)
        }
        if (frac.isNotEmpty()) {
            out.append('.').append(frac)
            if (truncated) out.append('…')
        }
        return out.toString()
    }

    fun formatFraction(): String {
        var num = toScaledUnits()
        if (num == 0L) return "0"
        var den = pow60(fracPlaces)
        val g = gcd(num, den)
        num /= g
        den /= g
        val out = StringBuilder()
        if (num < 0) {
            out.append('-')
            num = -num
        }
        out.append(num)
        if (den != 1L) out.append(" / ").append(den)
        return out.toString()
    }

    fun subcolInfo(s: Int): SubcolInfo {
        val place = s / 2
        val isTens = s % 2 == 1
        val exponent = place - fracPlaces
        val name: String
        val weight: String

        if (exponent >= 0) {
            when (exponent) {
                0 -> { name = if (isTens) "u" else "diš"; weight = if (isTens) "10" else "1" }
                1 -> { name = if (isTens) "geš-u" else "geš"; weight = if (isTens) "600" else "60" }
                2 -> { name = if (isTens) "šar-u" else "šar"; weight = if (isTens) "36,000" else "3,600" }
                3 -> { name = if (isTens) "šar-gal-u" else "šar-gal"; weight = if (isTens) "2.16M" else "216,000" }
                else -> {
                    var v = 1L
                    for (i in 0 until minOf(exponent, 5)) v *= 60
                    if (isTens) v *= 10
                    name = "šar" + superscript(exponent - 1) + if (isTens) "-u" else ""
                    weight = if (v <= 1_000_000_000L) {
                        "%,d".format(java.util.Locale.ROOT, v)
                    } else {
                        (if (isTens) "10·60" else "60") + superscript(exponent)
                    }
                }
            }
        } else {
            val negExp = -exponent
            name = if (negExp == 1) {
                if (isTens) "10·60⁻¹" else "gin₂"
            } else {
                (if (isTens) "10·60" else "60") + superscript(exponent)
            }
            weight = (if (isTens) "10/60" else "1/60") + if (negExp > 1) superscript(negExp) else ""
        }
        return SubcolInfo(s, place, isTens, subcolRadix(s), exponent, name, weight)
    }

    private fun withCount(s: Int, value: Int): AbacusState =
        copy(counts = counts.toMutableList().also { it[s] = value })

    companion object {
        /** 10 for a ones sub-column, 6 for a tens sub-column. */
        fun subcolRadix(s: Int): Int = if (s % 2 == 0) 10 else 6

        /** Beads on a rod: canonical maximum plus one overflow bead. */
        fun beadCapacity(s: Int): Int = if (s % 2 == 0) 10 else 6

        /** Builds a normalized state from a signed value in units of 60^-newFracPlaces. */
        fun fromScaledUnits(value: Long, newFracPlaces: Int): AbacusState {
            val frac = newFracPlaces.coerceIn(0, NUM_PLACES)
            val neg = value < 0
            var mag = if (neg) -value else value
            var overflow = false
            val max = maxScaledMagnitude()
            if (mag > max) {
                overflow = true
                mag = max
            }
            val c = MutableList(NUM_SUBCOLS) { 0 }
            for (p in 0 until NUM_PLACES) {
                val digit = (mag % 60).toInt()
                mag /= 60
                c[p * 2] = digit % 10
                c[p * 2 + 1] = digit / 10
            }
            return AbacusState(c, frac, neg, overflow)
        }
    }
}

fun pow60(exp: Int): Long {
    var r = 1L
    repeat(exp) { r *= 60 }
    return r
}

/** 60^6 - 1: the largest magnitude the six places can hold. */
fun maxScaledMagnitude(): Long = pow60(NUM_PLACES) - 1

private fun gcd(a: Long, b: Long): Long {
    var x = kotlin.math.abs(a)
    var y = kotlin.math.abs(b)
    while (y != 0L) {
        val r = x % y
        x = y
        y = r
    }
    return if (x == 0L) 1 else x
}

private val SUPERSCRIPT_DIGITS = charArrayOf('⁰', '¹', '²', '³', '⁴', '⁵', '⁶', '⁷', '⁸', '⁹')

internal fun superscript(e: Int): String {
    val sb = StringBuilder()
    if (e < 0) sb.append('⁻')
    for (ch in kotlin.math.abs(e).toString()) sb.append(SUPERSCRIPT_DIGITS[ch - '0'])
    return sb.toString()
}
