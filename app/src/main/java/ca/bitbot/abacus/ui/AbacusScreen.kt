package ca.bitbot.abacus.ui

import android.content.ClipData
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ca.bitbot.abacus.core.AbacusState
import ca.bitbot.abacus.core.TABLET_PRESETS
import ca.bitbot.abacus.core.cuneiformState
import kotlinx.coroutines.launch

@Composable
fun AbacusScreen(vm: AbacusViewModel = viewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var showSetDialog by rememberSaveable { mutableStateOf(false) }
    var showHelp by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(vm) {
        vm.messages.collect { msg ->
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(msg)
        }
    }

    val actions = remember(vm) {
        object : BeadFrameActions {
            override fun stepRod(s: Int, delta: Int) = vm.stepRod(s, delta)
            override fun borrow(s: Int) = vm.borrow(s)
            override fun exchange(s: Int) = vm.exchange(s)
            override fun setRadix(fracPlaces: Int) = vm.setRadix(fracPlaces)
        }
    }

    val menu: @Composable () -> Unit = {
        AppMenu(
            onPreset = vm::loadPreset,
            muted = ui.muted,
            onToggleMute = { vm.setMuted(!ui.muted) },
            showRadix = ui.showRadixInCuneiform,
            onToggleShowRadix = { vm.setShowRadixInCuneiform(!ui.showRadixInCuneiform) },
            onHelp = { showHelp = true },
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        // Bars and cutout only: the keyboard is used by the dialog, so the board must not shrink for it.
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
    ) { padding ->
        BoxWithConstraints(
            Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            val wide = maxWidth > maxHeight && maxWidth >= 600.dp
            val panelWidth = (maxWidth * 0.32f).coerceIn(280.dp, 400.dp)
            if (wide) {
                Row(Modifier.fillMaxSize()) {
                    BeadFrame(
                        ui.abacus, ui.arc, actions,
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 4.dp),
                    )
                    Column(
                        Modifier
                            .width(panelWidth)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(top = 8.dp, end = 12.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ReadoutCard(ui, onSet = { showSetDialog = true }, onCopied = vm::notify, menu = menu, stacked = true)
                        Controls(ui, vm)
                    }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    ReadoutCard(ui, onSet = { showSetDialog = true }, onCopied = vm::notify, menu = menu, stacked = false,
                        modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp))
                    BeadFrame(
                        ui.abacus, ui.arc, actions,
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                    )
                    Controls(ui, vm, Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                }
            }
        }
    }

    if (showSetDialog) {
        SetValueDialog(
            current = ui.abacus,
            onApply = vm::applyInput,
            onDismiss = { showSetDialog = false },
        )
    }
    if (showHelp) HelpDialog(onDismiss = { showHelp = false })
}

/**
 * Value readouts. [stacked] puts each readout on its own full-width line, for the narrow
 * side panel; otherwise the base-60 value shares its row with the buttons.
 */
@Composable
private fun ReadoutCard(
    ui: AbacusUiState,
    onSet: () -> Unit,
    onCopied: (String) -> Unit,
    menu: @Composable () -> Unit,
    stacked: Boolean,
    modifier: Modifier = Modifier,
) {
    val st = ui.abacus
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val cuneiform = cuneiformState(st, ui.showRadixInCuneiform, showMedialZero = true)
    val base60 = st.formatSexagesimal()

    @Composable
    fun Base60Value(modifier: Modifier = Modifier) = AutoSizeText(
        base60,
        TextStyle(color = Meso.Gold, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace),
        maxSize = 28.sp,
        modifier = modifier,
    )

    Card(
        modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(
            Modifier.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Label("Base 60")
                    if (!stacked) Base60Value()
                }
                FilledTonalButton(onClick = onSet) { Text("Set value") }
                menu()
            }
            if (stacked) Base60Value(Modifier.padding(end = 10.dp))
            if (st.overflowFlag) {
                Text("Top overflow: value exceeds 6 places and was clamped",
                    color = Meso.Error, style = MaterialTheme.typography.labelMedium)
            }
            if (stacked) {
                Readout("Decimal", st.formatDecimal(12), Modifier.padding(end = 10.dp))
                Readout("Exact", st.formatFraction(), Modifier.padding(end = 10.dp))
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Readout("Decimal", st.formatDecimal(12), Modifier.weight(1f))
                    Readout("Exact", st.formatFraction(), Modifier.weight(1f))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    cuneiform,
                    fontFamily = CuneiformFont,
                    fontSize = 20.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 3,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = {
                    scope.launch {
                        clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Cuneiform", cuneiform)))
                        // Android 13+ shows its own clipboard confirmation.
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) onCopied("Cuneiform copied")
                    }
                }) {
                    Icon(AppIcons.Copy, contentDescription = "Copy Unicode cuneiform")
                }
            }
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Single-line text that shrinks (down to 11sp) rather than being cut off. */
@Composable
private fun AutoSizeText(text: String, style: TextStyle, maxSize: TextUnit, modifier: Modifier = Modifier) {
    BasicText(
        text,
        modifier,
        style = style,
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = maxSize, stepSize = 1.sp),
    )
}

@Composable
private fun Readout(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Label(label)
        AutoSizeText(
            value,
            MaterialTheme.typography.bodyMedium.copy(
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurface,
            ),
            maxSize = 16.sp,
        )
    }
}

@Composable
private fun Controls(ui: AbacusUiState, vm: AbacusViewModel, modifier: Modifier = Modifier) {
    val st = ui.abacus
    FlowRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = ui.autoCarry, onCheckedChange = vm::setAutoCarry)
            Spacer(Modifier.width(6.dp))
            Text("Auto-carry", style = MaterialTheme.typography.labelLarge)
        }
        val overflow = st.anyOverflow()
        OutlinedButton(
            onClick = vm::normalizeAll,
            colors = if (overflow) {
                ButtonDefaults.outlinedButtonColors(containerColor = Meso.Amber, contentColor = Meso.Bitumen)
            } else {
                ButtonDefaults.outlinedButtonColors()
            },
        ) { Text("Normalize") }
        OutlinedButton(onClick = vm::clear) { Text("Clear") }
    }
}

@Composable
private fun AppMenu(
    onPreset: (Int) -> Unit,
    muted: Boolean,
    onToggleMute: () -> Unit,
    showRadix: Boolean,
    onToggleShowRadix: () -> Unit,
    onHelp: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }) { Icon(AppIcons.MoreVert, contentDescription = "Menu") }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        Text(
            "TABLETS",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        )
        TABLET_PRESETS.forEachIndexed { i, p ->
            DropdownMenuItem(
                text = {
                    Column {
                        Text(p.name)
                        Text(p.subtitle, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                onClick = {
                    open = false
                    onPreset(i)
                },
            )
        }
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text("Sound") },
            trailingIcon = { Checkbox(checked = !muted, onCheckedChange = null) },
            onClick = onToggleMute,
        )
        DropdownMenuItem(
            text = { Text("Show ';' in Unicode") },
            trailingIcon = { Checkbox(checked = showRadix, onCheckedChange = null) },
            onClick = onToggleShowRadix,
        )
        DropdownMenuItem(text = { Text("How to use") }, onClick = {
            open = false
            onHelp()
        })
    }
}

@Composable
private fun SetValueDialog(current: AbacusState, onApply: (String) -> Boolean, onDismiss: () -> Unit) {
    // Start with the current value fully selected, so typing replaces it.
    var text by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        val v = current.formatSexagesimal()
        mutableStateOf(TextFieldValue(v, selection = TextRange(0, v.length)))
    }
    var error by rememberSaveable { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    fun submit() {
        if (onApply(text.text)) onDismiss() else error = true
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Set value") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Enter decimal (83.75) or base 60 (1,23;45). Commas separate base-60 places; " +
                        "';' marks the fractional part.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        error = false
                    },
                    singleLine = true,
                    isError = error,
                    modifier = Modifier.focusRequester(focus),
                    supportingText = if (error) {
                        { Text("Not a valid number, or too large for 6 places") }
                    } else {
                        null
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                )
            }
        },
        confirmButton = { TextButton(onClick = ::submit) { Text("Apply") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun HelpDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("How to use") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val items = listOf(
                    "Six base-60 places. Each place has a tens rod (blue, counts to 6) and a ones rod (red, counts to 10).",
                    "Tap below the bar to raise one bead; tap above the bar to lower one.",
                    "Swipe up or down on a rod to add or remove one bead.",
                    "Long-press a rod to unbundle one bead into the rod to its right (1 ten → 10 ones, 1 sixty → 6 tens).",
                    "A rod that reaches its limit glows amber. Tap its badge (10→1 or 6→1) to bundle into the rod on its left, " +
                        "or turn on Auto-carry.",
                    "Drag the gold ; marker sideways to move the radix point. You can also tap the gap between two places.",
                    "The ⋮ menu loads historical tablets, such as YBC 7289's √2.",
                )
                items.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                HorizontalDivider()
                Text(
                    "Cuneiform font: Noto Sans Cuneiform, © Google, SIL Open Font License 1.1.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
