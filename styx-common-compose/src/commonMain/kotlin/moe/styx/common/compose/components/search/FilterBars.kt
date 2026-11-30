package moe.styx.common.compose.components.search

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.styx.common.compose.components.misc.PrimarySelectableObject
import moe.styx.common.compose.components.misc.SecondarySelectableObject
import moe.styx.common.compose.utils.SearchState
import moe.styx.common.data.Category

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CategoryFilterBar(initialState: SearchState, availableCategories: List<Category>, onChange: (List<Category>) -> Unit) {
    val sortedCategories = remember(availableCategories) {
        availableCategories.sortedByDescending { it.sort }
    }
    val availableSet = remember(availableCategories) { availableCategories.toHashSet() }
    val selected = remember(initialState.selectedCategories, availableSet) {
        initialState.selectedCategories.filterTo(mutableListOf()) { it in availableSet }
    }
    FlowRow(Modifier.padding(7.dp, 2.dp, 7.dp, 10.dp)) {
        for (category in sortedCategories) {
            val isSelected = remember(category) { mutableStateOf(category in selected) }
            PrimarySelectableObject(category.name, isSelected) {
                if (it) {
                    if (category !in selected) selected.add(category)
                } else {
                    selected.remove(category)
                }
                onChange(selected.toList())
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GenreFilterBar(initialState: SearchState, availableGenres: List<String>, onChange: (List<String>) -> Unit) {
    val sortedGenres = remember(availableGenres) {
        availableGenres.sortedWith(Comparator { a, b -> a.compareTo(b, ignoreCase = true) })
    }
    val availableSet = remember(availableGenres) { availableGenres.toHashSet() }
    val selected = remember(initialState.selectedGenres, availableSet) {
        initialState.selectedGenres.filterTo(mutableListOf()) { it in availableSet }
    }
    FlowRow(Modifier.padding(7.dp, 2.dp, 7.dp, 10.dp)) {
        for (genre in sortedGenres) {
            val isSelected = remember(genre) { mutableStateOf(genre in selected) }
            SecondarySelectableObject(genre, isSelected) {
                if (it) {
                    if (genre !in selected) selected.add(genre)
                } else {
                    selected.remove(genre)
                }
                onChange(selected.toList())
            }
        }
    }
}