package moe.styx.common.compose.components.search

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.styx.common.compose.components.misc.PrimarySelectableObject
import moe.styx.common.compose.components.misc.SecondarySelectableObject
import moe.styx.common.compose.utils.SearchState
import moe.styx.common.data.Category

@Composable
fun CategoryFilterBar(initialState: SearchState, availableCategories: List<Category>, onChange: (List<Category>) -> Unit) {
    val sortedCategories = remember(availableCategories) {
        availableCategories.sortedByDescending { it.sort }
    }
    FilterBar(
        sortedItems = sortedCategories,
        availableItems = availableCategories,
        initialSelected = initialState.selectedCategories,
        onChange = onChange
    ) { category, isSelected, onToggle ->
        PrimarySelectableObject(category.name, isSelected, onSelection = onToggle)
    }
}

@Composable
fun GenreFilterBar(initialState: SearchState, availableGenres: List<String>, onChange: (List<String>) -> Unit) {
    val sortedGenres = remember(availableGenres) {
        availableGenres.sortedWith { a, b -> a.compareTo(b, ignoreCase = true) }
    }
    FilterBar(
        sortedItems = sortedGenres,
        availableItems = availableGenres,
        initialSelected = initialState.selectedGenres,
        onChange = onChange
    ) { genre, isSelected, onToggle ->
        SecondarySelectableObject(genre, isSelected, onSelection = onToggle)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> FilterBar(
    sortedItems: List<T>,
    availableItems: List<T>,
    initialSelected: List<T>,
    onChange: (List<T>) -> Unit,
    itemContent: @Composable (item: T, isSelected: MutableState<Boolean>, onToggle: (Boolean) -> Unit) -> Unit
) {
    val availableSet = remember(availableItems) { availableItems.toHashSet() }
    val selected = remember(initialSelected, availableSet) {
        initialSelected.filterTo(mutableListOf()) { it in availableSet }
    }
    FlowRow(Modifier.padding(7.dp, 2.dp, 7.dp, 10.dp)) {
        for (item in sortedItems) {
            val isSelected = remember(item) { mutableStateOf(item in selected) }
            itemContent(item, isSelected) { checked ->
                if (checked) {
                    if (item !in selected) selected.add(item)
                } else {
                    selected.remove(item)
                }
                onChange(selected.toList())
            }
        }
    }
}
