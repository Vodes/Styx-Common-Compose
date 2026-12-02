package moe.styx.common.compose.utils

import kotlinx.serialization.Serializable
import moe.styx.common.compose.extensions.find
import moe.styx.common.data.Category
import moe.styx.common.data.Favourite
import moe.styx.common.data.Media

@Serializable
enum class SortType(val displayName: String) {
    ADDED("Added"),
    NAME("Name"),
    ENGLISH("English Name"),
    ROMAJI("Romaji Name")
}

@Serializable
data class SearchState(
    val search: String = "",
    val selectedGenres: List<String> = emptyList(),
    val selectedCategories: List<Category> = emptyList(),
    val sortType: SortType = SortType.ADDED,
    val sortDescending: Boolean = true
) {
    fun filterMedia(
        mediaList: List<Media>,
        favourites: List<Favourite> = emptyList(),
        minSearchLength: Int = 3
    ): List<Media> {
        val lowerSearch = search.trim().lowercase()
        val filterCategories = favourites.isEmpty() && selectedCategories.isNotEmpty()
        val selectedCategoryIds = if (filterCategories) {
            selectedCategories.mapTo(HashSet(selectedCategories.size)) { it.GUID.lowercase() }
        } else {
            null
        }
        val filterGenres = favourites.isEmpty() && selectedGenres.isNotEmpty()
        val selectedGenreNames = if (filterGenres) {
            selectedGenres.mapTo(HashSet(selectedGenres.size)) { it.lowercase() }
        } else {
            null
        }
        val filterSearch = lowerSearch.length >= minSearchLength

        val filtered = if (!filterCategories && !filterGenres && !filterSearch) {
            mediaList
        } else {
            mediaList.filter { media ->
                if (selectedCategoryIds != null && (media.categoryID?.lowercase() ?: "") !in selectedCategoryIds) {
                    return@filter false
                }
                if (selectedGenreNames != null) {
                    val hasMatchingGenre = media.genres
                        ?.splitToSequence(",")
                        ?.any { it.trim().lowercase() in selectedGenreNames } == true
                    if (!hasMatchingGenre) return@filter false
                }
                if (filterSearch) {
                    val matches = if (lowerSearch.length <= 2) {
                        media.name.contains(lowerSearch, ignoreCase = true) ||
                            (media.nameEN?.contains(lowerSearch, ignoreCase = true) == true) ||
                            (media.nameJP?.contains(lowerSearch, ignoreCase = true) == true)
                    } else {
                        media.find(lowerSearch)
                    }
                    if (!matches) return@filter false
                }
                true
            }
        }

        return if (favourites.isNotEmpty() && sortType == SortType.ADDED) {
            val favouritesByMediaId = HashMap<String, Long>(favourites.size)
            for (fav in favourites) {
                favouritesByMediaId[fav.mediaID.lowercase()] = fav.added
            }
            val keyed = filtered.map { m -> m to (favouritesByMediaId[m.GUID.lowercase()] ?: 0L) }
            val sorted = if (sortDescending) keyed.sortedByDescending { it.second } else keyed.sortedBy { it.second }
            sorted.map { it.first }
        } else {
            when (sortType) {
                SortType.ADDED -> if (sortDescending) filtered.sortedByDescending { it.added } else filtered.sortedBy { it.added }

                SortType.NAME -> filtered.sortedWith(
                    if (sortDescending) {
                        Comparator { a, b -> b.name.compareTo(a.name, ignoreCase = true) }
                    } else {
                        Comparator { a, b -> a.name.compareTo(b.name, ignoreCase = true) }
                    }
                )

                SortType.ROMAJI -> filtered.sortedWith(
                    if (sortDescending) {
                        Comparator { a, b -> (b.nameJP ?: "").compareTo(a.nameJP ?: "", ignoreCase = true) }
                    } else {
                        Comparator { a, b -> (a.nameJP ?: "").compareTo(b.nameJP ?: "", ignoreCase = true) }
                    }
                )

                SortType.ENGLISH -> filtered.sortedWith(
                    if (sortDescending) {
                        Comparator { a, b -> (b.nameEN ?: "").compareTo(a.nameEN ?: "", ignoreCase = true) }
                    } else {
                        Comparator { a, b -> (a.nameEN ?: "").compareTo(b.nameEN ?: "", ignoreCase = true) }
                    }
                )
            }
        }
    }
}
