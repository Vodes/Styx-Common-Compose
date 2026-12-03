package moe.styx.common.compose.components.search

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.xxfast.kstore.KStore
import kotlinx.coroutines.flow.MutableStateFlow
import moe.styx.common.compose.components.AppShapes
import moe.styx.common.compose.components.buttons.IconButtonWithTooltip
import moe.styx.common.compose.components.misc.StyxDropdownMenu
import moe.styx.common.compose.components.misc.styxMenuDividerColor
import moe.styx.common.compose.utils.SearchState
import moe.styx.common.compose.utils.SortType
import moe.styx.common.data.Category
import moe.styx.common.util.launchGlobal

class MediaSearch(
    private val searchStore: KStore<SearchState>,
    private val initialState: SearchState,
    private val availableGenres: List<String>,
    private val availableCategories: List<Category>,
    private val favs: Boolean = false
) {
    private val _stateEmitter = MutableStateFlow(initialState)
    val stateEmitter: MutableStateFlow<SearchState>
        get() = _stateEmitter
    val currentState: SearchState
        get() = _stateEmitter.value
    val genres: List<String>
        get() = availableGenres
    val categories: List<Category>
        get() = availableCategories
    val supportsFilters: Boolean
        get() = !favs

    fun updateState(transform: (SearchState) -> SearchState) {
        val updatedState = transform(_stateEmitter.value)
        if (updatedState == _stateEmitter.value) {
            return
        }
        _stateEmitter.value = updatedState
        launchGlobal { searchStore.set(updatedState) }
    }

    @Composable
    fun Component(modifier: Modifier = Modifier) {
        var showFilters by remember { mutableStateOf(false) }
        val internalState by stateEmitter.collectAsState(initialState)

        OutlinedTextField(
            modifier = modifier,
            singleLine = true,
            value = internalState.search,
            shape = AppShapes.medium,
            label = { Text("Search") },
            onValueChange = {
                updateState { state -> state.copy(search = it) }
            },
            leadingIcon = {
                Icon(Icons.Default.Search, "Search")
            },
            trailingIcon = {
                var showSort by remember { mutableStateOf(false) }
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!favs) {
                        IconButtonWithTooltip(if (showFilters) Icons.Filled.FilterAltOff else Icons.Filled.FilterAlt, "Show filters") {
                            showFilters = !showFilters
                        }
                    }
                    Box {
                        IconButtonWithTooltip(Icons.Filled.MoreVert, "Sorting") { showSort = true }
                        SortDropdown(showSort, internalState, onDismiss = { showSort = false }) {
                            updateState { state -> state.copy(sortType = it.first, sortDescending = it.second) }
                        }
                    }
                }
            }
        )

        AnimatedVisibility(showFilters) {
            Surface(Modifier.fillMaxWidth().padding(7.dp)) {
                ElevatedCard(Modifier.fillMaxWidth().padding(3.dp)) {
                    Column {
                        Text("Category", Modifier.padding(7.dp, 4.dp, 7.dp, 3.dp))
                        CategoryFilterBar(internalState, availableCategories) {
                            updateState { state -> state.copy(selectedCategories = it) }
                        }

                        Text("Genre", Modifier.padding(7.dp, 4.dp, 7.dp, 3.dp))
                        GenreFilterBar(internalState, availableGenres) {
                            updateState { state -> state.copy(selectedGenres = it) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SortDropdown(expanded: Boolean, initialState: SearchState, onDismiss: () -> Unit, onChange: (Pair<SortType, Boolean>) -> Unit) {
    val initialType = initialState.sortType
    val descending = initialState.sortDescending
    val colors = MaterialTheme.colorScheme
    StyxDropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(min = 210.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Sort by",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurfaceVariant
            )
            IconButtonWithTooltip(
                if (descending) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp,
                if (descending) "Descending (click for ascending)" else "Ascending (click for descending)",
                tint = colors.primary
            ) { onChange(initialType to !descending) }
        }
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
            color = styxMenuDividerColor()
        )
        SortType.entries.forEach { type ->
            val selected = initialType == type
            DropdownMenuItem(
                text = {
                    Text(
                        text = type.displayName,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) colors.primary else colors.onSurface
                    )
                },
                trailingIcon = if (selected) {
                    {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Selected",
                            tint = colors.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                } else null,
                onClick = {
                    if (!selected) {
                        onChange(type to descending)
                    }
                }
            )
        }
    }
}
