package ca.bitbot.abacus.ui

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import ca.bitbot.abacus.audio.SoundEngine
import ca.bitbot.abacus.core.AbacusState
import ca.bitbot.abacus.core.DEFAULT_STATE
import ca.bitbot.abacus.core.NUM_PLACES
import ca.bitbot.abacus.core.NUM_SUBCOLS
import ca.bitbot.abacus.core.TABLET_PRESETS
import ca.bitbot.abacus.core.parseNumberAuto
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** A carry (gold) or borrow (orange) arc animated between two rods. */
data class ArcEvent(val id: Int, val from: Int, val to: Int, val isBorrow: Boolean)

data class AbacusUiState(
    val abacus: AbacusState,
    val autoCarry: Boolean,
    val muted: Boolean,
    val showRadixInCuneiform: Boolean,
    val arc: ArcEvent? = null,
)

class AbacusViewModel(app: Application, private val saved: SavedStateHandle) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val sound = SoundEngine().apply {
        muted = prefs.getBoolean(KEY_MUTED, false)
        start()
    }

    private val _ui = MutableStateFlow(
        AbacusUiState(
            abacus = restoreAbacus() ?: DEFAULT_STATE,
            autoCarry = saved[KEY_AUTO_CARRY] ?: false,
            muted = sound.muted,
            showRadixInCuneiform = saved[KEY_SHOW_RADIX] ?: true,
        ),
    )
    val ui: StateFlow<AbacusUiState> = _ui.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    /** One-off user feedback, shown as a snackbar. */
    val messages: SharedFlow<String> = _messages

    private var arcCounter = 0

    private val abacus get() = _ui.value.abacus

    private fun setAbacus(next: AbacusState, arc: ArcEvent? = null) {
        _ui.update { it.copy(abacus = next, arc = arc ?: it.arc) }
        saved[KEY_COUNTS] = next.counts.toIntArray()
        saved[KEY_FRAC] = next.fracPlaces
        saved[KEY_NEG] = next.negative
        saved[KEY_OVF] = next.overflowFlag
    }

    private fun arc(from: Int, to: Int, isBorrow: Boolean) = ArcEvent(++arcCounter, from, to, isBorrow)

    // --- Bead frame gestures (return true when the board changed, for haptics) ---

    /** Tap or swipe on rod [s]: +1 raises one bead, -1 lowers one. */
    fun stepRod(s: Int, delta: Int): Boolean {
        val autoCarry = _ui.value.autoCarry
        val next = abacus.addSubcol(s, delta, autoCarry, AbacusState.beadCapacity(s)) ?: return false
        sound.playBeadClick(s)
        val carried = autoCarry && delta > 0 && next.counts[s] == 0 && s + 1 < NUM_SUBCOLS
        setAbacus(next, if (carried) arc(s, s + 1, false) else null)
        return true
    }

    /** Long-press on rod [s]: unbundle one bead into the rod to its right. */
    fun borrow(s: Int): Boolean {
        val st = abacus
        if (s == 0) {
            _messages.tryEmit("Nothing to the right of the last rod to unbundle into")
            return false
        }
        if (st.counts[s] <= 0) {
            _messages.tryEmit("This rod is empty: nothing to unbundle")
            return false
        }
        val next = st.borrowSubcol(s, AbacusState.beadCapacity(s - 1))
        if (next == null) {
            val r = AbacusState.subcolRadix(s - 1)
            val name = st.subcolInfo(s - 1).sumerianName
            _messages.tryEmit("Can't unbundle: $name must be empty to take $r beads")
            return false
        }
        sound.playBorrow()
        setAbacus(next, arc(s, s - 1, true))
        return true
    }

    /** Tap on an overflowing rod's bundle badge: exchange radix beads for one on the left. */
    fun exchange(s: Int): Boolean {
        val next = abacus.exchangeSubcol(s) ?: return false
        sound.playExchange()
        setAbacus(next, if (s + 1 < NUM_SUBCOLS) arc(s, s + 1, false) else null)
        return true
    }

    fun setRadix(fracPlaces: Int): Boolean {
        val f = fracPlaces.coerceIn(0, NUM_PLACES)
        if (f == abacus.fracPlaces) return false
        sound.playRadixMove()
        setAbacus(abacus.withFracPlaces(f))
        return true
    }

    // --- Toolbar actions ---

    fun setAutoCarry(on: Boolean) {
        _ui.update { it.copy(autoCarry = on) }
        saved[KEY_AUTO_CARRY] = on
        if (on && abacus.anyOverflow()) {
            setAbacus(abacus.normalized())
            sound.playExchange()
        }
    }

    fun normalizeAll() {
        setAbacus(abacus.normalized())
        sound.playExchange()
    }

    fun clear() {
        setAbacus(abacus.cleared())
        sound.playClear()
    }

    fun loadPreset(index: Int) {
        val preset = TABLET_PRESETS.getOrNull(index) ?: return
        setAbacus(preset.state)
        sound.playExchange()
    }

    /** Parses decimal or sexagesimal input; returns false (and changes nothing) if invalid. */
    fun applyInput(text: String): Boolean {
        val v = parseNumberAuto(text, abacus.fracPlaces) ?: return false
        setAbacus(AbacusState.fromScaledUnits(v.scaled, v.fracPlaces))
        sound.playExchange()
        return true
    }

    fun setMuted(m: Boolean) {
        sound.muted = m
        prefs.edit { putBoolean(KEY_MUTED, m) }
        _ui.update { it.copy(muted = m) }
    }

    fun setShowRadixInCuneiform(show: Boolean) {
        saved[KEY_SHOW_RADIX] = show
        _ui.update { it.copy(showRadixInCuneiform = show) }
    }

    fun notify(message: String) {
        _messages.tryEmit(message)
    }

    private fun restoreAbacus(): AbacusState? {
        val counts = saved.get<IntArray>(KEY_COUNTS) ?: return null
        if (counts.size != NUM_SUBCOLS) return null
        return AbacusState(
            counts = counts.toList(),
            fracPlaces = saved[KEY_FRAC] ?: 2,
            negative = saved[KEY_NEG] ?: false,
            overflowFlag = saved[KEY_OVF] ?: false,
        )
    }

    override fun onCleared() {
        sound.release()
    }

    private companion object {
        const val KEY_COUNTS = "counts"
        const val KEY_FRAC = "frac"
        const val KEY_NEG = "neg"
        const val KEY_OVF = "ovf"
        const val KEY_AUTO_CARRY = "autoCarry"
        const val KEY_SHOW_RADIX = "showRadix"
        const val KEY_MUTED = "muted"
    }
}
