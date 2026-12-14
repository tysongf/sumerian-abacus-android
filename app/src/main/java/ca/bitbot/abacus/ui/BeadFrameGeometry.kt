package ca.bitbot.abacus.ui

import ca.bitbot.abacus.core.AbacusState
import ca.bitbot.abacus.core.NUM_PLACES

/**
 * Pixel layout of the bead frame, shared by drawing and hit-testing so both always agree.
 * [dp] is the number of pixels per dp.
 */
class BeadFrameGeometry(val width: Float, val height: Float, val dp: Float) {

    private val frameMargin = 10f * dp
    private val usable = maxOf(240f * dp, width - 2f * (frameMargin + 2f * dp))

    val bayGap = (usable * 0.015f).coerceIn(6f * dp, 14f * dp)
    val bayW = (usable - (NUM_PLACES - 1) * bayGap) / NUM_PLACES
    val totalW = NUM_PLACES * bayW + (NUM_PLACES - 1) * bayGap
    val leftX = (width - totalW) * 0.5f

    // Tablet strip
    val stripTop = 2f * dp
    val stripH = (height * 0.15f).coerceIn(52f * dp, 92f * dp)
    val stripLeft = leftX - 8f * dp
    val stripRight = leftX + totalW + 8f * dp

    // Cedar frame and its dark inner well
    val frameTop = stripTop + stripH + 16f * dp
    val frameBot = height - 4f * dp
    val frameLeft = leftX - frameMargin
    val frameRight = leftX + totalW + frameMargin
    private val innerPad = 9f * dp
    val innerTop = frameTop + innerPad
    val innerBot = frameBot - innerPad
    val innerLeft = frameLeft + innerPad
    val innerRight = frameRight - innerPad

    // Header (names, weights, counts), rods, bottom labels
    val headerH = 50f * dp
    val rodTop = innerTop + headerH
    val rodBot = innerBot - 18f * dp
    val rodH = maxOf(80f * dp, rodBot - rodTop)
    val barY = rodTop + rodH * 0.44f

    fun bayX(visualIdx: Int): Float = leftX + visualIdx * (bayW + bayGap)

    /** Bay index from the left for a place (place 5 is leftmost). */
    fun visualBay(place: Int): Int = NUM_PLACES - 1 - place

    fun subcolCenterX(s: Int): Float {
        val bx = bayX(visualBay(s / 2))
        return bx + if (s % 2 == 1) bayW * 0.27f else bayW * 0.73f
    }

    val laneW: Float get() = bayW * 0.43f

    /** X of the radix divider when there are [intBays] integer bays (may be fractional while animating). */
    fun radixX(intBays: Float): Float = leftX + intBays * (bayW + bayGap) - bayGap * 0.5f

    fun radixXForFrac(fracPlaces: Int): Float = radixX((NUM_PLACES - fracPlaces).toFloat())

    /** Inverse of [radixX], clamped to the board: integer-bay position under [x]. */
    fun intBaysAt(x: Float): Float =
        ((x - leftX + bayGap * 0.5f) / (bayW + bayGap)).coerceIn(0f, NUM_PLACES.toFloat())

    // Beads

    fun beadH(s: Int): Float {
        val cap = AbacusState.beadCapacity(s)
        return ((barY - rodTop - 8f * dp) / (cap + 0.8f)).coerceIn(6f * dp, 17f * dp)
    }

    fun beadW(s: Int): Float = minOf(laneW * 0.9f, beadH(s) * 2.15f)

    private fun stepY(s: Int): Float = beadH(s) + 1.6f * dp

    /** Center Y of a raised bead [slot] places above the reckoning bar (0 = touching it). */
    fun raisedY(s: Int, slot: Float): Float = (barY - 8f * dp) - slot * stepY(s) - beadH(s) * 0.5f

    /** Center Y of bead [b] resting at the bottom of the rod. */
    fun restY(s: Int, b: Int): Float {
        val cap = AbacusState.beadCapacity(s)
        return (rodBot - 5f * dp) - (cap - 1 - b) * stepY(s) - beadH(s) * 0.5f
    }

    // Hit testing

    sealed interface Hit {
        data class Radix(val fracPlaces: Int) : Hit
        data class Header(val subcol: Int) : Hit
        data class Rod(val subcol: Int) : Hit
    }

    /** The rod whose half-bay lane contains [x], or -1. */
    fun subcolAtX(x: Float): Int {
        for (vi in 0 until NUM_PLACES) {
            val bx = bayX(vi)
            if (x >= bx && x < bx + bayW) {
                val place = NUM_PLACES - 1 - vi
                val tens = x < bx + bayW * 0.5f
                return place * 2 + if (tens) 1 else 0
            }
        }
        return -1
    }

    fun hitTest(x: Float, y: Float): Hit? {
        if (y < stripTop || y > frameBot) return null
        // Radix dividers sit in the gaps between bays (and just outside the outer bays).
        val tol = maxOf(bayGap * 0.5f + 4f * dp, 10f * dp)
        var bestF = -1
        var bestD = Float.MAX_VALUE
        for (f in 0..NUM_PLACES) {
            val d = kotlin.math.abs(x - radixXForFrac(f))
            if (d < tol && d < bestD) {
                bestD = d
                bestF = f
            }
        }
        val s = subcolAtX(x)
        val inLaneCore = s >= 0 && kotlin.math.abs(x - subcolCenterX(s)) < laneW * 0.5f
        if (bestF >= 0 && !inLaneCore) return Hit.Radix(bestF)
        if (y < frameTop) return if (bestF >= 0) Hit.Radix(bestF) else null
        if (s < 0) return null
        return if (y < rodTop) Hit.Header(s) else Hit.Rod(s)
    }
}
