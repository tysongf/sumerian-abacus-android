package ca.bitbot.abacus.core

import java.math.BigInteger

/** A parsed number: signed value in units of 60^-fracPlaces. */
data class ParsedValue(val scaled: Long, val fracPlaces: Int)

/**
 * Parses sexagesimal notation such as "1,23;45" or "-0;07,30".
 * Groups are separated by ',' and the radix marker is ';'. Each digit must be 0..59.
 */
fun parseSexagesimal(input: String): ParsedValue? {
    var s = input.trim()
    if (s.isEmpty()) return null

    var neg = false
    if (s[0] == '-' || s[0] == '+') {
        neg = s[0] == '-'
        s = s.substring(1).trim()
    }
    if (s.isEmpty()) return null

    val semi = s.indexOf(';')
    val intPart = if (semi < 0) s else s.substring(0, semi)
    val fracPart = if (semi < 0) "" else s.substring(semi + 1)
    if (semi >= 0 && fracPart.contains(';')) return null

    val intDigits = parseGroup(intPart) ?: return null
    val fracDigits = parseGroup(fracPart) ?: return null
    if (intDigits.isEmpty() && fracDigits.isEmpty()) return null

    if (intDigits.size + fracDigits.size > NUM_PLACES) {
        // Allow leading zeros in the integer part if the rest fits.
        while (intDigits.size > 1 && intDigits.first() == 0) intDigits.removeAt(0)
        if (intDigits.size + fracDigits.size > NUM_PLACES) return null
    }

    var acc = 0L
    for (d in intDigits) acc = acc * 60 + d
    for (d in fracDigits) acc = acc * 60 + d
    return ParsedValue(if (neg) -acc else acc, fracDigits.size)
}

/**
 * Splits a comma-separated group of base-60 digits. Mirrors std::getline semantics from
 * the desktop app: a single trailing comma yields no extra (empty) group.
 */
private fun parseGroup(group: String): MutableList<Int>? {
    val out = mutableListOf<Int>()
    if (group.isEmpty()) return out
    val tokens = group.split(',').toMutableList()
    if (tokens.size > 1 && tokens.last().isEmpty()) tokens.removeAt(tokens.lastIndex)
    for (raw in tokens) {
        val token = raw.trim()
        if (token.isEmpty() || !token.all { it in '0'..'9' }) return null
        val v = token.toBigInteger()
        if (v >= BigInteger.valueOf(60)) return null
        out.add(v.toInt())
    }
    return out
}

/**
 * Parses a decimal number such as "83.75" and converts it to units of
 * 60^-targetFracPlaces, rounding half up. Returns null if it does not fit on the board.
 */
fun parseDecimal(input: String, targetFracPlaces: Int): Long? {
    var s = input.trim()
    if (s.isEmpty()) return null
    val frac = targetFracPlaces.coerceIn(0, NUM_PLACES)

    var neg = false
    if (s[0] == '-' || s[0] == '+') {
        neg = s[0] == '-'
        s = s.substring(1).trim()
    }
    if (s.isEmpty()) return null

    val dot = s.indexOf('.')
    val intStr = if (dot < 0) s else s.substring(0, dot)
    val fracStr = if (dot < 0) "" else s.substring(dot + 1)
    if (dot >= 0 && fracStr.contains('.')) return null
    if (intStr.isEmpty() && fracStr.isEmpty()) return null

    val max = BigInteger.valueOf(maxScaledMagnitude())
    var intVal = BigInteger.ZERO
    for (c in intStr) {
        if (c == ',' || c == '_') continue
        if (c !in '0'..'9') return null
        if (intVal > max) return null
        intVal = intVal * BigInteger.TEN + BigInteger.valueOf((c - '0').toLong())
    }

    var fracNum = BigInteger.ZERO
    var fracDen = BigInteger.ONE
    var digitsUsed = 0
    for (c in fracStr) {
        if (c == '_') continue
        if (c !in '0'..'9') return null
        if (digitsUsed < 18) {
            fracNum = fracNum * BigInteger.TEN + BigInteger.valueOf((c - '0').toLong())
            fracDen *= BigInteger.TEN
            digitsUsed++
        }
    }

    val scale = BigInteger.valueOf(pow60(frac))
    // Round half up. (BigInteger.TWO is API 33+, so avoid it.)
    val scaledFrac = (fracNum * scale + fracDen / BigInteger.valueOf(2)) / fracDen
    val total = intVal * scale + scaledFrac
    if (total > max) return null
    val v = total.toLong()
    return if (neg) -v else v
}

/**
 * Accepts either notation. Anything with ';', or with ',' but no '.', is tried as
 * sexagesimal first; otherwise it is parsed as decimal at [currentFracPlaces].
 */
fun parseNumberAuto(input: String, currentFracPlaces: Int): ParsedValue? {
    val s = input.trim()
    if (s.isEmpty()) return null
    val hasSemi = ';' in s
    val hasComma = ',' in s
    val hasDot = '.' in s
    if (hasSemi || (hasComma && !hasDot)) {
        parseSexagesimal(s)?.let { return it }
    }
    val frac = currentFracPlaces.coerceIn(0, NUM_PLACES)
    return parseDecimal(s, frac)?.let { ParsedValue(it, frac) }
}
