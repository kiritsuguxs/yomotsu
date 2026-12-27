package eu.kanade.tachiyomi.ui.updates

import tachiyomi.domain.merge.model.ContentType

private fun <E> MutableSet<E>.addOrRemove(value: E, shouldAdd: Boolean) {
    if (shouldAdd) add(value) else remove(value)
}

data class MediaSelectionCounts(
    val mangaCount: Int = 0,
    val animeCount: Int = 0,
    val novelCount: Int = 0,
) {
    val total: Int get() = mangaCount + animeCount + novelCount
}

/**
 * Keeps multi-selection in Updates strictly scoped to the currently visible chapter IDs
 * (active media filter and expanded rows).
 */
object UpdatesSelectionHelper {

    fun toggleSelection(
        items: List<UpdatesItem>,
        selectedChapterIds: MutableSet<Long>,
        selectedPositions: Array<Int>,
        targetChapterId: Long,
        selected: Boolean,
        fromLongPress: Boolean,
        visibleChapterIds: List<Long>? = null,
    ): List<UpdatesItem> {
        val scopeOrder = visibleChapterIds ?: items.map { it.update.chapterId }
        val scopeSet = scopeOrder.toHashSet()
        val itemIndexById = items.withIndex().associate { (idx, item) -> item.update.chapterId to idx }

        val targetVisibleIdx = scopeOrder.indexOf(targetChapterId)
        if (targetVisibleIdx < 0) return items

        val updated = items.toMutableList()

        // Ensure hidden items outside the active visible scope never remain selected
        if (visibleChapterIds != null) {
            updated.forEachIndexed { idx, item ->
                if (item.update.chapterId !in scopeSet && item.selected) {
                    updated[idx] = item.copy(selected = false)
                    selectedChapterIds.remove(item.update.chapterId)
                }
            }
        }

        val targetItemIdx = itemIndexById[targetChapterId] ?: return updated
        val targetItem = updated[targetItemIdx]
        if (targetItem.selected == selected) return updated

        val selectedVisibleIndicesBefore = scopeOrder.mapIndexedNotNull { visibleIdx, chapterId ->
            val listIdx = itemIndexById[chapterId] ?: return@mapIndexedNotNull null
            if (updated[listIdx].selected) visibleIdx else null
        }
        val firstSelection = selectedVisibleIndicesBefore.isEmpty()

        updated[targetItemIdx] = targetItem.copy(selected = selected)
        selectedChapterIds.addOrRemove(targetChapterId, selected)

        if (selected && fromLongPress) {
            if (firstSelection) {
                selectedPositions[0] = targetVisibleIdx
                selectedPositions[1] = targetVisibleIdx
            } else {
                val anchorMin = selectedPositions[0]
                    .takeIf { it in scopeOrder.indices }
                    ?: selectedVisibleIndicesBefore.first()
                val anchorMax = selectedPositions[1]
                    .takeIf { it in scopeOrder.indices }
                    ?: selectedVisibleIndicesBefore.last()

                val range: IntRange = when {
                    targetVisibleIdx < anchorMin -> {
                        selectedPositions[0] = targetVisibleIdx
                        selectedPositions[1] = maxOf(anchorMax, targetVisibleIdx)
                        (targetVisibleIdx + 1)..<anchorMin
                    }
                    targetVisibleIdx > anchorMax -> {
                        selectedPositions[0] = minOf(anchorMin, targetVisibleIdx)
                        selectedPositions[1] = targetVisibleIdx
                        (anchorMax + 1)..<targetVisibleIdx
                    }
                    else -> {
                        selectedPositions[0] = anchorMin
                        selectedPositions[1] = anchorMax
                        IntRange.EMPTY
                    }
                }

                range.forEach { visibleIdx ->
                    val inbetweenChapterId = scopeOrder[visibleIdx]
                    val inbetweenItemIdx = itemIndexById[inbetweenChapterId] ?: return@forEach
                    val inbetweenItem = updated[inbetweenItemIdx]
                    if (!inbetweenItem.selected) {
                        selectedChapterIds.add(inbetweenChapterId)
                        updated[inbetweenItemIdx] = inbetweenItem.copy(selected = true)
                    }
                }
            }
        } else if (!fromLongPress) {
            val selectedVisibleAfter = scopeOrder.mapIndexedNotNull { visibleIdx, chapterId ->
                val listIdx = itemIndexById[chapterId] ?: return@mapIndexedNotNull null
                if (updated[listIdx].selected) visibleIdx else null
            }
            if (selectedVisibleAfter.isEmpty()) {
                selectedPositions[0] = -1
                selectedPositions[1] = -1
            } else {
                selectedPositions[0] = selectedVisibleAfter.first()
                selectedPositions[1] = selectedVisibleAfter.last()
            }
        }

        return updated
    }

    fun toggleAllSelection(
        items: List<UpdatesItem>,
        selectedChapterIds: MutableSet<Long>,
        selected: Boolean,
        visibleChapterIds: List<Long>? = null,
    ): List<UpdatesItem> {
        if (!selected) {
            selectedChapterIds.clear()
            return items.map { if (it.selected) it.copy(selected = false) else it }
        }
        val scopeSet = visibleChapterIds?.toHashSet()
        return items.map { item ->
            val shouldSelect = scopeSet == null || item.update.chapterId in scopeSet
            selectedChapterIds.addOrRemove(item.update.chapterId, shouldSelect)
            item.copy(selected = shouldSelect)
        }
    }

    fun invertSelection(
        items: List<UpdatesItem>,
        selectedChapterIds: MutableSet<Long>,
        visibleChapterIds: List<Long>? = null,
    ): List<UpdatesItem> {
        val scopeSet = visibleChapterIds?.toHashSet()
        return items.map { item ->
            val nextSelected = if (scopeSet == null || item.update.chapterId in scopeSet) {
                !item.selected
            } else {
                false
            }
            selectedChapterIds.addOrRemove(item.update.chapterId, nextSelected)
            item.copy(selected = nextSelected)
        }
    }

    fun retainSelection(
        items: List<UpdatesItem>,
        selectedChapterIds: MutableSet<Long>,
        allowedChapterIds: Set<Long>,
    ): List<UpdatesItem> {
        return items.map { item ->
            if (item.selected && item.update.chapterId !in allowedChapterIds) {
                selectedChapterIds.remove(item.update.chapterId)
                item.copy(selected = false)
            } else {
                item
            }
        }
    }

    fun summarizeSelectionByMedia(selected: List<UpdatesItem>): MediaSelectionCounts {
        var mangaCount = 0
        var animeCount = 0
        var novelCount = 0
        selected.forEach { item ->
            when (item.contentType) {
                ContentType.MANGA -> mangaCount++
                ContentType.ANIME -> animeCount++
                ContentType.NOVEL -> novelCount++
                ContentType.ALL -> Unit
            }
        }
        return MediaSelectionCounts(
            mangaCount = mangaCount,
            animeCount = animeCount,
            novelCount = novelCount,
        )
    }
}
