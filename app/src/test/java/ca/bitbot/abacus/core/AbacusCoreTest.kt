package ca.bitbot.abacus.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AbacusCoreTest {

    private fun counts(vararg pairs: Pair<Int, Int>): List<Int> =
        MutableList(NUM_SUBCOLS) { 0 }.also { c -> pairs.forEach { (s, v) -> c[s] = v } }

    @Test
    fun manualExchangeAndBorrow() {
        var st = AbacusState(fracPlaces = 0)

        // 10 ones -> 1 ten
        repeat(10) { st = st.addSubcol(0, 1, autoCarry = false, maxCap = 18)!! }
        assertEquals(10, st.counts[0])
        assertTrue(st.isOverflowing(0))
        assertEquals(10L, st.toScaledUnits())
        st = st.exchangeSubcol(0)!!
        assertEquals(0, st.counts[0])
        assertEquals(1, st.counts[1])
        assertEquals(10L, st.toScaledUnits())

        // 6 tens -> 1 sixty
        st = st.copy(counts = counts(1 to 6))
        assertTrue(st.isOverflowing(1))
        assertEquals(60L, st.toScaledUnits())
        st = st.exchangeSubcol(1)!!
        assertEquals(0, st.counts[1])
        assertEquals(1, st.counts[2])
        assertEquals(60L, st.toScaledUnits())

        // Manual borrow: 1 sixty -> 6 tens -> 1 ten -> 10 ones
        st = st.borrowSubcol(2)!!
        assertEquals(0, st.counts[2])
        assertEquals(6, st.counts[1])
        assertEquals(60L, st.toScaledUnits())
        st = st.borrowSubcol(1)!!
        assertEquals(5, st.counts[1])
        assertEquals(10, st.counts[0])
        assertEquals(60L, st.toScaledUnits())

        // Cascading carry: 59,59 + 1 -> 1,00,00
        val v = parseSexagesimal("59,59")!!
        st = AbacusState.fromScaledUnits(v.scaled, v.fracPlaces)
        assertEquals(3599L, st.toScaledUnits())
        st = st.addSubcol(0, 1, autoCarry = true, maxCap = 10)!!
        assertEquals(3600L, st.toScaledUnits())
        assertEquals("1,00,00", st.formatSexagesimal())
        assertEquals("3600", st.formatDecimal())
    }

    @Test
    fun refusedOperationsReturnNull() {
        val st = AbacusState(fracPlaces = 0)
        assertNull(st.addSubcol(0, -1, autoCarry = false, maxCap = 10))
        assertNull(st.exchangeSubcol(0))
        assertNull(st.borrowSubcol(0))
        assertNull(st.borrowSubcol(3))
        // Borrow refused when the lower rod has no room.
        val full = AbacusState(counts = counts(0 to 1, 1 to 1), fracPlaces = 0)
        assertNull(full.borrowSubcol(1, AbacusState.beadCapacity(0)))
    }

    @Test
    fun topExchangeSetsOverflowFlag() {
        val st = AbacusState(counts = counts(11 to 6), fracPlaces = 0)
        val next = st.exchangeSubcol(11)!!
        assertEquals(0, next.counts[11])
        assertTrue(next.overflowFlag)
    }

    @Test
    fun radixAndFormatting() {
        var v = parseSexagesimal("0;30")!!
        var st = AbacusState.fromScaledUnits(v.scaled, v.fracPlaces)
        assertEquals(1, st.fracPlaces)
        assertEquals("0;30", st.formatSexagesimal())
        assertEquals("0.5", st.formatDecimal())
        assertEquals("1 / 2", st.formatFraction())

        v = parseSexagesimal("0;15")!!
        st = AbacusState.fromScaledUnits(v.scaled, v.fracPlaces)
        assertEquals("0.25", st.formatDecimal())
        assertEquals("1 / 4", st.formatFraction())

        v = parseSexagesimal("0;20")!!
        st = AbacusState.fromScaledUnits(v.scaled, v.fracPlaces)
        assertEquals("0.333333333333…", st.formatDecimal(12))
        assertEquals("1 / 3", st.formatFraction())

        // YBC 7289
        v = parseSexagesimal("1;24,51,10")!!
        st = AbacusState.fromScaledUnits(v.scaled, v.fracPlaces)
        assertEquals(3, v.fracPlaces)
        assertEquals("1;24,51,10", st.formatSexagesimal())
        assertEquals("1.414212962962…", st.formatDecimal(12))

        // Moving the radix keeps beads but changes the value
        st = st.withFracPlaces(0)
        assertEquals("1,24,51,10", st.formatSexagesimal())
        assertEquals(1L * 216000 + 24 * 3600 + 51 * 60 + 10, st.toScaledUnits())

        // Decimal round trip
        val dec = parseDecimal("83.75", 2)!!
        st = AbacusState.fromScaledUnits(dec, 2)
        assertEquals("1,23;45", st.formatSexagesimal())
        assertEquals("83.75", st.formatDecimal())
    }

    @Test
    fun zeroFormatting() {
        assertEquals("0;00", AbacusState(fracPlaces = 2).formatSexagesimal())
        assertEquals("0", AbacusState(fracPlaces = 0).formatSexagesimal())
        assertEquals("0", AbacusState().formatDecimal())
        assertEquals("0", AbacusState().formatFraction())
    }

    @Test
    fun parserEdgeCases() {
        assertNull(parseSexagesimal(""))
        assertNull(parseSexagesimal("60"))
        assertNull(parseSexagesimal("1;2;3"))
        assertNull(parseSexagesimal("1,,2"))
        assertNull(parseSexagesimal("1,2,3,4,5,6,7"))
        assertEquals(ParsedValue(-450, 2), parseSexagesimal("-0;07,30"))
        // Trailing comma is tolerated, as in the desktop parser.
        assertEquals(ParsedValue(61, 0), parseSexagesimal("1,1,"))
    }

    @Test
    fun parserLeadingZerosAndLimits() {
        // Leading integer zeros are dropped if the rest fits in six places.
        val v = parseSexagesimal("0,0,1,2,3,4,5")!!
        assertEquals(0, v.fracPlaces)
        assertEquals(((((1L * 60 + 2) * 60 + 3) * 60 + 4) * 60 + 5), v.scaled)

        // Decimal: largest value that fits, and one past it.
        assertEquals(maxScaledMagnitude(), parseDecimal(maxScaledMagnitude().toString(), 0))
        assertNull(parseDecimal((maxScaledMagnitude() + 1).toString(), 0))
        assertNull(parseDecimal("99999999999999999999999", 0))
        assertNull(parseDecimal("1.2.3", 2))
        assertNull(parseDecimal("abc", 2))
        assertEquals(-30L, parseDecimal("-0.5", 1))
    }

    @Test
    fun autoParserPicksNotation() {
        assertEquals(ParsedValue(5025, 1), parseNumberAuto("1,23;45", 3)) // 83;45 at 1 frac place
        assertEquals(ParsedValue(83 * 3600 + 45 * 60, 2), parseNumberAuto("83.75", 2))
        assertEquals(ParsedValue(3661, 0), parseNumberAuto("1,1,1", 2))
        assertNull(parseNumberAuto("hello", 2))
    }

    @Test
    fun overflowClampsAndFlags() {
        val st = AbacusState.fromScaledUnits(maxScaledMagnitude() + 5, 0)
        assertTrue(st.overflowFlag)
        assertEquals(maxScaledMagnitude(), st.toScaledUnits())
        assertFalse(AbacusState.fromScaledUnits(10, 0).overflowFlag)
    }

    @Test
    fun subcolInfoNames() {
        val st = AbacusState(fracPlaces = 2)
        assertEquals("diš", st.subcolInfo(4).sumerianName)
        assertEquals("u", st.subcolInfo(5).sumerianName)
        assertEquals("gin₂", st.subcolInfo(2).sumerianName)
        assertEquals("10·60⁻¹", st.subcolInfo(3).sumerianName)
        assertEquals("1/60²", st.subcolInfo(0).weightLabel)
        assertEquals("600", st.subcolInfo(7).weightLabel)
        val top = AbacusState(fracPlaces = 0)
        assertEquals("šar⁴-u", top.subcolInfo(11).sumerianName)
        assertEquals("10·60⁵", top.subcolInfo(11).weightLabel)
        assertEquals("777,600,000", top.subcolInfo(10).weightLabel)
    }

    @Test
    fun cuneiformEncoding() {
        assertEquals("𒑱", cuneiformDigit(0, 0, showZero = true)) // U+12471
        assertTrue(cuneiformDigit(0, 0, showZero = false).isEmpty())
        // 23 -> U+12399 (20) + U+12408 (3)
        assertEquals(String(Character.toChars(0x12399)) + String(Character.toChars(0x12408)), cuneiformDigit(2, 3))

        val v = parseSexagesimal("1,00;30")!!
        val st = AbacusState.fromScaledUnits(v.scaled, v.fracPlaces)
        val cu = cuneiformState(st, includeRadixMarker = true, showMedialZero = true)
        assertTrue(';' in cu)
        assertTrue(CUNEIFORM_ZERO in cu)
    }

    @Test
    fun presetsLoad() {
        assertEquals(5, TABLET_PRESETS.size)
        assertEquals("1;24,51,10", TABLET_PRESETS[0].state.formatSexagesimal())
        assertEquals("6,00", TABLET_PRESETS[2].state.formatSexagesimal())
        assertNotNull(DEFAULT_STATE)
        assertEquals("83.75", DEFAULT_STATE.formatDecimal())
    }
}
