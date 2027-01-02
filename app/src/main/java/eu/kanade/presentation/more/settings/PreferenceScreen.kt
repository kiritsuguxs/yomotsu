package eu.kanade.presentation.more.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.more.settings.screen.SearchableSettings
import eu.kanade.presentation.more.settings.widget.PreferenceGroupHeader
import kotlinx.coroutines.delay
import tachiyomi.presentation.core.components.ScrollbarLazyColumn
import kotlin.time.Duration.Companion.seconds

/**
 * Preference Screen composable which contains a list of [Preference] items
 * @param items [Preference] items which should be displayed on the preference screen. An item can be a single [PreferenceItem] or a group ([Preference.PreferenceGroup])
 * @param modifier [Modifier] to be applied to the preferenceScreen layout
 */
@Composable
fun PreferenceScreen(
    items: List<Preference>,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val state = rememberLazyListState()
    val highlightKey = SearchableSettings.highlightKey
    if (highlightKey != null) {
        LaunchedEffect(Unit) {
            val i = items.findHighlightedIndex(highlightKey)
            if (i >= 0) {
                delay(0.5.seconds)
                state.animateScrollToItem(i)
            }
            SearchableSettings.highlightKey = null
        }
    }

    ScrollbarLazyColumn(
        modifier = modifier,
        state = state,
        contentPadding = contentPadding,
    ) {
        var i = 0
        while (i < items.size) {
            when (val preference = items[i]) {
                // Create Preference Group
                is Preference.PreferenceGroup -> {
                    if (preference.enabled) {
                        val visibleItems = preference.preferenceItems.filter { it.enabled }
                        if (visibleItems.isNotEmpty()) {
                            item {
                                Column {
                                    PreferenceGroupHeader(title = preference.title)
                                }
                            }
                            itemsIndexed(visibleItems) { index, item ->
                                val top = if (index == 0) 20.dp else 4.dp
                                val bottom = if (index == visibleItems.lastIndex) 20.dp else 4.dp
                                val shape = RoundedCornerShape(top, top, bottom, bottom)
                                Column(
                                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 1.dp)
                                        .clip(shape)
                                        .background(
                                            MaterialTheme.colorScheme.onSurface.copy(alpha = .055f),
                                            shape,
                                        ),
                                ) {
                                    PreferenceItem(item = item, highlightKey = highlightKey)
                                }
                            }
                            if (i < items.lastIndex) {
                                item {
                                    Spacer(modifier = Modifier.height(12.dp))
                                }
                            }
                        }
                    }
                    i++
                }

                // Custom preferences provide their own layout/cards
                is Preference.PreferenceItem.CustomPreference -> {
                    if (preference.enabled) {
                        item {
                            PreferenceItem(
                                item = preference,
                                highlightKey = highlightKey,
                            )
                        }
                    }
                    i++
                }

                // Group consecutive top-level PreferenceItems into the same rounded card style
                is Preference.PreferenceItem<*, *> -> {
                    val run = mutableListOf<Preference.PreferenceItem<*, *>>()
                    while (
                        i < items.size &&
                        items[i] is Preference.PreferenceItem<*, *> &&
                        items[i] !is Preference.PreferenceItem.CustomPreference
                    ) {
                        val candidate = items[i] as Preference.PreferenceItem<*, *>
                        if (candidate.enabled) {
                            run.add(candidate)
                        }
                        i++
                    }
                    if (run.isNotEmpty()) {
                        itemsIndexed(run) { index, item ->
                            val top = if (index == 0) 20.dp else 4.dp
                            val bottom = if (index == run.lastIndex) 20.dp else 4.dp
                            val shape = RoundedCornerShape(top, top, bottom, bottom)
                            Column(
                                Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 1.dp)
                                    .clip(shape)
                                    .background(
                                        MaterialTheme.colorScheme.onSurface.copy(alpha = .055f),
                                        shape,
                                    ),
                            ) {
                                PreferenceItem(item = item, highlightKey = highlightKey)
                            }
                        }
                        if (i < items.size) {
                            item {
                                Spacer(modifier = Modifier.height(12.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun List<Preference>.findHighlightedIndex(highlightKey: String): Int {
    val emitted = mutableListOf<String?>()
    var i = 0
    while (i < size) {
        when (val preference = this[i]) {
            is Preference.PreferenceGroup -> {
                if (preference.enabled) {
                    val visibleItems = preference.preferenceItems.filter { it.enabled }
                    if (visibleItems.isNotEmpty()) {
                        emitted.add(null) // Header
                        visibleItems.forEach { emitted.add(it.title) }
                        if (i < lastIndex) emitted.add(null) // Spacer
                    }
                }
                i++
            }
            is Preference.PreferenceItem.CustomPreference -> {
                if (preference.enabled) emitted.add(preference.title)
                i++
            }
            is Preference.PreferenceItem<*, *> -> {
                val run = mutableListOf<Preference.PreferenceItem<*, *>>()
                while (
                    i < size &&
                    this[i] is Preference.PreferenceItem<*, *> &&
                    this[i] !is Preference.PreferenceItem.CustomPreference
                ) {
                    val candidate = this[i] as Preference.PreferenceItem<*, *>
                    if (candidate.enabled) run.add(candidate)
                    i++
                }
                if (run.isNotEmpty()) {
                    run.forEach { emitted.add(it.title) }
                    if (i < size) emitted.add(null) // Spacer
                }
            }
        }
    }
    return emitted.indexOfFirst { it == highlightKey }
}
