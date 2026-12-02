package moe.styx.common.compose.components.about.sections

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.styx.common.compose.components.about.BasicChip
import moe.styx.common.compose.viewmodels.MainDataViewModelStorage
import moe.styx.common.extension.toBoolean

@Composable
internal fun StatsSection(storage: MainDataViewModelStorage) {
    val chipColor = MaterialTheme.colorScheme.secondaryContainer.copy(0.6f)
    val (uniqueShows, movies) = remember(storage.mediaList) {
        var shows = 0
        var movieCount = 0
        for (media in storage.mediaList) {
            if (media.isSeries.toBoolean()) {
                if (media.prequel.isNullOrBlank()) shows++
            } else {
                movieCount++
            }
        }
        shows to movieCount
    }
    val episodes = storage.entryList.size - movies
    Text("Stats", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(5.dp))
    FlowRow(itemVerticalAlignment = Alignment.CenterVertically) {
        BasicChip("Shows: $uniqueShows", Icons.Default.LiveTv, "Shows", chipColor)
        BasicChip("Episodes: $episodes", Icons.Default.VideoLibrary, "Episodes", chipColor)
        BasicChip("Movies: $movies", Icons.Default.Movie, "Movies", chipColor)
    }
}
