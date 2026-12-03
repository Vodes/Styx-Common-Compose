package moe.styx.common.compose.components.misc

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.styx.common.compose.components.AppShapes
import moe.styx.common.compose.components.buttons.ExpandIconButton
import moe.styx.common.compose.components.buttons.IconButtonWithTooltip
import moe.styx.common.compose.extensions.requestFocusSafely
import moe.styx.common.compose.utils.LocalIsTv
import moe.styx.common.extension.eqI

object Toggles {
    val colEndPadding: PaddingValues = PaddingValues(8.dp, 4.dp, 8.dp, 7.dp)
    val rowStartPadding: PaddingValues = PaddingValues(8.dp, 4.dp, 4.dp, 4.dp)
    val rowEndPadding: PaddingValues = PaddingValues(4.dp, 4.dp, 8.dp, 4.dp)

    @Composable
    fun Modifier.settingsContainer() =
        this.padding(5.dp)
            .clip(AppShapes.large)
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceColorAtElevation(2.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f), AppShapes.large)

    @Composable
    fun ContainerSwitch(
        title: String,
        description: String? = null,
        modifier: Modifier = Modifier.fillMaxWidth(),
        paddingValues: PaddingValues = PaddingValues(8.dp, 4.dp),
        switchColors: SwitchColors = SwitchDefaults.colors(),
        clipShape: Shape = AppShapes.large,
        enabled: Boolean = true,
        value: Boolean,
        onValueChange: (Boolean) -> Unit
    ) {
        val isTv = LocalIsTv.current
        var switchValue by remember(value) { mutableStateOf(value) }

        if (isTv) {
            TvSettingRow(
                title = title,
                description = description,
                modifier = modifier,
                shape = clipShape,
                enabled = enabled,
                onActivate = {
                    switchValue = !switchValue
                    onValueChange(switchValue)
                }
            ) { isFocused ->
                Text(
                    text = if (switchValue) "On" else "Off",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = when {
                        isFocused -> MaterialTheme.colorScheme.onPrimaryContainer
                        switchValue -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
            return
        }

        TvSelectableSurface(
            onActivate = {
                switchValue = !switchValue
                onValueChange(switchValue)
            },
            modifier = modifier.padding(paddingValues),
            shape = clipShape,
            enabled = enabled,
            nonTvElevation = 6.dp,
            nonTvShadowElevation = 2.dp
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.padding(10.dp).weight(1f), horizontalAlignment = Alignment.Start) {
                    Text(title, style = MaterialTheme.typography.bodyLarge)
                    if (!description.isNullOrBlank()) {
                        Text(description, Modifier.padding(1.dp, 3.dp), style = MaterialTheme.typography.bodySmall)
                    }
                }
                Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.End) {
                    Switch(
                        switchValue,
                        { updated ->
                            switchValue = updated
                            onValueChange(switchValue)
                        },
                        colors = switchColors,
                        enabled = enabled,
                        modifier = Modifier.focusProperties {
                            canFocus = false
                        }
                    )
                }
            }
        }
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    fun ContainerRadioSelect(
        title: String,
        description: String? = null,
        modifier: Modifier = Modifier.fillMaxWidth(),
        paddingValues: PaddingValues = PaddingValues(8.dp, 4.dp),
        clipShape: Shape = AppShapes.large,
        value: String? = null,
        choices: List<String>,
        onValueChange: (String) -> Unit
    ) {
        val isTv = LocalIsTv.current
        var currentValue by remember(value, choices) { mutableStateOf(value ?: choices.first()) }
        if (isTv && choices.isNotEmpty()) {
            var showPicker by remember { mutableStateOf(false) }
            val rowRequester = remember { FocusRequester() }
            val scope = rememberCoroutineScope()

            TvSettingRow(
                title = title,
                description = description,
                modifier = modifier,
                shape = clipShape,
                focusRequester = rowRequester,
                onActivate = { showPicker = true }
            ) { isFocused ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = currentValue,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isFocused) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary
                    )
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = if (isFocused) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (showPicker) {
                TvChoicePickerDialog(
                    title = title,
                    description = description,
                    choices = choices,
                    currentValue = currentValue,
                    onSelect = { chosen ->
                        currentValue = chosen
                        onValueChange(chosen)
                        showPicker = false
                        scope.launch {
                            delay(32)
                            rowRequester.requestFocusSafely()
                        }
                    },
                    onDismiss = {
                        showPicker = false
                        scope.launch {
                            delay(32)
                            rowRequester.requestFocusSafely()
                        }
                    }
                )
            }
            return
        }
        Surface(
            modifier = modifier.padding(paddingValues),
            shape = clipShape,
            color = MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp),
            shadowElevation = 2.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f))
        ) {
            Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.Start) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                if (!description.isNullOrBlank()) {
                    Text(description, Modifier.padding(4.dp), style = MaterialTheme.typography.bodySmall)
                }
                FlowRow(Modifier.padding(4.dp), verticalArrangement = Arrangement.Top) {
                    for (choice in choices) {
                        val interactionSource = remember { MutableInteractionSource() }
                        Row(
                            Modifier.padding(8.dp, 4.dp).clickable(interactionSource, null) {
                                currentValue = choice
                                onValueChange(currentValue)
                            },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = currentValue eqI choice, onClick = {
                                currentValue = choice
                                onValueChange(currentValue)
                            })
                            Text(choice, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }

    @Composable
    fun ContainerStepper(
        title: String,
        description: String? = null,
        modifier: Modifier = Modifier.fillMaxWidth(),
        paddingValues: PaddingValues = PaddingValues(8.dp, 4.dp),
        clipShape: Shape = AppShapes.large,
        enabled: Boolean = true,
        decreaseTooltip: String = "Decrease",
        increaseTooltip: String = "Increase",
        canDecrease: Boolean = enabled,
        canIncrease: Boolean = enabled,
        onDecrease: () -> Unit,
        onIncrease: () -> Unit
    ) {
        val decreaseEnabled = enabled && canDecrease
        val increaseEnabled = enabled && canIncrease
        Surface(
            modifier = modifier.padding(paddingValues),
            shape = clipShape,
            color = MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp),
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = 2.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f))
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.padding(10.dp).weight(1f), horizontalAlignment = Alignment.Start) {
                    Text(title, style = MaterialTheme.typography.bodyLarge)
                    if (!description.isNullOrBlank()) {
                        Text(description, Modifier.padding(1.dp, 3.dp), style = MaterialTheme.typography.bodySmall)
                    }
                }
                Row(
                    Modifier.padding(10.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButtonWithTooltip(
                        Icons.Outlined.Remove,
                        decreaseTooltip,
                        enabled = decreaseEnabled,
                        tint = if (decreaseEnabled) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                        },
                        onClick = onDecrease
                    )
                    IconButtonWithTooltip(
                        Icons.Outlined.Add,
                        increaseTooltip,
                        enabled = increaseEnabled,
                        tint = if (increaseEnabled) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                        },
                        onClick = onIncrease
                    )
                }
            }
        }
    }
}

@Composable
private fun TvSettingRow(
    title: String,
    description: String?,
    modifier: Modifier = Modifier,
    shape: Shape = AppShapes.large,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
    onActivate: () -> Unit,
    trailing: @Composable (Boolean) -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    TvSelectableSurface(
        onActivate = onActivate,
        modifier = modifier.padding(horizontal = 4.dp, vertical = 3.dp),
        shape = shape,
        enabled = enabled,
        focusRequester = focusRequester,
        onFocusedChanged = { isFocused = it }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                if (!description.isNullOrBlank()) {
                    Text(
                        description,
                        Modifier.padding(top = 2.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isFocused) {
                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
            trailing(isFocused)
        }
    }
}

@Composable
private fun TvChoicePickerDialog(
    title: String,
    description: String?,
    choices: List<String>,
    currentValue: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val selectedIdx = remember(currentValue, choices) {
        choices.indexOfFirst { it eqI currentValue }.coerceAtLeast(0)
    }
    val initialRequester = remember { FocusRequester() }

    LaunchedEffect(selectedIdx) {
        delay(48)
        initialRequester.requestFocusSafely()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.62f))
                .onPreviewKeyEvent {
                    if (it.type == KeyEventType.KeyUp && (it.key == Key.Back || it.key == Key.Escape)) {
                        onDismiss()
                        true
                    } else {
                        false
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.42f)
                    .heightIn(max = 440.dp),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.32f)),
                tonalElevation = 0.dp,
                shadowElevation = 8.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!description.isNullOrBlank()) {
                        Text(
                            text = description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(choices, key = { _, c -> c }, contentType = { _, _ -> "choice" }) { idx, choice ->
                            TvChoicePickerOptionRow(
                                choice = choice,
                                isSelected = currentValue eqI choice,
                                focusRequester = if (idx == selectedIdx) initialRequester else null,
                                onSelect = { onSelect(choice) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvChoicePickerOptionRow(
    choice: String,
    isSelected: Boolean,
    focusRequester: FocusRequester?,
    onSelect: () -> Unit
) {
    var optionFocused by remember { mutableStateOf(false) }
    TvSelectableSurface(
        onActivate = onSelect,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        focusRequester = focusRequester,
        onFocusedChanged = { optionFocused = it }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = choice,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isSelected || optionFocused) FontWeight.SemiBold else FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            if (isSelected) {
                Surface(
                    shape = CircleShape,
                    color = if (optionFocused) {
                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.16f)
                    } else {
                        MaterialTheme.colorScheme.tertiaryContainer
                    }
                ) {
                    Icon(
                        Icons.Default.Check,
                        contentDescription = "Selected",
                        modifier = Modifier.padding(4.dp).size(14.dp),
                        tint = if (optionFocused) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onTertiaryContainer
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun ExpandableSettings(
    title: String,
    isExpanded: Boolean,
    onExpandClick: () -> Unit,
    withContainer: Boolean = true,
    content: (@Composable ColumnScope.() -> Unit)
) {
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        Modifier.padding(5.dp).clickable(interactionSource, null) {
            onExpandClick()
        },
        shape = AppShapes.medium,
        color = MaterialTheme.colorScheme.surfaceColorAtElevation(2.dp),
        shadowElevation = 2.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
    ) {
        Column {
            Row(Modifier.fillMaxWidth().padding(3.dp)) {
                Text(title, modifier = Modifier.padding(5.dp).weight(1f), style = MaterialTheme.typography.headlineSmall)
                ExpandIconButton(isExpanded = isExpanded, onClick = onExpandClick)
            }
            AnimatedVisibility(isExpanded) {
                if (withContainer) {
                    Column(Modifier.padding(5.dp).fillMaxWidth()) {
                        content()
                    }
                } else {
                    Column(Modifier.fillMaxWidth()) {
                        content()
                    }
                }
            }
        }
    }
}
